# Changelog

All notable changes to **FoodBridge** are documented in this file.

## [0.5.0] - 2026-11-30

### Added
- **Backend Photo Upload & Static Serving**: Added `POST /api/v1/donations/upload-photo` with file validation and `/uploads` static serving (`backend/app/api/v1/donations.py`, `backend/app/main.py`, `backend/app/core/config.py`).
- **Gemini Vision Integration**: Updated `AIVisionService.analyze_food_photo` (`backend/app/services/ai_vision.py`) to load local `/uploads/...` bytes safely (with path-traversal guards) and call Gemini `generateContent` (`GEMINI_MODEL`, default `gemini-2.5-flash`) with local Kerala cuisine fallback.
- **PostgreSQL / Supabase Support**: Added `asyncpg>=0.29.0` to `backend/requirements.txt` and initialized the 18-table schema on Supabase PostgreSQL (`ap-south-1`).
- **Android Photo Upload & AI Draft Wiring**: Wired multipart photo upload, `/uploads/...` URL resolution, and Gemini Vision source display in the Android Donor flow (`FoodBridgeApiService.kt`, `FoodBridgeRepository.kt`, `DonorScreens.kt`, `DonorViewModel.kt`).
- **Release Build**: Bumped Android version to `0.5.0` (`versionCode = 5`) and built signed release APK `ALL APKs/FoodBridge-v0.5.apk` and `FoodBridge.apk`.

### Verified
- Backend `pytest` suite: **22/22** passing (including `backend/tests/test_photo_upload_and_ai_vision.py`).
- Android unit tests: **55/55** passing (`testDebugUnitTest`), `lintDebug` clean.

## [0.4.0] - 2026-11-27
- Centered Kerala demo and Trivandrum landmarks with natural names; built `ALL APKs/FoodBridge-v0.4.apk`.

## [0.3.0] - 2026-11-27
- Added signed release APKs in `ALL APKs/` (`FoodBridge-v0.2.apk`, `FoodBridge-v0.3.apk`).

## [0.2.0] - 2026-11-27
- Redesigned monochrome FoodBridge Android app with animated B&W auth hero.
