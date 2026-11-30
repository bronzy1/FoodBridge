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
