# Changelog

All notable changes to **FoodBridge** are documented in this file.

## [2.0.0] - 2026-12-30

### Added
- **PRD v2.0 Alignment**: Dual recipient pathways (`ORGANIZATION`, `INDIVIDUAL`, `BOTH`), private `IndividualRecipientProfile` with consent and no public directory, task-scoped privacy masking, trusted-verifier handoff confirmation, failed-delivery escalation and reassignment, and unified PRD v2.0 status lifecycle.
- **Explainable Rules-Based Matching**: Hard eligibility gates plus deterministic 35/30/25/10 weighted scoring (pickup feasibility, urgency, quantity/capacity fit, recipient preference) with transparent per-factor breakdown; explicitly labeled as rules-based, not AI.
- **Backend APIs**: Individual recipient offers and requests, editable donations (`PATCH /api/v1/donations/{id}`), claim confirmation, donor edit/cancel notifications, admin individual-recipient review queue, donation flagging, task reassignment, status events, and admin actions.
- **Android UI**: PRD v2.0 Warm Ivory / Forest Green / Sage / Harvest / Charcoal palette with accessible dark mode, Home / Discover / Activity / Profile bottom tabs, individual recipient onboarding and offer flow, donor edit/cancel, admin review/override actions, `1.35x` font-scale tolerance, reduced motion, and Malayalam starter strings.
- **Release Build**: Bumped Android version to `2.0.0` (`versionCode = 6`) and built signed release APK `ALL APKs/FoodBridge-v2.0.apk` and `FoodBridge.apk`.

### Verified
- Backend `pytest` suite: **27/27** passing (including PRD v2.0 feature tests).
- Android unit tests: **66/66** passing (`testDebugUnitTest`).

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
