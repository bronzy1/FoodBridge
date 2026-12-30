import base64
import json
import logging
from pathlib import Path
from typing import Any, Dict, Optional, Tuple
from urllib.parse import urlparse

import httpx

from backend.app.core.config import settings

logger = logging.getLogger(__name__)

ADVISORY_DISCLAIMER = (
    "LISTING DRAFT HELPER — ADVISORY DRAFT ONLY: Automated extraction assists form entry only "
    "and does NOT certify food safety, compliance, or edibility. "
    "Human donor review and verification of all values is strictly mandatory before publishing."
)

ALLOWED_FOOD_CATEGORIES = {
    "COOKED_MEALS",
    "BAKERY_AND_BREAD",
    "RAW_INGREDIENTS",
    "PACKAGED_FOOD",
    "DAIRY_AND_PRODUCE",
}
ALLOWED_VEG_NON_VEG = {"VEG", "NON_VEG"}
ALLOWED_UNITS = {"PORTIONS", "KG"}

GEMINI_VISION_PROMPT = """You are a listing draft helper for FoodBridge, a surplus food rescue coordination prototype in Thiruvananthapuram, Kerala, India.
Analyze the food photo and optional donor notes to draft a surplus food listing for human review.
CRITICAL: You are drafting advisory metadata ONLY. Never claim or certify that food is safe or edible.

Return ONLY a valid JSON object with these exact keys:
- "food_name": concise descriptive dish/item name (string)
- "suggested_category": one of ["COOKED_MEALS", "BAKERY_AND_BREAD", "RAW_INGREDIENTS", "PACKAGED_FOOD", "DAIRY_AND_PRODUCE"]
- "suggested_veg_non_veg": "VEG" or "NON_VEG"
- "suggested_quantity": positive number estimating total quantity (float)
- "suggested_unit": "PORTIONS" or "KG"
- "suggested_portions": positive integer estimating total meal portions (int)
- "advisory_notes": concise holding/handling suggestion for the donor to verify (string)
"""


def detect_image_mime(data: bytes) -> Optional[str]:
    """Detects JPEG, PNG, or WebP MIME type from magic bytes."""
    if len(data) >= 3 and data[:3] == b"\xff\xd8\xff":
        return "image/jpeg"
    if len(data) >= 8 and data[:8] == b"\x89PNG\r\n\x1a\n":
        return "image/png"
    if len(data) >= 12 and data[:4] == b"RIFF" and data[8:12] == b"WEBP":
        return "image/webp"
    return None


def resolve_local_upload_path(photo_url: str) -> Optional[Path]:
    """Resolves a /uploads/... path or URL safely inside settings.uploads_path."""
    if not photo_url:
        return None
    raw = photo_url.strip()
    if raw.startswith(("http://", "https://")):
        url_path = urlparse(raw).path
    else:
        url_path = raw

    if not url_path.startswith("/uploads/"):
        return None

    rel = url_path[len("/uploads/"):].lstrip("/")
    if not rel:
        return None

    uploads_root = settings.uploads_path.resolve()
    candidate = (uploads_root / rel).resolve()
    try:
        if not candidate.is_relative_to(uploads_root):
            return None
    except ValueError:
        return None
    return candidate


def _load_image_from_photo_url(photo_url: str) -> Optional[Tuple[bytes, str]]:
    """Loads image bytes + verified MIME type from local uploads or data URIs."""
    if not photo_url:
        return None
    raw = photo_url.strip()

    if raw.startswith("data:image/") and ";base64," in raw:
        try:
            _, b64_part = raw.split(";base64,", 1)
            decoded = base64.b64decode(b64_part, validate=True)
        except Exception:
            return None
        if not decoded or len(decoded) > settings.MAX_PHOTO_UPLOAD_BYTES:
            return None
        mime = detect_image_mime(decoded)
        return (decoded, mime) if mime else None

    local_path = resolve_local_upload_path(raw)
    if local_path is None or not local_path.is_file():
        return None

    try:
        size = local_path.stat().st_size
        if size <= 0 or size > settings.MAX_PHOTO_UPLOAD_BYTES:
            return None
        data = local_path.read_bytes()
    except OSError:
        return None

    mime = detect_image_mime(data)
    return (data, mime) if mime else None


def _strip_json_fences(raw_text: str) -> str:
    text = raw_text.strip()
    if text.startswith("```"):
        lines = text.splitlines()
        if lines and lines[0].startswith("```"):
            lines = lines[1:]
        if lines and lines[-1].strip() == "```":
            lines = lines[:-1]
        text = "\n".join(lines).strip()
    return text


def _normalize_gemini_payload(payload: Dict[str, Any]) -> Optional[Dict[str, Any]]:
    food_name = str(payload.get("food_name") or "").strip()
    if not food_name:
        return None

    category = str(payload.get("suggested_category") or "COOKED_MEALS").strip().upper()
    if category not in ALLOWED_FOOD_CATEGORIES:
        category = "COOKED_MEALS"

    veg_non_veg = str(payload.get("suggested_veg_non_veg") or "VEG").strip().upper()
    if veg_non_veg not in ALLOWED_VEG_NON_VEG:
        veg_non_veg = "VEG"

    unit = str(payload.get("suggested_unit") or "PORTIONS").strip().upper()
    if unit not in ALLOWED_UNITS:
        unit = "PORTIONS"

    try:
        quantity = float(payload.get("suggested_quantity", 1.0))
    except (TypeError, ValueError):
        quantity = 1.0
    if quantity <= 0:
        quantity = 1.0

    try:
        portions = int(round(float(payload.get("suggested_portions", quantity))))
    except (TypeError, ValueError):
        portions = max(1, int(round(quantity)))
    if portions <= 0:
        portions = 1

    advisory_notes = str(payload.get("advisory_notes") or "").strip()
    if not advisory_notes:
        advisory_notes = "Verify food temperature, preparation time, and allergens before publishing."

    return {
        "food_name": food_name[:200],
        "suggested_category": category,
        "suggested_veg_non_veg": veg_non_veg,
        "suggested_quantity": round(quantity, 2),
        "suggested_unit": unit,
        "suggested_portions": portions,
        "advisory_notes": advisory_notes[:500],
        "disclaimer": ADVISORY_DISCLAIMER,
        "extraction_source": "GEMINI_VISION_ASSISTED",
    }


class AIVisionService:
    """
    AI Vision Assistant for drafting surplus food listing details from food photos.
    CRITICAL SAFETY RULE: AI only drafts advisory item descriptions and quantities.
    AI NEVER certifies food safety, shelf-life, or edibility.
    """

    MOCK_KERALA_FOOD_DATABASE = [
        {
            "match_keywords": ["biryani", "rice", "pulao", "chappathi", "curry"],
            "food_name": "Vegetable Biryani & Soya Kurma",
            "category": "COOKED_MEALS",
            "veg_non_veg": "VEG",
            "suggested_quantity": 100.0,
            "suggested_unit": "PORTIONS",
            "suggested_portions": 100,
            "advisory_notes": "Warm catering tray detected. Suggest heated warmer holding container until pickup.",
        },
        {
            "match_keywords": ["sadya", "sambar", "avial", "thoran"],
            "food_name": "Kerala Feast / Sadya Surplus",
            "category": "COOKED_MEALS",
            "veg_non_veg": "VEG",
            "suggested_quantity": 60.0,
            "suggested_unit": "PORTIONS",
            "suggested_portions": 60,
            "advisory_notes": "Multiple cooked vegetable preparations in stainless steel vessels.",
        },
        {
            "match_keywords": ["bread", "bun", "bakery", "cake", "pastry"],
            "food_name": "Assorted Whole Wheat Rolls & Buns",
            "category": "BAKERY_AND_BREAD",
            "veg_non_veg": "VEG",
            "suggested_quantity": 40.0,
            "suggested_unit": "PORTIONS",
            "suggested_portions": 40,
            "advisory_notes": "Packaged baked goods. Ambient storage recommended.",
        },
        {
            "match_keywords": ["chicken", "mutton", "fish", "meat"],
            "food_name": "Chicken Curry & Kerala Porotta",
            "category": "COOKED_MEALS",
            "veg_non_veg": "NON_VEG",
            "suggested_quantity": 50.0,
            "suggested_unit": "PORTIONS",
            "suggested_portions": 50,
            "advisory_notes": "Non-vegetarian cooked item. Highly perishable; keep strictly heated or chilled.",
        },
    ]

    @classmethod
    def _local_fallback(cls, notes_hint: Optional[str] = None) -> Dict[str, Any]:
        hint_lower = (notes_hint or "").lower()
        matched_item = cls.MOCK_KERALA_FOOD_DATABASE[0]
        for item in cls.MOCK_KERALA_FOOD_DATABASE:
            if any(k in hint_lower for k in item["match_keywords"]):
                matched_item = item
                break

        return {
            "food_name": matched_item["food_name"],
            "suggested_category": matched_item["category"],
            "suggested_veg_non_veg": matched_item["veg_non_veg"],
            "suggested_quantity": matched_item["suggested_quantity"],
            "suggested_unit": matched_item["suggested_unit"],
            "suggested_portions": matched_item["suggested_portions"],
            "advisory_notes": matched_item["advisory_notes"],
            "disclaimer": ADVISORY_DISCLAIMER,
            "extraction_source": "LOCAL_FOOD_DETECTOR",
        }

    @classmethod
    async def _call_gemini_vision(
        cls,
        photo_url: str,
        notes_hint: Optional[str],
        image_data: Optional[Tuple[bytes, str]],
    ) -> Optional[Dict[str, Any]]:
        api_key = (settings.GEMINI_API_KEY or "").strip()
        if not api_key:
            return None

        if image_data is None and not (notes_hint or "").strip():
            return None

        prompt_parts = [GEMINI_VISION_PROMPT]
        if notes_hint and notes_hint.strip():
            prompt_parts.append(f"Donor notes hint: {notes_hint.strip()}")
        if image_data is None and photo_url:
            prompt_parts.append("No local image bytes attached; infer conservative draft fields from donor notes only.")

        parts: list[Dict[str, Any]] = [{"text": "\n".join(prompt_parts)}]
        if image_data is not None:
            raw_bytes, mime_type = image_data
            parts.append(
                {
                    "inline_data": {
                        "mime_type": mime_type,
                        "data": base64.b64encode(raw_bytes).decode("ascii"),
                    }
                }
            )

        endpoint = (
            f"https://generativelanguage.googleapis.com/v1beta/models/"
            f"{settings.GEMINI_MODEL}:generateContent"
        )
        request_body = {
            "contents": [{"parts": parts}],
            "generationConfig": {
                "temperature": 0.2,
                "responseMimeType": "application/json",
            },
        }

        try:
            async with httpx.AsyncClient(timeout=20.0) as client:
                response = await client.post(
                    endpoint,
                    headers={
                        "Content-Type": "application/json",
                        "x-goog-api-key": api_key,
                    },
                    json=request_body,
                )
            if response.status_code != 200:
                logger.warning("Gemini Vision API returned status %s; using local fallback.", response.status_code)
                return None

            body = response.json()
            candidates = body.get("candidates") or []
            if not candidates:
                logger.warning("Gemini Vision API returned empty candidates; using local fallback.")
                return None

            response_parts = (candidates[0].get("content") or {}).get("parts") or []
            raw_text = "".join(str(p.get("text") or "") for p in response_parts).strip()
            if not raw_text:
                return None

            parsed = json.loads(_strip_json_fences(raw_text))
            if not isinstance(parsed, dict):
                return None
            return _normalize_gemini_payload(parsed)
        except Exception as exc:
            logger.warning("Gemini Vision API call failed (%s); using local fallback.", type(exc).__name__)
            return None

    @classmethod
    async def analyze_food_photo(
        cls, photo_url: str, notes_hint: Optional[str] = None
    ) -> Dict[str, Any]:
        """
        Drafts food item details from an uploaded food photo or hint notes.
        Uses Gemini Vision when GEMINI_API_KEY is configured and falls back seamlessly
        to the local Kerala cuisine detector on missing key or upstream failure.
        """
        if (settings.GEMINI_API_KEY or "").strip():
            image_data = _load_image_from_photo_url(photo_url)
            gemini_result = await cls._call_gemini_vision(photo_url, notes_hint, image_data)
            if gemini_result is not None:
                return gemini_result

        return cls._local_fallback(notes_hint)
