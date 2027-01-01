import base64
import json
from datetime import datetime, timedelta, timezone
from pathlib import Path
from unittest.mock import AsyncMock, patch

import httpx
import pytest
from fastapi.staticfiles import StaticFiles
from httpx import ASGITransport, AsyncClient
from starlette.routing import Mount

from backend.app.core.config import settings
from backend.app.core.database import Base, engine
from backend.app.main import app
from backend.app.services.ai_vision import AIVisionService, resolve_local_upload_path

# Minimal valid image headers/bytes
VALID_JPEG_BYTES = b"\xff\xd8\xff\xe0\x00\x10JFIF\x00\x01\x01\x00\x00\x01\x00\x01\x00\x00\xff\xd9"
VALID_PNG_BYTES = b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR\x00\x00\x00\x01\x00\x00\x00\x01\x08\x02\x00\x00\x00\x90wS\xde"
VALID_WEBP_BYTES = b"RIFF\x18\x00\x00\x00WEBPVP8 \x0c\x00\x00\x00\x00\x00\x00\x00\x00\x00\x00\x00"


@pytest.fixture
def isolated_uploads_dir(tmp_path, monkeypatch):
    uploads_dir = tmp_path / "uploads"
    uploads_dir.mkdir(parents=True, exist_ok=True)
    monkeypatch.setattr(settings, "UPLOADS_DIR", str(uploads_dir))

    uploads_mount = next(
        (r for r in app.routes if isinstance(r, Mount) and r.path == "/uploads"),
        None,
    )
    assert uploads_mount is not None
    orig_app = uploads_mount.app
    uploads_mount.app = StaticFiles(directory=str(uploads_dir))
    try:
        yield uploads_dir
    finally:
        uploads_mount.app = orig_app


async def _reset_db_and_register(client: AsyncClient, phone: str, role: str, full_name: str):
    res = await client.post(
        "/api/v1/auth/register",
        json={
            "phone_number": phone,
            "password": "password123",
            "full_name": full_name,
            "role": role,
        },
    )
    assert res.status_code == 201
    return {"Authorization": f"Bearer {res.json()['access_token']}"}


@pytest.mark.asyncio
async def test_photo_upload_validation_and_static_serving(isolated_uploads_dir, monkeypatch):
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.drop_all)
        await conn.run_sync(Base.metadata.create_all)

    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as client:
        # Unauthenticated rejected
        unauth = await client.post(
            "/api/v1/donations/upload-photo",
            files={"file": ("food.jpg", VALID_JPEG_BYTES, "image/jpeg")},
        )
        assert unauth.status_code == 401

        rec_headers = await _reset_db_and_register(client, "+919847110001", "RECIPIENT", "NGO User")
        ind_headers = await _reset_db_and_register(client, "+919847110002", "INDIVIDUAL", "Household Donor")

        # Recipient cannot upload donation photos
        forbidden = await client.post(
            "/api/v1/donations/upload-photo",
            headers=rec_headers,
            files={"file": ("food.jpg", VALID_JPEG_BYTES, "image/jpeg")},
        )
        assert forbidden.status_code == 403

        # Empty file rejected
        empty_res = await client.post(
            "/api/v1/donations/upload-photo",
            headers=ind_headers,
            files={"file": ("empty.jpg", b"", "image/jpeg")},
        )
        assert empty_res.status_code == 400

        # Non-image MIME rejected
        bad_mime = await client.post(
            "/api/v1/donations/upload-photo",
            headers=ind_headers,
            files={"file": ("notes.txt", b"hello", "text/plain")},
        )
        assert bad_mime.status_code == 400

        # Disguised non-image payload with image/jpeg header rejected
        disguised = await client.post(
            "/api/v1/donations/upload-photo",
            headers=ind_headers,
            files={"file": ("fake.jpg", b"<script>alert(1)</script>", "image/jpeg")},
        )
        assert disguised.status_code == 400

        # Oversized payload rejected with 413
        monkeypatch.setattr(settings, "MAX_PHOTO_UPLOAD_BYTES", 16)
        too_big = await client.post(
            "/api/v1/donations/upload-photo",
            headers=ind_headers,
            files={"file": ("big.jpg", VALID_JPEG_BYTES, "image/jpeg")},
        )
        assert too_big.status_code == 413
        monkeypatch.setattr(settings, "MAX_PHOTO_UPLOAD_BYTES", 10 * 1024 * 1024)

        # Path traversal filename is ignored; UUID filename generated & static file served
        for ext_mime, payload, expected_ext, expected_mime in [
            ("image/jpg", VALID_JPEG_BYTES, ".jpg", "image/jpeg"),
            ("image/png", VALID_PNG_BYTES, ".png", "image/png"),
            ("image/webp", VALID_WEBP_BYTES, ".webp", "image/webp"),
        ]:
            up_res = await client.post(
                "/api/v1/donations/upload-photo",
                headers=ind_headers,
                files={"file": ("../../evil_name.bin", payload, ext_mime)},
            )
            assert up_res.status_code == 201
            body = up_res.json()
            assert body["photo_url"].startswith("/uploads/donations/")
            assert body["file_name"].endswith(expected_ext)
            assert ".." not in body["photo_url"]
            assert body["mime_type"] == expected_mime
            assert body["file_size_bytes"] == len(payload)

            static_res = await client.get(body["photo_url"])
            assert static_res.status_code == 200
            assert static_res.content == payload


@pytest.mark.asyncio
async def test_ai_vision_gemini_integration_and_fallback(isolated_uploads_dir, monkeypatch):
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.drop_all)
        await conn.run_sync(Base.metadata.create_all)

    # Path traversal check
    assert resolve_local_upload_path("/uploads/../../etc/passwd") is None
    assert resolve_local_upload_path("/uploads/") is None

    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as client:
        donor_headers = await _reset_db_and_register(client, "+919847110003", "INDIVIDUAL", "Meera Nair")

        up_res = await client.post(
            "/api/v1/donations/upload-photo",
            headers=donor_headers,
            files={"file": ("sadya.png", VALID_PNG_BYTES, "image/png")},
        )
        assert up_res.status_code == 201
        photo_url = up_res.json()["photo_url"]

        # 1. Without GEMINI_API_KEY -> local fallback
        monkeypatch.setattr(settings, "GEMINI_API_KEY", "")
        local_res = await client.post(
            "/api/v1/donations/ai-draft",
            headers=donor_headers,
            json={"photo_url": photo_url, "notes_hint": "Kerala sadya and sambar"},
        )
        assert local_res.status_code == 200
        local_data = local_res.json()
        assert local_data["food_name"] == "Kerala Feast / Sadya Surplus"
        assert local_data["extraction_source"] == "LOCAL_FOOD_DETECTOR"
        assert "NEVER" in local_data["disclaimer"] or "NOT certify" in local_data["disclaimer"]

        # 2. With GEMINI_API_KEY -> sends inline_data of uploaded image to Gemini REST API
        monkeypatch.setattr(settings, "GEMINI_API_KEY", "test-gemini-key")
        captured = {}

        class FakeGeminiAsyncClient:
            def __init__(self, *args, **kwargs):
                pass

            async def __aenter__(self):
                return self

            async def __aexit__(self, exc_type, exc, tb):
                return False

            async def post(self, url, headers=None, json=None, **kwargs):
                captured["url"] = url
                captured["headers"] = headers
                captured["json"] = json
                gemini_payload = {
                    "candidates": [
                        {
                            "content": {
                                "parts": [
                                    {
                                        "text": (
                                            "```json\n"
                                            '{"food_name": "Appam & Vegetable Stew", '
                                            '"suggested_category": "COOKED_MEALS", '
                                            '"suggested_veg_non_veg": "VEG", '
                                            '"suggested_quantity": 25, '
                                            '"suggested_unit": "PORTIONS", '
                                            '"suggested_portions": 25, '
                                            '"advisory_notes": "Keep stew warm in insulated steel vessel."}'
                                            "\n```"
                                        )
                                    }
                                ]
                            }
                        }
                    ]
                }
                return httpx.Response(200, json=gemini_payload, request=httpx.Request("POST", url))

        with patch("backend.app.services.ai_vision.httpx.AsyncClient", FakeGeminiAsyncClient):
            gem_res = await client.post(
                "/api/v1/donations/ai-draft",
                headers=donor_headers,
                json={"photo_url": photo_url, "notes_hint": "breakfast containers"},
            )

        assert gem_res.status_code == 200
        gem_data = gem_res.json()
        assert gem_data["food_name"] == "Appam & Vegetable Stew"
        assert gem_data["suggested_category"] == "COOKED_MEALS"
        assert gem_data["suggested_portions"] == 25
        assert gem_data["extraction_source"] == "GEMINI_VISION_ASSISTED"
        assert "ADVISORY DRAFT ONLY" in gem_data["disclaimer"]

        assert captured["headers"]["x-goog-api-key"] == "test-gemini-key"
        parts = captured["json"]["contents"][0]["parts"]
        assert "breakfast containers" in parts[0]["text"]
        assert parts[1]["inline_data"]["mime_type"] == "image/png"
        assert parts[1]["inline_data"]["data"] == base64.b64encode(VALID_PNG_BYTES).decode("ascii")

        # 3. Upstream Gemini failure seamlessly falls back to local detector
        class FailingGeminiAsyncClient:
            def __init__(self, *args, **kwargs):
                pass

            async def __aenter__(self):
                return self

            async def __aexit__(self, exc_type, exc, tb):
                return False

            async def post(self, url, **kwargs):
                raise httpx.ConnectError("Network unreachable")

        with patch("backend.app.services.ai_vision.httpx.AsyncClient", FailingGeminiAsyncClient):
            fallback_res = await client.post(
                "/api/v1/donations/ai-draft",
                headers=donor_headers,
                json={"photo_url": photo_url, "notes_hint": "fresh bakery buns"},
            )

        assert fallback_res.status_code == 200
        fb_data = fallback_res.json()
        assert fb_data["food_name"] == "Assorted Whole Wheat Rolls & Buns"
        assert fb_data["extraction_source"] == "LOCAL_FOOD_DETECTOR"

        # 3b. Malformed JSON response from Gemini also falls back cleanly
        class MalformedGeminiAsyncClient:
            def __init__(self, *args, **kwargs):
                pass

            async def __aenter__(self):
                return self

            async def __aexit__(self, exc_type, exc, tb):
                return False

            async def post(self, url, **kwargs):
                bad_payload = {"candidates": [{"content": {"parts": [{"text": "not-valid-json"}]}}]}
                return httpx.Response(200, json=bad_payload, request=httpx.Request("POST", url))

        with patch("backend.app.services.ai_vision.httpx.AsyncClient", MalformedGeminiAsyncClient):
            malformed_res = await client.post(
                "/api/v1/donations/ai-draft",
                headers=donor_headers,
                json={"photo_url": photo_url, "notes_hint": "chicken roast"},
            )

        assert malformed_res.status_code == 200
        mal_data = malformed_res.json()
        assert mal_data["food_name"] == "Chicken Curry & Kerala Porotta"
        assert mal_data["extraction_source"] == "LOCAL_FOOD_DETECTOR"
        assert "ADVISORY DRAFT ONLY" in mal_data["disclaimer"]

        # 4. Creating a donation draft with the uploaded photo_url stores it cleanly
        now = datetime.now(timezone.utc)
        draft_res = await client.post(
            "/api/v1/donations/draft",
            headers=donor_headers,
            json={
                "title": "Appam & Stew Surplus",
                "food_category": "COOKED_MEALS",
                "food_source_type": "HOMEMADE",
                "veg_non_veg": "VEG",
                "total_quantity": 25.0,
                "unit": "PORTIONS",
                "estimated_portions": 25,
                "preparation_timestamp": now.isoformat(),
                "consume_by_timestamp": (now + timedelta(hours=3)).isoformat(),
                "pickup_start_timestamp": now.isoformat(),
                "pickup_end_timestamp": (now + timedelta(hours=2)).isoformat(),
                "storage_condition_declared": "HEATED_WARMER",
                "allergens_declared": [],
                "pickup_address": "Panampilly Nagar, Kochi",
                "latitude": 9.96,
                "longitude": 76.29,
                "photo_urls": [photo_url],
            },
        )
        assert draft_res.status_code == 201
        assert draft_res.json()["photo_urls"] == [photo_url]


@pytest.mark.asyncio
async def test_free_multi_provider_cascade_and_local_onnx(isolated_uploads_dir, monkeypatch):
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.drop_all)
        await conn.run_sync(Base.metadata.create_all)

    monkeypatch.setattr(settings, "GEMINI_API_KEY", "")
    monkeypatch.setattr(settings, "OPENROUTER_API_KEY", "")
    monkeypatch.setattr(settings, "GROQ_API_KEY", "")

    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as client:
        donor_headers = await _reset_db_and_register(client, "+919847110099", "INDIVIDUAL", "Anjali Menon")

        # 1. OpenRouter free vision auto-router when OPENROUTER_API_KEY is configured
        monkeypatch.setattr(settings, "OPENROUTER_API_KEY", "or-free-test-key")
        or_captured = {}

        class FakeOpenRouterClient:
            def __init__(self, *args, **kwargs):
                pass

            async def __aenter__(self):
                return self

            async def __aexit__(self, exc_type, exc, tb):
                return False

            async def post(self, url, headers=None, json=None, **kwargs):
                or_captured["url"] = url
                or_captured["headers"] = headers
                or_captured["json"] = json
                return httpx.Response(
                    200,
                    json={
                        "choices": [
                            {
                                "message": {
                                    "content": (
                                        '{"food_name": "Puttu & Kadala Curry", '
                                        '"suggested_category": "COOKED_MEALS", '
                                        '"suggested_veg_non_veg": "VEG", '
                                        '"suggested_quantity": 18, '
                                        '"suggested_unit": "PORTIONS", '
                                        '"suggested_portions": 18, '
                                        '"advisory_notes": "Keep curry warm and covered."}'
                                    )
                                }
                            }
                        ]
                    },
                    request=httpx.Request("POST", url),
                )

        with patch("backend.app.services.ai_vision.httpx.AsyncClient", FakeOpenRouterClient):
            res_or = await client.post(
                "/api/v1/donations/ai-draft",
                headers=donor_headers,
                json={"photo_url": "", "notes_hint": "morning breakfast"},
            )
        assert res_or.status_code == 200
        data_or = res_or.json()
        assert data_or["extraction_source"] == "OPENROUTER_FREE_VISION"
        assert data_or["food_name"] == "Puttu & Kadala Curry"
        assert data_or["model_name"] == settings.OPENROUTER_VISION_MODEL
        assert or_captured["url"] == "https://openrouter.ai/api/v1/chat/completions"
        assert or_captured["headers"]["Authorization"] == "Bearer or-free-test-key"

        # 2. Groq free vision fallback when OpenRouter key is unset
        monkeypatch.setattr(settings, "OPENROUTER_API_KEY", "")
        monkeypatch.setattr(settings, "GROQ_API_KEY", "groq-free-test-key")

        class FakeGroqClient:
            def __init__(self, *args, **kwargs):
                pass

            async def __aenter__(self):
                return self

            async def __aexit__(self, exc_type, exc, tb):
                return False

            async def post(self, url, headers=None, json=None, **kwargs):
                assert url == "https://api.groq.com/openai/v1/chat/completions"
                return httpx.Response(
                    200,
                    json={
                        "choices": [
                            {
                                "message": {
                                    "content": (
                                        '{"food_name": "Kerala Fish Curry", '
                                        '"suggested_category": "COOKED_MEALS", '
                                        '"suggested_veg_non_veg": "NON_VEG", '
                                        '"suggested_quantity": 12, '
                                        '"suggested_unit": "PORTIONS", '
                                        '"suggested_portions": 12, '
                                        '"advisory_notes": "Seafood allergen; keep chilled or hot."}'
                                    )
                                }
                            }
                        ]
                    },
                    request=httpx.Request("POST", url),
                )

        with patch("backend.app.services.ai_vision.httpx.AsyncClient", FakeGroqClient):
            res_gq = await client.post(
                "/api/v1/donations/ai-draft",
                headers=donor_headers,
                json={"photo_url": "", "notes_hint": "fish meal"},
            )
        assert res_gq.status_code == 200
        data_gq = res_gq.json()
        assert data_gq["extraction_source"] == "GROQ_FREE_VISION"
        assert data_gq["suggested_veg_non_veg"] == "NON_VEG"
        assert data_gq["model_name"] == settings.GROQ_VISION_MODEL

        # 3. Zero-key expanded Kerala fallback when no keys & no image bytes
        monkeypatch.setattr(settings, "GROQ_API_KEY", "")
        for hint, expected_name, expected_cat, expected_veg in [
            ("hot appam and veg stew", "Appam & Vegetable Stew", "COOKED_MEALS", "VEG"),
            ("puttu with kadala", "Puttu & Kadala Curry", "COOKED_MEALS", "VEG"),
            ("meen curry rice", "Kerala Fish Curry & Rice", "COOKED_MEALS", "NON_VEG"),
            ("fresh curd and paneer", "Dairy Products (Milk / Curd / Paneer)", "DAIRY_AND_PRODUCE", "VEG"),
            ("sealed dry flour packets", "Sealed Dry Provisions / Packaged Food", "PACKAGED_FOOD", "VEG"),
        ]:
            fb = await client.post(
                "/api/v1/donations/ai-draft",
                headers=donor_headers,
                json={"photo_url": "", "notes_hint": hint},
            )
            assert fb.status_code == 200
            body = fb.json()
            assert body["extraction_source"] == "LOCAL_FOOD_DETECTOR"
            assert body["food_name"] == expected_name
            assert body["suggested_category"] == expected_cat
            assert body["suggested_veg_non_veg"] == expected_veg

        # 3b. Quantity parsing from donor notes (portions and kg)
        qty_portions = await client.post(
            "/api/v1/donations/ai-draft",
            headers=donor_headers,
            json={"photo_url": "", "notes_hint": "25 portions of hot appam and stew"},
        )
        assert qty_portions.status_code == 200
        assert qty_portions.json()["suggested_quantity"] == 25.0
        assert qty_portions.json()["suggested_unit"] == "PORTIONS"
        assert qty_portions.json()["suggested_portions"] == 25

        qty_kg = await client.post(
            "/api/v1/donations/ai-draft",
            headers=donor_headers,
            json={"photo_url": "", "notes_hint": "8 kg fresh bananas"},
        )
        assert qty_kg.status_code == 200
        assert qty_kg.json()["suggested_quantity"] == 8.0
        assert qty_kg.json()["suggested_unit"] == "KG"
        assert qty_kg.json()["suggested_portions"] == 20

        # 4. Zero-key local ONNX model path with a real 224x224 JPEG (mocked inference for speed/determinism)
        import io
        from PIL import Image

        buf = io.BytesIO()
        Image.new("RGB", (128, 128), color=(210, 140, 60)).save(buf, format="JPEG")
        real_jpeg_bytes = buf.getvalue()

        up_real = await client.post(
            "/api/v1/donations/upload-photo",
            headers=donor_headers,
            files={"file": ("samosa_plate.jpg", real_jpeg_bytes, "image/jpeg")},
        )
        assert up_real.status_code == 201
        real_photo_url = up_real.json()["photo_url"]

        fake_preds = [
            {"label": "samosa", "display_name": "Samosa (Savory Pastry)", "confidence": 0.94, "category": "COOKED_MEALS", "veg_non_veg": "VEG"},
            {"label": "spring_rolls", "display_name": "Spring Rolls / Savory Rolls", "confidence": 0.04, "category": "COOKED_MEALS", "veg_non_veg": "VEG"},
            {"label": "dumplings", "display_name": "Dumplings", "confidence": 0.02, "category": "COOKED_MEALS", "veg_non_veg": "NON_VEG"},
        ]
        with patch("backend.app.services.ai_vision._run_local_onnx_inference", return_value=fake_preds):
            onnx_res = await client.post(
                "/api/v1/donations/ai-draft",
                headers=donor_headers,
                json={"photo_url": real_photo_url, "notes_hint": ""},
            )
        assert onnx_res.status_code == 200
        onnx_data = onnx_res.json()
        assert onnx_data["extraction_source"] == "LOCAL_ONNX_FOOD101"
        assert onnx_data["food_name"] == "Samosa / Savory Pastries"
        assert onnx_data["confidence"] == 0.94
        assert len(onnx_data["top_predictions"]) == 3
        assert onnx_data["model_name"] == "swin-finetuned-food101-ONNX (int8)"
        assert onnx_data["is_human_verified_required"] is True
        assert "ADVISORY DRAFT ONLY" in onnx_data["disclaimer"]

        # 4b. When local ONNX model files are installed, run genuine pixel inference end-to-end
        model_file = Path(settings.LOCAL_ONNX_MODEL_DIR) / "model_int8.onnx"
        if model_file.is_file():
            live_res = await client.post(
                "/api/v1/donations/ai-draft",
                headers=donor_headers,
                json={"photo_url": real_photo_url, "notes_hint": "evening samosa snacks"},
            )
            assert live_res.status_code == 200
            live_data = live_res.json()
            assert live_data["extraction_source"] == "LOCAL_ONNX_FOOD101"
            assert live_data["confidence"] is not None
            assert 0.0 <= live_data["confidence"] <= 1.0
            assert len(live_data["top_predictions"]) == 3
