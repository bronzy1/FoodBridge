import base64
import io
import json
import logging
import threading
import urllib.request
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple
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

HF_FOOD101_BASE_URL = "https://huggingface.co/onnx-community/swin-finetuned-food101-ONNX/resolve/main"
ONNX_MODEL_FILENAME = "model_int8.onnx"
ONNX_CONFIG_FILENAME = "config.json"
MIN_ONNX_IMAGE_DIM = 32  # Skip tiny 1x1 synthetic stub images

IMAGENET_MEAN = (0.485, 0.456, 0.406)
IMAGENET_STD = (0.229, 0.224, 0.225)

VISION_DRAFT_PROMPT = """You are a listing draft helper for FoodBridge, a surplus food rescue coordination prototype in Thiruvananthapuram, Kerala, India.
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

# Food-101 class classification metadata (veg/non-veg, FoodBridge category, handling guidance)
_NON_VEG_LABELS = {
    "baby_back_ribs", "beef_carpaccio", "beef_tartare", "breakfast_burrito",
    "caesar_salad", "ceviche", "chicken_curry", "chicken_quesadilla",
    "chicken_wings", "clam_chowder", "club_sandwich", "crab_cakes",
    "croque_madame", "deviled_eggs", "dumplings", "eggs_benedict",
    "escargots", "filet_mignon", "fish_and_chips", "foie_gras",
    "fried_calamari", "grilled_salmon", "gyoza", "hamburger",
    "hot_and_sour_soup", "hot_dog", "huevos_rancheros", "lasagna",
    "lobster_bisque", "lobster_roll_sandwich", "mussels", "omelette",
    "oysters", "pad_thai", "paella", "peking_duck", "pho", "pork_chop",
    "prime_rib", "pulled_pork_sandwich", "ramen", "ravioli", "sashimi",
    "scallops", "shrimp_and_grits", "spaghetti_bolognese",
    "spaghetti_carbonara", "steak", "sushi", "tacos", "takoyaki",
    "tuna_tartare",
}

_BAKERY_LABELS = {
    "apple_pie", "baklava", "beignets", "bread_pudding", "bruschetta",
    "cannoli", "carrot_cake", "cheesecake", "chocolate_cake", "churros",
    "cup_cakes", "donuts", "french_toast", "garlic_bread", "macarons",
    "pancakes", "red_velvet_cake", "strawberry_shortcake", "tiramisu",
    "waffles",
}

_DAIRY_PRODUCE_LABELS = {
    "beet_salad", "caprese_salad", "cheese_plate", "chocolate_mousse",
    "creme_brulee", "edamame", "frozen_yogurt", "greek_salad",
    "guacamole", "ice_cream", "panna_cotta", "seaweed_salad",
}

_COLD_STORAGE_LABELS = {
    "beef_carpaccio", "beef_tartare", "ceviche", "cheesecake",
    "chocolate_mousse", "creme_brulee", "deviled_eggs", "frozen_yogurt",
    "ice_cream", "oysters", "panna_cotta", "sashimi", "strawberry_shortcake",
    "sushi", "tiramisu", "tuna_tartare", "cheese_plate", "greek_salad",
    "caesar_salad", "caprese_salad",
}

_DISPLAY_OVERRIDES = {
    "samosa": "Samosa (Savory Pastry)",
    "chicken_curry": "Chicken Curry",
    "fried_rice": "Fried Rice / Pulao",
    "paella": "Spiced Rice / Biryani-Style Dish",
    "risotto": "Seasoned Rice Dish",
    "bibimbap": "Mixed Rice Bowl",
    "garlic_bread": "Garlic Bread / Bakery Loaf",
    "cup_cakes": "Cupcakes / Muffins",
    "chocolate_cake": "Chocolate Cake",
    "carrot_cake": "Carrot Cake",
    "red_velvet_cake": "Red Velvet Cake",
    "donuts": "Donuts / Sweet Pastries",
    "spring_rolls": "Spring Rolls / Savory Rolls",
    "french_fries": "Fried Potato Strips",
    "club_sandwich": "Club Sandwich",
    "grilled_cheese_sandwich": "Grilled Cheese Sandwich",
    "cheese_plate": "Assorted Cheese Platter",
    "hot_and_sour_soup": "Hot & Sour Soup",
}

_ONNX_LOCK = threading.Lock()
_ONNX_SESSION: Any = None
_ONNX_ID2LABEL: Dict[str, str] = {}
_ONNX_LOAD_FAILED = False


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


def _normalize_vision_payload(
    payload: Dict[str, Any],
    extraction_source: str,
    confidence: Optional[float] = None,
    top_predictions: Optional[List[Dict[str, Any]]] = None,
    model_name: Optional[str] = None,
) -> Optional[Dict[str, Any]]:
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

    result: Dict[str, Any] = {
        "food_name": food_name[:200],
        "suggested_category": category,
        "suggested_veg_non_veg": veg_non_veg,
        "suggested_quantity": round(quantity, 2),
        "suggested_unit": unit,
        "suggested_portions": portions,
        "advisory_notes": advisory_notes[:500],
        "disclaimer": ADVISORY_DISCLAIMER,
        "extraction_source": extraction_source,
        "is_human_verified_required": True,
    }
    if confidence is not None:
        result["confidence"] = round(max(0.0, min(1.0, float(confidence))), 3)
    if top_predictions:
        result["top_predictions"] = top_predictions
    if model_name:
        result["model_name"] = model_name
    return result


def _food101_label_to_metadata(label: str) -> Dict[str, Any]:
    key = label.strip().lower()
    display_name = _DISPLAY_OVERRIDES.get(key, key.replace("_", " ").title())
    veg_non_veg = "NON_VEG" if key in _NON_VEG_LABELS else "VEG"

    if key in _BAKERY_LABELS:
        category = "BAKERY_AND_BREAD"
        default_portions = 25
        advisory = (
            f"Visual match suggests baked item ({display_name}). "
            "Check packaging seal, ambient storage, and allergen info (gluten/dairy/nuts)."
        )
    elif key in _DAIRY_PRODUCE_LABELS:
        category = "DAIRY_AND_PRODUCE"
        default_portions = 15
        advisory = (
            f"Visual match suggests chilled/fresh item ({display_name}). "
            "Verify cooling temperature and preparation time before handoff."
        )
    else:
        category = "COOKED_MEALS"
        default_portions = 20
        if key in _COLD_STORAGE_LABELS:
            advisory = (
                f"Visual match suggests perishable chilled dish ({display_name}). "
                "Keep refrigerated until pickup and verify consume-by window."
            )
        elif veg_non_veg == "NON_VEG":
            advisory = (
                f"Visual match suggests non-vegetarian dish ({display_name}). "
                "Highly perishable; verify hot/cold holding temperature before publishing."
            )
        else:
            advisory = (
                f"Visual match suggests cooked meal ({display_name}). "
                "Confirm exact dish name, portion count, and storage temperature."
            )

    return {
        "food_name": display_name,
        "suggested_category": category,
        "suggested_veg_non_veg": veg_non_veg,
        "suggested_quantity": float(default_portions),
        "suggested_unit": "PORTIONS",
        "suggested_portions": default_portions,
        "advisory_notes": advisory,
    }


def _download_file(url: str, target_path: Path) -> None:
    target_path.parent.mkdir(parents=True, exist_ok=True)
    tmp_path = target_path.with_suffix(target_path.suffix + ".tmp")
    req = urllib.request.Request(url, headers={"User-Agent": "FoodBridge/2.0"})
    with urllib.request.urlopen(req, timeout=60) as resp, open(tmp_path, "wb") as out:
        while True:
            chunk = resp.read(1024 * 1024)
            if not chunk:
                break
            out.write(chunk)
    tmp_path.replace(target_path)


def _ensure_local_onnx_loaded() -> Tuple[Any, Dict[str, str]]:
    """Lazy-loads the quantized Swin Food-101 ONNX model once (zero API key, 100% free)."""
    global _ONNX_SESSION, _ONNX_ID2LABEL, _ONNX_LOAD_FAILED
    if _ONNX_SESSION is not None:
        return _ONNX_SESSION, _ONNX_ID2LABEL
    if _ONNX_LOAD_FAILED or not settings.LOCAL_ONNX_ENABLED:
        return None, {}

    with _ONNX_LOCK:
        if _ONNX_SESSION is not None:
            return _ONNX_SESSION, _ONNX_ID2LABEL
        if _ONNX_LOAD_FAILED or not settings.LOCAL_ONNX_ENABLED:
            return None, {}

        try:
            import onnxruntime as ort  # type: ignore

            model_dir = Path(settings.LOCAL_ONNX_MODEL_DIR)
            model_path = model_dir / ONNX_MODEL_FILENAME
            config_path = model_dir / ONNX_CONFIG_FILENAME

            if (not model_path.is_file() or not config_path.is_file()) and settings.LOCAL_ONNX_AUTO_DOWNLOAD:
                logger.info("Downloading free Food-101 ONNX model into %s ...", model_dir)
                if not config_path.is_file():
                    _download_file(f"{HF_FOOD101_BASE_URL}/{ONNX_CONFIG_FILENAME}", config_path)
                if not model_path.is_file():
                    _download_file(f"{HF_FOOD101_BASE_URL}/onnx/{ONNX_MODEL_FILENAME}", model_path)

            if not model_path.is_file() or not config_path.is_file():
                logger.warning("Local ONNX model files missing in %s; skipping local ML.", model_dir)
                return None, {}

            with open(config_path, "r", encoding="utf-8") as fh:
                cfg = json.load(fh)
            id2label = cfg.get("id2label") or {}

            opts = ort.SessionOptions()
            opts.intra_op_num_threads = 2
            opts.inter_op_num_threads = 1
            opts.enable_cpu_mem_arena = False
            opts.enable_mem_pattern = False

            session = ort.InferenceSession(
                str(model_path),
                sess_options=opts,
                providers=["CPUExecutionProvider"],
            )
            _ONNX_SESSION = session
            _ONNX_ID2LABEL = id2label
            logger.info("Loaded free local Swin Food-101 ONNX classifier (%d classes).", len(id2label))
            return _ONNX_SESSION, _ONNX_ID2LABEL
        except Exception as exc:
            logger.warning("Failed to initialize local ONNX food classifier (%s).", type(exc).__name__)
            _ONNX_LOAD_FAILED = True
            return None, {}


def _run_local_onnx_inference(raw_bytes: bytes, top_k: int = 3) -> Optional[List[Dict[str, Any]]]:
    """Runs CPU ONNX inference on decoded image bytes; returns top-k predictions with probabilities."""
    try:
        import numpy as np
        from PIL import Image
    except ImportError:
        logger.warning("Pillow/numpy not installed; skipping local ONNX inference.")
        return None

    try:
        with Image.open(io.BytesIO(raw_bytes)) as img:
            if img.width < MIN_ONNX_IMAGE_DIM or img.height < MIN_ONNX_IMAGE_DIM:
                # Tiny/stub images (e.g. 1x1 test fixtures) cannot be reliably classified visually.
                return None
            rgb = img.convert("RGB").resize((224, 224), Image.BICUBIC)
            arr = np.asarray(rgb, dtype=np.float32) / 255.0
    except Exception as exc:
        logger.warning("Could not decode image for ONNX inference (%s).", type(exc).__name__)
        return None

    session, id2label = _ensure_local_onnx_loaded()
    if session is None or not id2label:
        return None

    mean = np.asarray(IMAGENET_MEAN, dtype=np.float32)
    std = np.asarray(IMAGENET_STD, dtype=np.float32)
    tensor = np.transpose((arr - mean) / std, (2, 0, 1))[None, ...]

    try:
        input_name = session.get_inputs()[0].name
        logits = session.run(None, {input_name: tensor})[0][0]
        shifted = logits - np.max(logits)
        exps = np.exp(shifted)
        probs = exps / np.sum(exps)
        top_indices = np.argsort(probs)[::-1][:top_k]
    except Exception as exc:
        logger.warning("Local ONNX inference error (%s).", type(exc).__name__)
        return None

    predictions: List[Dict[str, Any]] = []
    for idx in top_indices:
        label = str(id2label.get(str(int(idx)), f"class_{int(idx)}"))
        meta = _food101_label_to_metadata(label)
        predictions.append(
            {
                "label": label,
                "display_name": meta["food_name"],
                "confidence": round(float(probs[int(idx)]), 3),
                "category": meta["suggested_category"],
                "veg_non_veg": meta["suggested_veg_non_veg"],
            }
        )
    return predictions


def _extract_json_from_openai_compatible(body: Dict[str, Any]) -> Optional[Dict[str, Any]]:
    choices = body.get("choices") or []
    if not choices:
        return None
    message = choices[0].get("message") or {}
    content = message.get("content")
    if isinstance(content, list):
        raw_text = "".join(str(part.get("text") or "") for part in content if isinstance(part, dict)).strip()
    else:
        raw_text = str(content or "").strip()
    if not raw_text:
        return None
    parsed = json.loads(_strip_json_fences(raw_text))
    return parsed if isinstance(parsed, dict) else None


class AIVisionService:
    """
    100% Free Multi-Tier Food Auto-Detection & Listing Draft Helper.

    Priority cascade:
      1. Google Gemini Vision free tier (if GEMINI_API_KEY is set)
      2. OpenRouter free vision auto-router (if OPENROUTER_API_KEY is set)
      3. Groq free vision tier (if GROQ_API_KEY is set)
      4. Built-in local quantized Swin Food-101 ONNX classifier (ZERO API key, offline!)
      5. Expanded Kerala dish notes/keyword fallback (text-only / low-confidence / disabled ONNX)

    CRITICAL SAFETY RULE: Automated extraction drafts advisory metadata ONLY.
    It NEVER certifies food safety, shelf-life, or edibility.
    Human donor verification is strictly mandatory before publishing.
    """

    MOCK_KERALA_FOOD_DATABASE = [
        {
            "match_keywords": ["biryani", "biriyani", "rice", "pulao", "chappathi", "chapathi", "curry"],
            "food_name": "Vegetable Biryani & Soya Kurma",
            "category": "COOKED_MEALS",
            "veg_non_veg": "VEG",
            "suggested_quantity": 100.0,
            "suggested_unit": "PORTIONS",
            "suggested_portions": 100,
            "advisory_notes": "Warm catering tray detected. Suggest heated warmer holding container until pickup.",
        },
        {
            "match_keywords": ["sadya", "sadhya", "sambar", "avial", "aviyal", "thoran", "parippu", "pachadi", "payasam"],
            "food_name": "Kerala Feast / Sadya Surplus",
            "category": "COOKED_MEALS",
            "veg_non_veg": "VEG",
            "suggested_quantity": 60.0,
            "suggested_unit": "PORTIONS",
            "suggested_portions": 60,
            "advisory_notes": "Multiple cooked vegetable preparations in stainless steel vessels.",
        },
        {
            "match_keywords": ["appam", "stew", "vellayappam", "palappam"],
            "food_name": "Appam & Vegetable Stew",
            "category": "COOKED_MEALS",
            "veg_non_veg": "VEG",
            "suggested_quantity": 40.0,
            "suggested_unit": "PORTIONS",
            "suggested_portions": 40,
            "advisory_notes": "Coconut-milk stews spoil quickly at room temperature; verify holding temperature and deadline.",
        },
        {
            "match_keywords": ["puttu", "kadala"],
            "food_name": "Puttu & Kadala Curry",
            "category": "COOKED_MEALS",
            "veg_non_veg": "VEG",
            "suggested_quantity": 35.0,
            "suggested_unit": "PORTIONS",
            "suggested_portions": 35,
            "advisory_notes": "Keep puttu covered to prevent drying and store curry hot until pickup.",
        },
        {
            "match_keywords": ["idiyappam", "noolappam", "string hopper"],
            "food_name": "Idiyappam & Curry Packs",
            "category": "COOKED_MEALS",
            "veg_non_veg": "VEG",
            "suggested_quantity": 35.0,
            "suggested_unit": "PORTIONS",
            "suggested_portions": 35,
            "advisory_notes": "Packaged cooked breakfast item. Confirm preparation time and storage conditions.",
        },
        {
            "match_keywords": ["dosa", "idli", "idly", "chutney", "vada", "uttapam"],
            "food_name": "Idli / Dosa & Sambar Packs",
            "category": "COOKED_MEALS",
            "veg_non_veg": "VEG",
            "suggested_quantity": 45.0,
            "suggested_unit": "PORTIONS",
            "suggested_portions": 45,
            "advisory_notes": "Keep coconut chutney chilled or separate; verify hot holding for sambar.",
        },
        {
            "match_keywords": ["fish", "meen", "prawn", "seafood"],
            "food_name": "Kerala Fish Curry & Rice",
            "category": "COOKED_MEALS",
            "veg_non_veg": "NON_VEG",
            "suggested_quantity": 30.0,
            "suggested_unit": "PORTIONS",
            "suggested_portions": 30,
            "advisory_notes": "Seafood item — highly perishable. Declare seafood allergen and verify strict temperature control.",
        },
        {
            "match_keywords": ["chicken", "mutton", "beef", "meat", "porotta", "parotta", "egg", "roast"],
            "food_name": "Chicken Curry & Kerala Porotta",
            "category": "COOKED_MEALS",
            "veg_non_veg": "NON_VEG",
            "suggested_quantity": 50.0,
            "suggested_unit": "PORTIONS",
            "suggested_portions": 50,
            "advisory_notes": "Non-vegetarian cooked item. Highly perishable; keep strictly heated or chilled.",
        },
        {
            "match_keywords": ["samosa", "puffs", "cutlet", "snack", "bajji", "pazham pori"],
            "food_name": "Assorted Savory Snacks & Puffs",
            "category": "BAKERY_AND_BREAD",
            "veg_non_veg": "VEG",
            "suggested_quantity": 40.0,
            "suggested_unit": "PORTIONS",
            "suggested_portions": 40,
            "advisory_notes": "Verify whether filling is veg or non-veg and note preparation time clearly.",
        },
        {
            "match_keywords": ["bread", "bun", "bakery", "cake", "pastry", "rusk", "loaf", "biscuit", "cookie"],
            "food_name": "Assorted Whole Wheat Rolls & Buns",
            "category": "BAKERY_AND_BREAD",
            "veg_non_veg": "VEG",
            "suggested_quantity": 40.0,
            "suggested_unit": "PORTIONS",
            "suggested_portions": 40,
            "advisory_notes": "Packaged baked goods. Ambient storage recommended.",
        },
        {
            "match_keywords": ["milk", "curd", "yogurt", "paneer", "cheese", "butter", "dairy"],
            "food_name": "Dairy Products (Milk / Curd / Paneer)",
            "category": "DAIRY_AND_PRODUCE",
            "veg_non_veg": "VEG",
            "suggested_quantity": 10.0,
            "suggested_unit": "KG",
            "suggested_portions": 25,
            "advisory_notes": "Dairy item requires continuous refrigeration. Declare dairy allergen and expiry date.",
        },
        {
            "match_keywords": ["fruit", "banana", "apple", "orange", "mango", "vegetable", "produce", "tomato", "onion"],
            "food_name": "Fresh Fruits & Vegetables",
            "category": "DAIRY_AND_PRODUCE",
            "veg_non_veg": "VEG",
            "suggested_quantity": 15.0,
            "suggested_unit": "KG",
            "suggested_portions": 35,
            "advisory_notes": "Fresh produce. Sort visibly bruised items before handoff and store in a cool dry space.",
        },
        {
            "match_keywords": ["packaged", "sealed", "canned", "dry", "grain", "dal", "flour", "atta", "oil"],
            "food_name": "Sealed Dry Provisions / Packaged Food",
            "category": "PACKAGED_FOOD",
            "veg_non_veg": "VEG",
            "suggested_quantity": 20.0,
            "suggested_unit": "KG",
            "suggested_portions": 50,
            "advisory_notes": "Confirm factory seal is intact and best-before date is in the future before publishing.",
        },
    ]

    @classmethod
    def _match_kerala_hint(cls, notes_hint: Optional[str]) -> Optional[Dict[str, Any]]:
        hint_lower = (notes_hint or "").lower().strip()
        if not hint_lower:
            return None
        # Check specific dishes before the generic biryani/rice/curry entry
        for item in cls.MOCK_KERALA_FOOD_DATABASE[1:] + [cls.MOCK_KERALA_FOOD_DATABASE[0]]:
            if any(k in hint_lower for k in item["match_keywords"]):
                return item
        return None

    @classmethod
    def _local_fallback(cls, notes_hint: Optional[str] = None) -> Dict[str, Any]:
        matched_item = cls._match_kerala_hint(notes_hint) or cls.MOCK_KERALA_FOOD_DATABASE[0]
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
            "is_human_verified_required": True,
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

        prompt_parts = [VISION_DRAFT_PROMPT]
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
                logger.warning("Gemini Vision API returned status %s; trying next free provider.", response.status_code)
                return None

            body = response.json()
            candidates = body.get("candidates") or []
            if not candidates:
                logger.warning("Gemini Vision API returned empty candidates; trying next free provider.")
                return None

            response_parts = (candidates[0].get("content") or {}).get("parts") or []
            raw_text = "".join(str(p.get("text") or "") for p in response_parts).strip()
            if not raw_text:
                return None

            parsed = json.loads(_strip_json_fences(raw_text))
            if not isinstance(parsed, dict):
                return None
            return _normalize_vision_payload(
                parsed,
                extraction_source="GEMINI_VISION_ASSISTED",
                model_name=settings.GEMINI_MODEL,
            )
        except Exception as exc:
            logger.warning("Gemini Vision API call failed (%s); trying next free provider.", type(exc).__name__)
            return None

    @classmethod
    async def _call_openai_compatible_vision(
        cls,
        provider_name: str,
        endpoint: str,
        api_key: str,
        model: str,
        extraction_source: str,
        notes_hint: Optional[str],
        image_data: Optional[Tuple[bytes, str]],
        extra_headers: Optional[Dict[str, str]] = None,
    ) -> Optional[Dict[str, Any]]:
        if not api_key or (image_data is None and not (notes_hint or "").strip()):
            return None

        text_prompt = VISION_DRAFT_PROMPT
        if notes_hint and notes_hint.strip():
            text_prompt += f"\nDonor notes hint: {notes_hint.strip()}"

        content: List[Dict[str, Any]] = [{"type": "text", "text": text_prompt}]
        if image_data is not None:
            raw_bytes, mime_type = image_data
            b64 = base64.b64encode(raw_bytes).decode("ascii")
            content.append(
                {
                    "type": "image_url",
                    "image_url": {"url": f"data:{mime_type};base64,{b64}"},
                }
            )

        headers = {
            "Authorization": f"Bearer {api_key}",
            "Content-Type": "application/json",
        }
        if extra_headers:
            headers.update(extra_headers)

        request_body = {
            "model": model,
            "messages": [{"role": "user", "content": content}],
            "temperature": 0.2,
            "max_tokens": 500,
        }

        try:
            async with httpx.AsyncClient(timeout=25.0) as client:
                response = await client.post(endpoint, headers=headers, json=request_body)
            if response.status_code != 200:
                logger.warning("%s vision returned status %s; trying next free provider.", provider_name, response.status_code)
                return None
            parsed = _extract_json_from_openai_compatible(response.json())
            if not parsed:
                return None
            return _normalize_vision_payload(
                parsed,
                extraction_source=extraction_source,
                model_name=model,
            )
        except Exception as exc:
            logger.warning("%s vision call failed (%s); trying next free provider.", provider_name, type(exc).__name__)
            return None

    @classmethod
    def _classify_with_local_onnx(
        cls,
        image_data: Optional[Tuple[bytes, str]],
        notes_hint: Optional[str],
    ) -> Optional[Dict[str, Any]]:
        if image_data is None or not settings.LOCAL_ONNX_ENABLED:
            return None
        raw_bytes, _ = image_data
        predictions = _run_local_onnx_inference(raw_bytes, top_k=3)
        if not predictions:
            return None

        top = predictions[0]
        confidence = float(top["confidence"])
        hint_match = cls._match_kerala_hint(notes_hint)

        # If donor provided an explicit local Kerala dish name, preserve it while keeping
        # real visual predictions & confidence attached for transparency.
        if hint_match is not None:
            return _normalize_vision_payload(
                {
                    "food_name": hint_match["food_name"],
                    "suggested_category": hint_match["category"],
                    "suggested_veg_non_veg": hint_match["veg_non_veg"],
                    "suggested_quantity": hint_match["suggested_quantity"],
                    "suggested_unit": hint_match["suggested_unit"],
                    "suggested_portions": hint_match["suggested_portions"],
                    "advisory_notes": (
                        f"{hint_match['advisory_notes']} "
                        f"(Local photo check saw {top['display_name']} at {int(round(confidence * 100))}% confidence.)"
                    ),
                },
                extraction_source="LOCAL_ONNX_FOOD101",
                confidence=confidence,
                top_predictions=predictions,
                model_name="swin-finetuned-food101-ONNX (int8)",
            )

        if confidence < settings.LOCAL_ONNX_MIN_CONFIDENCE:
            return None

        meta = _food101_label_to_metadata(top["label"])
        return _normalize_vision_payload(
            meta,
            extraction_source="LOCAL_ONNX_FOOD101",
            confidence=confidence,
            top_predictions=predictions,
            model_name="swin-finetuned-food101-ONNX (int8)",
        )

    @classmethod
    async def analyze_food_photo(
        cls, photo_url: str, notes_hint: Optional[str] = None
    ) -> Dict[str, Any]:
        """
        100% free food auto-detection & listing draft helper.
        Tries configured free cloud vision APIs first (Gemini -> OpenRouter -> Groq),
        then runs the zero-key local quantized Swin Food-101 ONNX model on the actual
        photo pixels, and finally falls back to the expanded Kerala notes detector.
        """
        image_data = _load_image_from_photo_url(photo_url)

        # Tier 1: Google Gemini Vision free tier
        if (settings.GEMINI_API_KEY or "").strip():
            gemini_result = await cls._call_gemini_vision(photo_url, notes_hint, image_data)
            if gemini_result is not None:
                return gemini_result

        # Tier 2: OpenRouter free vision auto-router
        openrouter_key = (settings.OPENROUTER_API_KEY or "").strip()
        if openrouter_key:
            or_result = await cls._call_openai_compatible_vision(
                provider_name="OpenRouter",
                endpoint="https://openrouter.ai/api/v1/chat/completions",
                api_key=openrouter_key,
                model=settings.OPENROUTER_VISION_MODEL,
                extraction_source="OPENROUTER_FREE_VISION",
                notes_hint=notes_hint,
                image_data=image_data,
                extra_headers={"X-Title": "FoodBridge"},
            )
            if or_result is not None:
                return or_result

        # Tier 3: Groq free vision tier
        groq_key = (settings.GROQ_API_KEY or "").strip()
        if groq_key:
            groq_result = await cls._call_openai_compatible_vision(
                provider_name="Groq",
                endpoint="https://api.groq.com/openai/v1/chat/completions",
                api_key=groq_key,
                model=settings.GROQ_VISION_MODEL,
                extraction_source="GROQ_FREE_VISION",
                notes_hint=notes_hint,
                image_data=image_data,
            )
            if groq_result is not None:
                return groq_result

        # Tier 4: Zero-key local quantized Swin Food-101 ONNX vision classifier
        onnx_result = cls._classify_with_local_onnx(image_data, notes_hint)
        if onnx_result is not None:
            return onnx_result

        # Tier 5: Expanded Kerala dish notes/keyword fallback
        return cls._local_fallback(notes_hint)
