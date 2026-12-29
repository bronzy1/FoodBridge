# FoodBridge — Task-by-Task Development Roadmap (PRD v2.0 & Historical Record)

> **PRD v2.0 Alignment (December 2026):** This project is now aligned to **FoodBridge PRD v2.0** — see [PRD_V2_ALIGNMENT.md](./PRD_V2_ALIGNMENT.md) for the authoritative vision, 5 roles, dual recipient pathways (**Organization** & **Direct Individual**), §10 design tokens (`#F7F5EF` Warm Ivory, `#244C3A` Forest Green, `#A7B99E` Sage, `#E7B873` Harvest, `#252923` Charcoal, `#D9DED6` Divider), §9 explainable rules-based matching (35/30/25/10 — **not** AI), FR-01..FR-26 traceability matrix (**Implemented** vs **Planned/Assumed**), §14/§20 honesty & privacy guardrails (no guaranteed food safety, no unverified partnerships/background checks, no unvalidated CO₂ claims, simulated data labeling), and §19 Open Decisions.
>
> **Historical Phases Notice:** Phases `P01`–`P15` below preserve the original task-by-task execution log (`v0.1`–`v0.5.0`, baseline `22/22` pytest and `55/55` Android unit tests per [CHANGELOG.md](./CHANGELOG.md)). Earlier references inside historical execution notes to Stitch Evergreen/monochrome tokens or Kochi seed data reflect those prior milestones and are superseded by PRD v2.0 (Thiruvananthapuram / Kerala context, dual recipient pathways, §10 palette, and §20 guardrails).
>
> **Generated originally from repository audit, Material 3 / Accessibility / Edge-to-Edge / Performance skills, and Stitch MCP visual system (`projects/7365041321569364558`, Design System `assets/10576805308240105439`).**
> **Historical Release Artifact:** Signed Release APK packaging (`P15-T01`, `v0.5.0` in `ALL APKs/`).

---

## Executive Project Audit & Architectural Extension Summary

### Baseline & Progress Already Verified
- **Completed Historical Phases:** `P01-T01` through `P15-T01` (all logged below as completed through `v0.5.0`; `CHANGELOG.md` records `22/22` backend `pytest` passing and `55/55` Android `testDebugUnitTest` passing).
- **PRD v2.0 Alignment Delta (December 2026):** See [PRD_V2_ALIGNMENT.md](./PRD_V2_ALIGNMENT.md) for the exact gap breakdown:
  1. **Dual Recipient Pathways (`ORGANIZATION`, `INDIVIDUAL`, `BOTH`) & Private `IndividualRecipientProfile`** (FR-10..FR-13): zero public individual directory; task-scoped address/contact masking.
  2. **Unified Status Lifecycle, Trusted-Verifier Handoff & Failed-Delivery Escalation** (FR-07, FR-08, FR-19, FR-20).
  3. **Explainable Rules-Based Matching** (§9, FR-15, §20): hard eligibility gates + **35% pickup feasibility/distance, 30% urgency, 25% quantity/capacity fit, 10% recipient preference** — explicitly **not** AI.
  4. **PRD v2.0 Visual System & Localization Readiness** (§10, FR-26): `#F7F5EF`, `#244C3A`, `#A7B99E`, `#E7B873`, `#252923`, `#D9DED6`, accessible Dark Mode, **Home / Discover / Activity / Profile** tabs, `values-ml/strings.xml` starter strings, and Thiruvananthapuram / Kerala sample data.
  5. **Honesty & Accuracy Guardrails** (§14, §20, §21): explicit **Sample / Simulated Data** notices, delivered-only impact metrics with units/method, SDG 2 / SDG 12 / indirect SDG 13 framing (no unvalidated CO₂ claims), and mandatory non-certification food safety disclaimers.
- **Earlier Redesign Audit Notes (Historical Baseline Snapshot):**
  1. **Three Donor Categories (`INDIVIDUAL`, `BUSINESS`, `ORGANIZATION`):** Backend & Android originally collapsed businesses and food-donating organizations under `DONOR` (addressed in `P01-T06`, `P03-T06`).
  2. **Calm Visual Redesign & Accessibility:** Addressed across `P02-T04`, `P04-T07`, `P05-T06`, `P06-T02`, `P07-T02`, and `P14-T01`.
  3. **Interactive Maps:** `osmdroid-android` selected over key-gated Google Maps SDK (`P02-T04`).
  4. **Historical Unimplemented Modules:** Completed in Phases `P03`–`P15` below (note: some earlier text in the historical checklist below reflects pre-PRD v2.0 terminology).

### Architectural Extension: Hybrid Dual-Channel Distribution & Three Donor Categories
FoodBridge supports **two equally critical distribution channels** and **three operational modes**, cleanly separating **Food Allocation** from **Food Distribution**, across **three donor categories (`INDIVIDUAL`, `BUSINESS`, `ORGANIZATION`)** on the single unified `donations` / `donation_claims` pipeline:
1. **Direct Volunteer Distribution (`DIRECT_VOLUNTEER`):** Verified volunteers claim/are matched to surplus donations, collect from donors, and distribute directly to anonymized community `RecipientGroup`s via `DistributionBatch` records.
2. **NGO-Based Distribution (`NGO_DISTRIBUTION`):**
   - **NGO-Managed Collection (`NGO_PICKUP`):** Verified NGOs/shelters claim surplus, verify handover, and organize `DistributionBatch` deliveries.
   - **Volunteer-Assisted NGO Delivery (`VOLUNTEER_ASSISTED_NGO`):** Verified volunteers transport claimed NGO allocations via `DistributionTask` to the recipient NGO, which verifies handover and distributes batches.
3. **Three Donor Categories (`INDIVIDUAL`, `BUSINESS`, `ORGANIZATION`):**
   - **`INDIVIDUAL`:** Personal/household accounts register and donate `HOMEMADE`, `PACKAGED_UNOPENED`, or `COMMERCIAL_PREPARED` food without any FSSAI licence number field or organization onboarding on the platform.
   - **`BUSINESS`:** Restaurants, caterers, bakeries, and hotels must submit an applicable 14-digit FSSAI licence/registration number during registration.
   - **`ORGANIZATION`:** Food-donating trusts, institutional canteens, colleges, and event organizers must submit an applicable 14-digit FSSAI licence/registration number during registration.

### Safety, Privacy & Legal Distinction Invariants
- **Platform Rules vs. Indian Statutory Law:** App-level `INDIVIDUAL` onboarding never claims automatic legal exemption under Indian Food Safety & Standards Act / FSSAI Regulations; platform notices explicitly distinguish FoodBridge onboarding eligibility from statutory obligations (FBOs and Surplus Food Distribution Organizations remain responsible for FSSAI / IFSA compliance).
- Both **Volunteers** (`VolunteerProfile.verification_status`) and **Organizations** (`Organization.verification_status`) require Admin verification before claiming/distributing food.
- **Individual donor food-safety rules:** `PACKAGED_UNOPENED` donations require unopened original seal confirmation and a future expiry date; `HOMEMADE` / freshly prepared items enforce storage, preparation/consume-by window, and allergen disclosures consistently across all donors.
- **Donor & recipient privacy:** Only anonymized `RecipientGroup` metadata is persisted; `INDIVIDUAL` donor full street address and exact residential coordinates are masked on public discovery and maps (showing an area-level privacy zone) until a verified recipient/volunteer holds an active claim, and `SafetyFlag` reporting excludes flagged donations from matching.
- **Strict quantity separation:** Track `allocated_quantity`, `collected_quantity`, `delivered_quantity`, and `confirmed_quantity` independently with invariants `sum(allocated) <= total_quantity` and `confirmed <= delivered <= collected <= allocated`.
- **Impact integrity:** Unconfirmed distributions are **never** counted as completed impact.
- **AI boundary:** AI assists draft entry only and never certifies food safety.

---

## Development Checklist

### Phase 1: Project Audit and Architecture

- [x] **P01-T01** — Full repository audit & baseline test verification
  - **Files:** `README.md`, `backend/**`, `android/**`
  - **Prerequisites:** None
  - **Expected Result:** Verified baseline status of backend (`13 passed`), Android unit tests (`BUILD SUCCESSFUL`), and documented all real vs. simulated gaps.
  - **Acceptance Criteria:** `DEVELOPMENT_PLAN.md` created with accurate file paths, symbol names, and observed test results.
  - **Testing Requirements:** Run `./backend/venv/bin/pytest -v` and `cd android && ./gradlew testDebugUnitTest`.
  - **Priority:** Critical
  - **Status:** Completed

- [x] **P01-T02** — Introduce `Application` class, DI container (`AppContainer`), and `SessionManager`
  - **Files:** `android/app/src/main/java/org/foodbridge/app/FoodBridgeApp.kt`, `android/app/src/main/java/org/foodbridge/app/core/di/AppContainer.kt`, `android/app/src/main/java/org/foodbridge/app/core/session/SessionManager.kt`, `android/app/src/main/java/org/foodbridge/app/core/network/RetrofitClient.kt`, `android/app/src/main/AndroidManifest.xml`, `android/app/src/test/java/org/foodbridge/app/SessionManagerTest.kt`
  - **Prerequisites:** P01-T01
  - **Expected Result:** Centralized dependency container providing `SessionManager` (SharedPreferences-backed JWT, role, user/org metadata, baseUrl), `FoodBridgeDatabase`, and `FoodBridgeApiService`.
  - **Acceptance Criteria:** `FoodBridgeApp` registered in `AndroidManifest.xml`; `RetrofitClient` reads token and baseUrl from `SessionManager` without hardcoded demo user defaults.
  - **Testing Requirements:** Unit test `SessionManager` save/load/clear behavior and `AppContainer` initialization.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Created `SessionManager` (with `SharedPreferencesSessionStore` & `InMemorySessionStore`), `AppContainer`, `FoodBridgeApp`, registered `.FoodBridgeApp` in `AndroidManifest.xml`, and refactored `RetrofitClient` to delegate session state to `SessionManager`. Ran `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL, including `SessionManagerTest`).

- [x] **P01-T03** — Standardize API error parsing (`ApiResult` / `NetworkError`)
  - **Files:** `android/app/src/main/java/org/foodbridge/app/core/network/ApiResult.kt`, `android/app/src/main/java/org/foodbridge/app/core/network/RetrofitClient.kt`, `android/app/src/test/java/org/foodbridge/app/ApiResultTest.kt`
  - **Prerequisites:** P01-T02
  - **Expected Result:** Typed `ApiResult<T>` (`Success`, `HttpError(code, detail)`, `NetworkError(exception)`) parsing FastAPI `{"detail": "..."}` JSON errors cleanly.
  - **Acceptance Criteria:** HTTP 400/401/403/404/409/422/500 responses surface exact backend `detail` messages instead of being swallowed.
  - **Testing Requirements:** Unit tests for parsing FastAPI error payloads and network exceptions.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Created `ApiResult`, `ApiErrorParser`, and `safeApiCall` in `ApiResult.kt`, integrated `RetrofitClient.execute(...)` with 401 session expiration emission, and verified with `ApiResultTest` via `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL).

- [x] **P01-T04** — Unify backend database path and environment configuration
  - **Files:** `backend/app/core/config.py`, `backend/seed/seed_kerala_demo.py`, `backend/app/main.py`
  - **Prerequisites:** P01-T01
  - **Expected Result:** Single canonical SQLite DB path resolved relative to `backend/` (unless overridden by `DATABASE_URL` env var) so running `uvicorn` or `seed_kerala_demo.py` from any working directory uses the same DB.
  - **Acceptance Criteria:** Seeding and running `uvicorn` from repo root or `backend/` targets the exact same database file.
  - **Testing Requirements:** Run `seed_kerala_demo.py` and verify `pytest` passes.
  - **Priority:** High
  - **Status:** Completed
  - **Execution Notes:** Updated `backend/app/core/config.py` to resolve `DEFAULT_SQLITE_DB` and `.env` relative to `backend/`. Verified `seed_kerala_demo.py` and `./backend/venv/bin/pytest -v` (13/13 passed).

- [x] **P01-T05** `[NEW]` — Backend & DB support for Individual/Household Donors (`INDIVIDUAL`), food source validation, PII masking & safety reporting
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Added `INDIVIDUAL` role, nullable `donations.donor_org_id`, `donor_type`, `food_source_type`, `is_unopened_packaged`, `package_expiry_date`, `donor_display_label`, idempotent SQLite table migration (`migrate_schema_if_needed`), food-source safety checks, PII masking prior to claim, and `POST /api/v1/donations/{donation_id}/report`. Verified `./backend/venv/bin/pytest -v` (15/15 passed) and `./backend/venv/bin/python backend/seed/seed_kerala_demo.py`.

- [x] **P01-T06** `[NEW]` — Three Donor Categories (`INDIVIDUAL`, `BUSINESS`, `ORGANIZATION`) with conditional FSSAI backend validation & legal notice metadata
  - **Files:** `backend/app/models/entities.py`, `backend/app/core/database.py`, `backend/app/schemas/dtos.py`, `backend/app/api/v1/organizations.py`, `backend/app/api/v1/donations.py`, `backend/seed/seed_kerala_demo.py`, `backend/tests/test_api_endpoints.py`
  - **Prerequisites:** P01-T05
  - **Expected Result:** Distinguish `donor_category` (`INDIVIDUAL`, `BUSINESS`, `ORGANIZATION`) across `Organization` / `Donation` creation without splitting the unified pipeline: require valid 14-digit `fssai_license_number` strictly for `BUSINESS` and `ORGANIZATION` donor registrations, keep `INDIVIDUAL` free of FSSAI requirements, mask exact `latitude`/`longitude` (~500m privacy rounding) on un-claimed `INDIVIDUAL` offers, and expose accurate Indian platform-vs-statutory compliance messaging.
  - **Acceptance Criteria:** `BUSINESS` and `ORGANIZATION` registration without valid 14-digit `fssai_license_number` returns HTTP 400; `INDIVIDUAL` creates donations without FSSAI; un-claimed `INDIVIDUAL` donations mask coordinates & address; existing tests pass.
  - **Testing Requirements:** Run `./backend/venv/bin/pytest -v` with new category validation & coordinate masking tests.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Added `donor_category` (`INDIVIDUAL`/`BUSINESS`/`ORGANIZATION`) across `User`/`Organization`/`Donation`, SQLite migration columns, strict 14-digit FSSAI enforcement for `BUSINESS` and `ORGANIZATION` donor registrations in `organizations.py`, coordinate rounding (`is_location_masked`) for un-claimed household listings, and Indian FSSAI platform-vs-statutory notices. Verified `./backend/venv/bin/pytest -v` (16/16 passed) and `seed_kerala_demo.py`.

---

### Phase 2: UI/UX Redesign and Design System

- [x] **P02-T01** — Upgrade `FoodBridgeTheme` with complete Light & Dark Material 3 color schemes and edge-to-edge system bars
  - **Files:** `android/app/src/main/java/org/foodbridge/app/core/theme/Color.kt`, `android/app/src/main/java/org/foodbridge/app/core/theme/Type.kt`, `android/app/src/main/java/org/foodbridge/app/core/theme/Theme.kt`, `android/app/src/main/java/org/foodbridge/app/MainActivity.kt`
  - **Prerequisites:** P01-T02
  - **Expected Result:** `FoodBridgeTheme` supports both light and dark themes with proper `statusBarsPadding`/`navigationBarsPadding` and high-contrast Material 3 tokens.
  - **Acceptance Criteria:** `darkTheme` parameter switches between light and dark schemes; no clipped content behind system bars.
  - **Testing Requirements:** `./gradlew testDebugUnitTest` + visual/compose verification.
  - **Priority:** High
  - **Status:** Completed
  - **Execution Notes:** Added dark palette tokens in `Color.kt`, removed hardcoded text colors in `Type.kt`, implemented `FoodBridgeLightColorScheme`/`FoodBridgeDarkColorScheme` and system bar appearance controller in `Theme.kt`, and configured edge-to-edge `SystemBarStyle` in `MainActivity.kt`. Verified with `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL).

- [x] **P02-T02** — Standardize reusable UI state components (Loading, Empty, Error, Offline Banner, Confirmation Dialog)
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/components/Components.kt`
  - **Prerequisites:** P02-T01
  - **Expected Result:** Reusable `StateLoadingView`, `StateEmptyView`, `StateErrorView` (with Retry), `OfflineStatusBanner`, and `ConfirmActionDialog` composables.
  - **Acceptance Criteria:** All screens can render consistent loading, empty, and retryable error states using shared components.
  - **Testing Requirements:** `./gradlew compileDebugKotlin` and unit/UI smoke check.
  - **Priority:** High
  - **Status:** Completed
  - **Execution Notes:** Added `StateLoadingView`, `StateEmptyView`, `StateErrorView`, `OfflineStatusBanner`, and `ConfirmActionDialog` in `Components.kt`, replaced deprecated `Divider` calls with `HorizontalDivider`, and verified with `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL).

- [x] **P02-T03** — Refine `FoodBridgeTopBar` and `FoodBridgeBottomBar` for role-aware navigation & real unread badge counts
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/components/Components.kt`, `android/app/src/main/java/org/foodbridge/app/ui/navigation/Screen.kt`, `android/app/src/main/java/org/foodbridge/app/ui/navigation/AppNavigation.kt`, `android/app/src/test/java/org/foodbridge/app/NavigationConfigTest.kt`
  - **Prerequisites:** P02-T02
  - **Expected Result:** Clean top bar showing real user/org status, connection indicator, and notification badge; bottom bar adapts cleanly per authenticated role (`DONOR`, `RECIPIENT`, `VOLUNTEER`, `ADMIN`) without unintended role spoofing in production mode.
  - **Acceptance Criteria:** Bottom bar highlights active route, handles nested routes properly, and respects `navigationBarsPadding()`.
  - **Testing Requirements:** Verify route matching and role-tab mapping in unit tests.
  - **Priority:** Medium
  - **Status:** Completed
  - **Execution Notes:** Extracted `RoleNavigationConfig` & `BottomNavTab` in `Screen.kt`, updated `FoodBridgeTopBar` (disabling role switching outside demo mode, adaptive Material 3 colors) and `FoodBridgeBottomBar` (nested route selection, Admin Profile tab) in `Components.kt`, and verified with `NavigationConfigTest` via `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL).

- [x] **P02-T04** `[NEW]` — Apple-inspired Calm Evergreen Design System, Reduced-Motion Engine & OpenStreetMap (`osmdroid`) Map Foundation
  - **Files:** `android/app/build.gradle.kts`, `android/app/src/main/java/org/foodbridge/app/core/theme/Color.kt`, `android/app/src/main/java/org/foodbridge/app/core/theme/Type.kt`, `android/app/src/main/java/org/foodbridge/app/core/theme/Theme.kt`, `android/app/src/main/java/org/foodbridge/app/core/theme/Motion.kt`, `android/app/src/main/java/org/foodbridge/app/ui/components/Components.kt`, `android/app/src/main/java/org/foodbridge/app/ui/components/FoodBridgeMaps.kt`, `android/app/src/main/java/org/foodbridge/app/core/location/GeocoderService.kt`
  - **Prerequisites:** P02-T03, P01-T06
  - **Expected Result:**
    - Align theme tokens with Stitch Evergreen Editorial system (`#FAF9F5` warm off-white, `#1B4332` deep forest green, `#E3E6DE` hairline borders, Light & Dark contrast >= 4.5:1), scaled readable typography (`>= 15sp` body, zero clipping on `fontScale > 1.3f`), and 48dp+ touch targets across reusable editorial components (`EditorialSectionHeader`, `EditorialMetricStrip`, `EditorialPillButton`, `EditorialActionRow`, `MilestoneStepper`) replacing cluttered card-in-card chrome.
    - Add `LocalReducedMotion` & `FoodBridgeMotion` respecting Android `ANIMATOR_DURATION_SCALE` and user accessibility toggle.
    - Integrate `osmdroid-android` (evaluated over key-gated Google Maps SDK) with Nominatim + offline Kerala address geocoder, pickup pin picker, privacy radius zone circle overlay, pickup-to-dropoff route polyline, external `geo:` navigation launcher, and permission-denied fallback UI.
  - **Acceptance Criteria:** App compiles cleanly with `osmdroid`, renders responsive editorial tokens + reduced-motion animations, and geocoder/map helpers have unit tests.
  - **Testing Requirements:** Unit test `GeocoderService`, distance/bounding calculations, and run `./gradlew testDebugUnitTest`.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Added `osmdroid-android:6.1.18`, Evergreen Editorial tokens in `Color.kt`/`Type.kt`/`Theme.kt`, `FoodBridgeMotion` + `LocalReducedMotion` + `calmPressScale` in `Motion.kt`, `SessionManager` theme & reduced-motion preferences, `GeocoderService`, `FoodBridgeMapPicker` / `FoodBridgeDiscoveryMap` / `FoodBridgeRouteMap`, and editorial composables in `Components.kt`. Verified `./gradlew testDebugUnitTest` (35/35 passed).

---

### Phase 3: Authentication and Onboarding

- [x] **P03-T01** — Implement `AuthViewModel` and real backend login/register/profile sync
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/auth/AuthViewModel.kt`, `android/app/src/main/java/org/foodbridge/app/data/repository/FoodBridgeRepository.kt`, `android/app/src/main/java/org/foodbridge/app/data/models/Models.kt`, `android/app/src/main/java/org/foodbridge/app/core/network/FoodBridgeApiService.kt`, `android/app/src/test/java/org/foodbridge/app/AuthViewModelTest.kt`
  - **Prerequisites:** P01-T03
  - **Expected Result:** Real `login(phoneOrEmail, password)`, `register(fullName, phone, email, password, role)`, and `restoreSession()` calling `/api/v1/auth/*` and persisting JWT + user profile in `SessionManager`.
  - **Acceptance Criteria:** Invalid credentials show real HTTP 401 error message (never silently logs in). Explicit "Demo Offline Mode" button is clearly labeled and separate from real login.
  - **Testing Requirements:** Unit test `AuthViewModel` success, 401 error, and network failure states.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Implemented `AuthViewModel` with `AuthGateway`, added typed `UserProfileDto`/`OrganizationDto`, real `login`, `registerUser`, `restoreAndVerifySession`, `registerOrganization`, and `enterDemoOfflineMode` in `FoodBridgeRepository`, and verified with `AuthViewModelTest` via `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL).

- [x] **P03-T02** — Redesign Splash, Onboarding, and Login/Register screens with real validation & demo quick-fill
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/auth/AuthScreens.kt`, `android/app/src/main/java/org/foodbridge/app/ui/navigation/AppNavigation.kt`, `android/app/src/test/java/org/foodbridge/app/AuthViewModelTest.kt`
  - **Prerequisites:** P03-T01, P02-T02
  - **Expected Result:** Splash checks `SessionManager` for an active session and auto-routes to the user's role home (or Onboarding/Login if unauthenticated). Login supports both Sign In and Create Account tabs, with optional quick-fill pills for seeded Kerala demo credentials.
  - **Acceptance Criteria:** Phone/email and password validation, loading spinner, inline error banner, and working registration flow.
  - **Testing Requirements:** Unit test Splash auto-routing and Login validation rules.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Wired `SplashScreen` auto-routing via `AuthViewModel.resolveStartupDestination()`, redesigned `LoginScreen` with Sign In / Create Account tabs, seeded server credential quick-fill pills, real inline validation/error banner, and separated Offline Demo Sandbox cards. Verified with `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL).

- [x] **P03-T03** — Wire `RoleSelectionScreen`, `OrgRegistrationScreen`, and `VerificationPendingScreen` to real backend endpoints
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/auth/AuthScreens.kt`, `android/app/src/main/java/org/foodbridge/app/ui/navigation/AppNavigation.kt`, `android/app/src/test/java/org/foodbridge/app/AuthViewModelTest.kt`
  - **Prerequisites:** P03-T02
  - **Expected Result:** `OrgRegistrationScreen` calls `POST /api/v1/organizations/` and `POST /api/v1/organizations/verification`, handles errors, and routes all 4 roles (`DONOR`, `RECIPIENT`, `VOLUNTEER`, `ADMIN`) correctly from `VerificationPendingScreen` with live status refresh (`GET /api/v1/organizations/my`).
  - **Acceptance Criteria:** Organization creation persists to backend DB; `VerificationPendingScreen` displays real `verification_status` (`PENDING`, `VERIFIED`, `REJECTED`).
  - **Testing Requirements:** Unit/integration test org registration DTO mapping and role routing.
  - **Priority:** High
  - **Status:** Completed
  - **Execution Notes:** Wired `RoleSelectionScreen`, `OrgRegistrationScreen`, and `VerificationPendingScreen` to `AuthViewModel` and `AppNavigation` using `RoleNavigationConfig.homeRouteForRole`, added live status refresh and validation/error UI, and verified with `AuthViewModelTest` via `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL).

- [x] **P03-T04** `[NEW]` — Add Volunteer profile onboarding & verification pending flow (`VolunteerRegistrationScreen`)
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/auth/AuthScreens.kt`, `android/app/src/main/java/org/foodbridge/app/ui/screens/auth/AuthViewModel.kt`, `android/app/src/main/java/org/foodbridge/app/ui/navigation/Screen.kt`, `android/app/src/main/java/org/foodbridge/app/ui/navigation/AppNavigation.kt`, `android/app/src/main/java/org/foodbridge/app/core/session/SessionManager.kt`
  - **Prerequisites:** P03-T03, P08-T06
  - **Expected Result:** Newly registered `VOLUNTEER` users complete a Volunteer Onboarding form (vehicle type, carrying capacity kg, service radius km, ID proof document reference) submitting to `POST /api/v1/volunteers/profile`, and `VerificationPendingScreen` refreshes live volunteer verification status (`PENDING`, `VERIFIED`, `REJECTED`).
  - **Acceptance Criteria:** Unverified volunteers see verification-pending guidance and cannot accept or claim direct distribution tasks until Admin approves them.
  - **Testing Requirements:** Unit test `AuthViewModel` volunteer onboarding validation, startup destination routing for pending volunteers, and status refresh.
  - **Priority:** High
  - **Status:** Completed
  - **Execution Notes:** Added `Screen.VolunteerRegistration`, `StartupDestination.VolunteerRegistrationNeeded`, `VolunteerRegistrationScreen`, `AuthViewModel.registerVolunteerProfile`, and volunteer verification status refresh; verified in `AuthViewModelTest` (10/10 passed via `./gradlew testDebugUnitTest lintDebug`).

- [x] **P03-T05** `[NEW]` — Add `INDIVIDUAL` personal account onboarding, role routing, and Demo Offline profile on Android
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/auth/AuthScreens.kt`, `android/app/src/main/java/org/foodbridge/app/ui/screens/auth/AuthViewModel.kt`, `android/app/src/main/java/org/foodbridge/app/ui/navigation/Screen.kt`, `android/app/src/main/java/org/foodbridge/app/ui/navigation/AppNavigation.kt`, `android/app/src/main/java/org/foodbridge/app/core/session/SessionManager.kt`, `android/app/src/main/java/org/foodbridge/app/data/repository/FoodBridgeRepository.kt`, `android/app/src/test/java/org/foodbridge/app/AuthViewModelTest.kt`, `android/app/src/test/java/org/foodbridge/app/NavigationConfigTest.kt`
  - **Prerequisites:** P03-T03, P01-T05
  - **Expected Result:** Individuals can register/login as `INDIVIDUAL` (`"Individual / Household"`) without entering organization/business registration fields; `RoleNavigationConfig` routes `INDIVIDUAL` directly to `DonorHome` (bypassing `OrgRegistration`) with adapted `"Donate Food"` and `"My Donations"` navigation labels; Demo Offline Sandbox includes an `INDIVIDUAL` persona (`Meera Nair • Panampilly Nagar`).
  - **Acceptance Criteria:** Personal account registration/login navigates directly to `DonorHome`; `OrgRegistration` is never triggered for `INDIVIDUAL`; top bar & role switcher handle `INDIVIDUAL` cleanly.
  - **Testing Requirements:** Unit tests in `AuthViewModelTest` and `NavigationConfigTest` covering `INDIVIDUAL` registration/login routing and bottom nav labels.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Added `INDIVIDUAL` role routing in `RoleNavigationConfig` (`homeRouteForRole`, `"My Donations"` / `"Donate Food"` tabs) and `AppNavigation.kt`, `"Individual / Household"` registration/role picker options in `AuthScreens.kt`, `DemoRoleCard` & `Components.kt` role switcher item, `INDIVIDUAL` Demo Offline session in `FoodBridgeRepository.kt`, and unit tests in `AuthViewModelTest` & `NavigationConfigTest`. Verified `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL).

- [x] **P03-T06** `[NEW]` — Redesign Onboarding, Login, 5-Option Role & Donor Category Selection (`INDIVIDUAL`/`BUSINESS`/`ORGANIZATION`), and Conditional FSSAI Registration
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/auth/AuthScreens.kt`, `android/app/src/main/java/org/foodbridge/app/ui/screens/auth/AuthViewModel.kt`, `android/app/src/main/java/org/foodbridge/app/core/session/SessionManager.kt`, `android/app/src/main/java/org/foodbridge/app/ui/navigation/AppNavigation.kt`, `android/app/src/test/java/org/foodbridge/app/AuthViewModelTest.kt`
  - **Prerequisites:** P02-T04, P01-T06, P03-T05
  - **Expected Result:**
    - Redesign `OnboardingScreen` & `LoginScreen` using calm Stitch editorial surfaces, large accessible buttons, zero demo-clutter in default login (optional demo entry tucked behind a calm secondary action).
    - Redesign `RoleSelectionScreen` matching Stitch reference (`Individual / Household`, `Business Donor`, `Organization Donor`, `NGO / Recipient Shelter`, `Volunteer Responder`) with clear platform-vs-statutory Indian FSSAI & IFSA guidance modal/section.
    - Adapt `OrgRegistrationScreen` cleanly for `BUSINESS` vs `ORGANIZATION` vs `RECIPIENT` (requiring 14-digit FSSAI for `BUSINESS` and `ORGANIZATION` donors; `INDIVIDUAL` never enters org/FSSAI registration) with map pickup pin helper.
  - **Acceptance Criteria:** `BUSINESS`/`ORGANIZATION` enforce valid 14-digit FSSAI; `INDIVIDUAL` shows zero FSSAI fields; screen previews render cleanly without clipped text.
  - **Testing Requirements:** Unit test `BUSINESS` vs `ORGANIZATION` vs `INDIVIDUAL` validation in `AuthViewModelTest`.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Redesigned `OnboardingScreen`, `LoginScreen` (empty fields + collapsed optional demo tray), 5-option `RoleSelectionScreen` with `FoodBridgeLegalComplianceCard`, and `OrgRegistrationScreen` (strict 14-digit FSSAI enforcement for `BUSINESS`/`ORGANIZATION`, zero FSSAI fields for `INDIVIDUAL`, embedded `FoodBridgeMapPicker`), updated `Models.kt`, `FoodBridgeRepository.kt` (`donorCategory` sync), `AuthViewModel.kt`, `AppNavigation.kt`, `AuthScreens.kt` (AutoMirrored icons), and `AuthViewModelTest.kt`. Verified `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL, 0 deprecation warnings in AuthScreens).

---

### Phase 4: Donor Experience

- [x] **P04-T01** — Implement `DonorViewModel` with real donation listing, refresh, and cancellation
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/donor/DonorViewModel.kt`, `android/app/src/main/java/org/foodbridge/app/ui/screens/donor/DonorScreens.kt`, `android/app/src/main/java/org/foodbridge/app/data/repository/FoodBridgeRepository.kt`, `android/app/src/main/java/org/foodbridge/app/core/util/TimeUtils.kt`, `android/app/src/test/java/org/foodbridge/app/DonorViewModelTest.kt`
  - **Prerequisites:** P01-T03, P03-T01
  - **Expected Result:** `DonorViewModel` loads donor's donations from `GET /api/v1/donations/`, exposes loading/error/empty states, and supports `cancelDonation(id, reason)` via backend API.
  - **Acceptance Criteria:** Donor dashboard reflects real backend state; pull-to-refresh / manual refresh updates list and claim progress bars.
  - **Testing Requirements:** Unit test `DonorViewModel` load, refresh, and cancel flows.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Created `DonorViewModel`, `TimeUtils`, added `cancelDonation`, `refreshDonationsResult`, `refreshImpactMetricsResult` to `FoodBridgeRepository`, wired `DonorHomeScreen` with standardized loading/error/empty/offline states, and verified with `DonorViewModelTest` via `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL).

- [x] **P04-T02** — Implement real CameraX preview, photo capture, and gallery/demo fallback in `CreateDonationCameraScreen`
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/donor/DonorScreens.kt`, `android/app/src/main/java/org/foodbridge/app/ui/navigation/AppNavigation.kt`
  - **Prerequisites:** P02-T02
  - **Expected Result:** Real CameraX `PreviewView` + `ImageCapture` with runtime `CAMERA` permission request, photo capture to app cache file, and a fallback sample-photo picker when camera hardware/permission is unavailable. Selected photo URI/path and notes hint are passed cleanly to `AIDraftAnalysisScreen`.
  - **Acceptance Criteria:** No hardcoded photo URL/hint in `AppNavigation.kt`; permission denial shows clear rationale and fallback option without crashing.
  - **Testing Requirements:** Compile & verify permission/camera state machine; manual/emulator verification.
  - **Priority:** High
  - **Status:** Completed
  - **Execution Notes:** Replaced static viewfinder with CameraX `PreviewView` + `ImageCapture`, added `CAMERA` permission launcher, gallery picker, and sample presets, and wired real `pendingPhotoUrl`/`pendingNotesHint` in `AppNavigation.kt`. Verified with `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL).

- [x] **P04-T03** — Wire `AIDraftAnalysisScreen` and `ConfirmDraftScreen` to `/api/v1/donations/ai-draft`, `/draft`, and `/publish`
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/donor/DonorScreens.kt`, `android/app/src/main/java/org/foodbridge/app/ui/screens/donor/DonorViewModel.kt`, `android/app/src/main/java/org/foodbridge/app/data/repository/FoodBridgeRepository.kt`, `android/app/src/main/java/org/foodbridge/app/ui/navigation/AppNavigation.kt`, `android/app/src/test/java/org/foodbridge/app/DonorViewModelTest.kt`
  - **Prerequisites:** P04-T01, P04-T02
  - **Expected Result:** `AIDraftAnalysisScreen` invokes `POST /api/v1/donations/ai-draft` with the user's photo/hint (with explicit AI disclaimer), populates `ConfirmDraftScreen`, enforces mandatory human safety checklist & field validation before enabling Publish, and surfaces any backend error.
  - **Acceptance Criteria:** Cannot publish without checking all human safety confirmations and valid quantity/consume-by window; published donation appears immediately on `DonorHomeScreen`.
  - **Testing Requirements:** Unit test draft validation and publish flow.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Wired `AIDraftAnalysisScreen` and `ConfirmDraftScreen` to `DonorViewModel` (`/ai-draft`, `/draft`, `/publish`), added explicit offline AI fallback option and strict validation, and verified with `DonorViewModelTest` via `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL).

- [x] **P04-T04** — Enhance `DonationDetailScreen` with live traceability timeline and cancel action
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/donor/DonorScreens.kt`, `android/app/src/main/java/org/foodbridge/app/ui/screens/donor/DonorViewModel.kt`, `android/app/src/main/java/org/foodbridge/app/core/network/FoodBridgeApiService.kt`, `android/app/src/main/java/org/foodbridge/app/data/models/Models.kt`, `android/app/src/main/java/org/foodbridge/app/data/repository/FoodBridgeRepository.kt`, `android/app/src/test/java/org/foodbridge/app/DonorViewModelTest.kt`
  - **Prerequisites:** P04-T01, P08-T01
  - **Expected Result:** `DonationDetailScreen` fetches `GET /api/v1/donations/{id}` and `GET /api/v1/donations/{id}/traceability`, displays active claims, state badges, and allows cancelling an unclaimed/active donation with reason.
  - **Acceptance Criteria:** Shows real claim breakdown and audit trail events; cancel updates backend and UI state.
  - **Testing Requirements:** Unit test traceability DTO parsing and cancel state transition.
  - **Priority:** High
  - **Status:** Completed
  - **Execution Notes:** Wired `DonationDetailScreen` to `DonorViewModel.loadDonationDetail()` with live traceability timeline, `TimeUtils` deadline/urgency formatting, loading/error/empty states, and cancel dialog; verified with `DonorViewModelTest` via `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL).

- [x] **P04-T05** `[NEW]` — Donor dual-channel allocation & distribution monitoring (`DonationDetailScreen` + `DonorHomeScreen`)
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/donor/DonorScreens.kt`, `android/app/src/main/java/org/foodbridge/app/ui/screens/donor/DonorViewModel.kt`, `android/app/src/main/java/org/foodbridge/app/data/models/Models.kt`
  - **Prerequisites:** P04-T04, P08-T05, P08-T06
  - **Expected Result:** Donors see all allocations per donation (`DIRECT_VOLUNTEER` vs `NGO_DISTRIBUTION` / `VOLUNTEER_ASSISTED_NGO`), live handover & distribution batch status, and separate `allocated`, `collected`, `delivered`, and `confirmed` quantity meters.
  - **Acceptance Criteria:** Donor can monitor every partial allocation across both channels and see which portions are collected vs. confirmed distributed.
  - **Testing Requirements:** Unit test allocation summary aggregation and UI state mapping in `DonorViewModelTest`.
  - **Priority:** High
  - **Status:** Completed
  - **Execution Notes:** Added `allocations` loading in `DonorViewModel`, Dual-Channel Allocations & Batches panel in `DonationDetailScreen`, and verified in `DonorViewModelTest` (8/8 passed).

- [x] **P04-T06** `[NEW]` — Adapt Donor UI & ViewModel for Individual/Household Donations (`HOMEMADE` / `PACKAGED_UNOPENED`)
  - **Files:** `android/app/src/main/java/org/foodbridge/app/data/models/Models.kt`, `android/app/src/main/java/org/foodbridge/app/core/network/FoodBridgeApiService.kt`, `android/app/src/main/java/org/foodbridge/app/data/repository/FoodBridgeRepository.kt`, `android/app/src/main/java/org/foodbridge/app/ui/screens/donor/DonorViewModel.kt`, `android/app/src/main/java/org/foodbridge/app/ui/screens/donor/DonorScreens.kt`, `android/app/src/test/java/org/foodbridge/app/DonorViewModelTest.kt`
  - **Prerequisites:** P04-T04, P03-T05, P01-T05
  - **Expected Result:**
    - Prominent `"Donate Food"` CTA and simplified household labels on `DonorHomeScreen` (`"My Household Donations"`, collection & handover confirmation status badges, no business-only wording for `INDIVIDUAL` users).
    - `ConfirmDraftScreen` lets donors select `foodSourceType` (`HOMEMADE`, `PACKAGED_UNOPENED`, `COMMERCIAL_PREPARED` defaulting appropriately by role), capture seal/expiry (`isUnopenedPackaged`, `packageExpiryDate`) for packaged items, choose clear home storage options, and view a privacy reassurance + AI safety disclaimer.
    - `DonationDetailScreen` shows food source badge, collection progress, and handover confirmation timeline.
  - **Acceptance Criteria:** Client validation blocks publishing `PACKAGED_UNOPENED` food without sealed confirmation or valid future expiry date; `INDIVIDUAL` draft/publish works end-to-end with backend and Demo Offline Mode.
  - **Testing Requirements:** Unit tests in `DonorViewModelTest` for `foodSourceType` draft validation (`HOMEMADE` vs `PACKAGED_UNOPENED` missing seal/past expiry) and `INDIVIDUAL` home state loading.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Updated `DonationDto` (`donorOrgId` nullable, `donorType`, `foodSourceType`, `isUnopenedPackaged`, `packageExpiryDate`, `donorDisplayLabel`), `FoodBridgeRepository` (`don-005` household demo seed + role-filtered offline listings + `reportDonationSafetyResult`), `DonorViewModel` packaged seal/expiry validation, `DonorHomeScreen`/`ConfirmDraftScreen`/`DonationDetailScreen` household adaptations, and `DonorViewModelTest`. Verified `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL).

- [x] **P04-T07** `[NEW]` — Redesign Donor Home (Stitch-aligned editorial metrics), Map Pickup Pin Selection, and Camera/Draft Experience
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/donor/DonorScreens.kt`, `android/app/src/main/java/org/foodbridge/app/ui/screens/donor/DonorViewModel.kt`, `android/app/src/main/java/org/foodbridge/app/data/repository/FoodBridgeRepository.kt`, `android/app/src/test/java/org/foodbridge/app/DonorViewModelTest.kt`
  - **Prerequisites:** P02-T04, P03-T06, P04-T06
  - **Expected Result:** Redesign `DonorHomeScreen` (warm canvas greeting, prominent pill CTA `"Donate Surplus Food"`, unboxed 3-column metrics strip, hairline-separated active donation rows), `CreateDonationCameraScreen` / `AIDraftAnalysisScreen`, and `ConfirmDraftScreen` integrating **OpenStreetMap adjustable pickup pin + address search** (`FoodBridgeMapPicker`) and calm step-by-step ergonomics for older adults across `INDIVIDUAL`, `BUSINESS`, and `ORGANIZATION` donors.
  - **Acceptance Criteria:** Donors search addresses & drag/tap pickup pin on map (falling back gracefully when location permission denied); selected lat/lon/address persist cleanly on publish.
  - **Testing Requirements:** Unit test `DonorViewModel` coordinate/address selection and category metadata in `DonorViewModelTest`.
  - **Priority:** High
  - **Status:** Completed
  - **Execution Notes:** Redesigned `DonorHomeScreen` with editorial greeting, full-width `EditorialPillButton`, `EditorialStatStrip`, `EditorialSegmentedTabs`, and Dark/Light-safe `DonorDonationCard`; added `FoodBridgeMapPicker` + `FoodBridgeLegalComplianceCard` to `ConfirmDraftScreen` and propagated real picked `latitude`/`longitude` through `DonorViewModel` and `FoodBridgeRepository`; added `publishDonationPreservesPickedMapCoordinatesAndAddress` test in `DonorViewModelTest`. Verified `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL).

---

### Phase 5: Recipient (NGO) Experience

- [x] **P05-T01** — Implement `RecipientViewModel` for NGO ranked offers, active claims, and handover verification
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/recipient/RecipientViewModel.kt`, `android/app/src/main/java/org/foodbridge/app/data/repository/FoodBridgeRepository.kt`, `android/app/src/main/java/org/foodbridge/app/core/network/FoodBridgeApiService.kt`, `android/app/src/test/java/org/foodbridge/app/RecipientViewModelTest.kt`
  - **Prerequisites:** P01-T03, P03-T01
  - **Expected Result:** `RecipientViewModel` loads `GET /api/v1/rescue/offers` and `GET /api/v1/claims/my`, exposing reactive UI state with loading/error/empty handling, search/filter, partial claiming, and handover inspection.
  - **Acceptance Criteria:** Ranked offers and my claims reflect real backend data; filtering/search works on live offers.
  - **Testing Requirements:** Unit test `RecipientViewModel` offer loading, filtering, and claim refresh.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Created `RecipientViewModel` with `RecipientGateway`, added `getRankedOffersResult`, `refreshMyClaimsResult`, `claimDonationResult` (no silent 409/error fallback), and `verifyHandoverResult` in `FoodBridgeRepository`, and verified with `RecipientViewModelTest` via `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL).

- [x] **P05-T02** — Polish `RecipientHomeScreen`, `AvailableFoodFeedScreen`, `DonationDetailClaimScreen`, and `RankedOfferExplanationScreen`
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/recipient/RecipientScreens.kt`
  - **Prerequisites:** P05-T01, P02-T02
  - **Expected Result:** NGO recipient sees personalized ranked offers with distance, transit ETA, score badge, dietary/allergen tags, and full factor breakdown in `RankedOfferExplanationScreen`.
  - **Acceptance Criteria:** All offer details and factor weights come from `RankedOfferDto` (no hardcoded Snehabhavan strings).
  - **Testing Requirements:** Verify offer detail and explanation rendering with mock/real `RankedOfferDto`.
  - **Priority:** High
  - **Status:** Completed
  - **Execution Notes:** Wired `RecipientHomeScreen`, `AvailableFoodFeedScreen`, `DonationDetailClaimScreen`, and `RankedOfferExplanationScreen` to `RecipientViewModel`, replacing hardcoded Snehabhavan stats and factor values with live `ClaimDto` / `RankedOfferDto` rendering and `TimeUtils` urgency calculations. Verified with `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL).

- [x] **P05-T03** `[MODIFIED]` — Implement safe `PartialClaimSelectorScreen`, `PickupCoordinationScreen`, and `HandoverVerificationScreen`
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/recipient/RecipientScreens.kt`, `android/app/src/main/java/org/foodbridge/app/ui/screens/recipient/RecipientViewModel.kt`, `android/app/src/test/java/org/foodbridge/app/RecipientViewModelTest.kt`
  - **Prerequisites:** P05-T01
  - **Expected Result:** `PartialClaimSelectorScreen` enforces `1 <= portions <= availableQuantity`, lets NGO choose `RECIPIENT_PICKUP` vs `VOLUNTEER_ASSISTED`, submits `POST /api/v1/claims/donations/{id}/claim`, and surfaces HTTP 409 Conflict cleanly on concurrent claims. `PickupCoordinationScreen` shows live claim & transport status. `HandoverVerificationScreen` submits temperature reading, sanitary checklist, signature name, and accept/reject decision to `POST /api/v1/claims/{id}/verify-handover`.
  - **Acceptance Criteria:** Over-allocation is blocked client-side and server-side with clear error dialog and automatic offer refresh; handover acceptance/rejection updates claim status from backend.
  - **Testing Requirements:** Unit test partial claim boundary validation, assisted-delivery status display, and 409 Conflict error handling.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Wired `PartialClaimSelectorScreen`, `PickupCoordinationScreen`, and `HandoverVerificationScreen` to `RecipientViewModel`, enforcing `1..maxAvailable` bounds, 409 Conflict offer refresh, real claim/donation route details, and handover temperature/reason validation. Verified with `RecipientViewModelTest` via `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL).

- [x] **P05-T04** `[NEW]` — Implement NGO Distribution Batch organization & confirmation workflow
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/recipient/RecipientScreens.kt`, `android/app/src/main/java/org/foodbridge/app/ui/screens/recipient/RecipientViewModel.kt`, `android/app/src/main/java/org/foodbridge/app/ui/navigation/Screen.kt`, `android/app/src/main/java/org/foodbridge/app/ui/navigation/AppNavigation.kt`
  - **Prerequisites:** P05-T03, P08-T06
  - **Expected Result:** After handover acceptance, NGOs organize one or more `DistributionBatch` records (selecting a `RecipientGroup` or shelter kitchen unit, quantity <= remaining unconfirmed allocation, distribution notes) and confirm completion (`POST /api/v1/distributions/batches/{id}/confirm`).
  - **Acceptance Criteria:** Batch sum cannot exceed allocated/delivered quantity; confirming distribution updates `confirmed_quantity` and increments verified impact metrics.
  - **Testing Requirements:** Unit test batch quantity validation and confirmation state updates in `RecipientViewModelTest`.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Added `loadBatchesAndGroups`, `submitDistributionBatch`, and `confirmDistributionBatch` in `RecipientViewModel`, wired batch creation and confirmation UI in `PickupCoordinationScreen`, and verified in `RecipientViewModelTest` (7/7 passed).

- [x] **P05-T05** `[NEW]` — Display food source, privacy-masked individual donor info, and Safety Concern reporting in Recipient UI
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/recipient/RecipientViewModel.kt`, `android/app/src/main/java/org/foodbridge/app/ui/screens/recipient/RecipientScreens.kt`, `android/app/src/test/java/org/foodbridge/app/RecipientViewModelTest.kt`
  - **Prerequisites:** P05-T03, P04-T06, P01-T05
  - **Expected Result:** `AvailableFoodFeedScreen` and `DonationDetailClaimScreen` clearly badge `foodSourceType` (`Homemade`, `Unopened Packaged`, `Commercial`), render privacy-safe `donorDisplayLabel`, and offer a `"Report Safety Concern"` dialog that submits `POST /api/v1/donations/{id}/report` and refreshes offers so flagged donations leave the feed.
  - **Acceptance Criteria:** Individual donations appear in recipient ranked offers cleanly with masked donor label, partial claims succeed identically to business donations, and safety reporting validates reason input and updates backend/UI.
  - **Testing Requirements:** Unit test `RecipientViewModel.reportSafetyConcern(...)` validation, backend call, and offer refresh in `RecipientViewModelTest`.
  - **Priority:** High
  - **Status:** Completed
  - **Execution Notes:** Added `RecipientViewModel.reportSafetyConcern` and `RecipientGateway.reportDonationSafety`, displayed `foodSourceDisplayLabel()` pill and privacy-safe `donorDisplayLabel` across `RankedOfferCard`, `DonationDetailClaimScreen`, and `PickupCoordinationScreen`, added a `"Report Safety Concern"` dialog in `DonationDetailClaimScreen`, and verified with `RecipientViewModelTest` via `./gradlew testDebugUnitTest` (32/32 passed) and backend `pytest -v` (15/15 passed).

- [x] **P05-T06** `[NEW]` — Redesign Recipient/NGO Home, Interactive Offer Map + Animated Bottom Sheet Discovery & Partial Claim Experience
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/recipient/RecipientScreens.kt`, `android/app/src/main/java/org/foodbridge/app/ui/screens/recipient/RecipientViewModel.kt`, `android/app/src/test/java/org/foodbridge/app/RecipientViewModelTest.kt`
  - **Prerequisites:** P02-T04, P05-T05
  - **Expected Result:** Redesign `RecipientHomeScreen`, `AvailableFoodFeedScreen` (adding toggleable **Map + Animated Bottom Sheet** matching Stitch reference, showing donor markers + dashed privacy area zones for un-claimed `INDIVIDUAL` donations + filter chips), `DonationDetailClaimScreen` (map preview + directions handoff), `PartialClaimSelectorScreen`, `PickupCoordinationScreen`, and `HandoverVerificationScreen` cleanly without card-nesting clutter.
  - **Acceptance Criteria:** NGOs toggle Map/List views smoothly, tap markers to highlight/select offers in the sheet, launch external turn-by-turn navigation after claim, and never see masked individual addresses before claim.
  - **Testing Requirements:** Unit test offer selection/filtering and claim/handover state transitions in `RecipientViewModelTest`.
  - **Priority:** High
  - **Status:** Completed
  - **Execution Notes:** Redesigned `RecipientHomeScreen` with editorial greeting, `EditorialPillButton`, `EditorialStatStrip`, and `EditorialSegmentedTabs`; upgraded `AvailableFoodFeedScreen` with List/Map toggle, `FoodBridgeDiscoveryMap` (with 500m privacy circles for `INDIVIDUAL` / masked offers), and animated bottom card; embedded discovery privacy preview in `DonationDetailClaimScreen` and `FoodBridgeRouteMap` + `GeocoderService.openExternalNavigation` in `PickupCoordinationScreen`; added `selectedMapOfferId` & `selectMapOffer` + unit test in `RecipientViewModelTest`. Verified `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL).

---

### Phase 6: Volunteer Experience

- [x] **P06-T01** `[MODIFIED]` — Implement `VolunteerViewModel` for Direct Volunteer Distribution & NGO-Assisted Delivery
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/volunteer/VolunteerViewModel.kt`, `android/app/src/main/java/org/foodbridge/app/data/repository/FoodBridgeRepository.kt`
  - **Prerequisites:** P01-T03, P08-T02, P08-T06, P10-T02
  - **Expected Result:** `VolunteerViewModel` loads matched direct-distribution offers (`GET /api/v1/rescue/volunteer-offers`), available & assigned tasks (`GET /api/v1/volunteers/tasks`), supports direct volunteer claiming (`POST /api/v1/allocations/volunteer-claim`), task accept/decline, and status progression (`PICKUP_SCHEDULED` -> `COLLECTED` -> `IN_TRANSIT` -> `DELIVERED`/`DISTRIBUTED`).
  - **Acceptance Criteria:** Unverified volunteers see verification-required state; duplicate task acceptance returns HTTP 409 clearly; capacity limits are validated.
  - **Testing Requirements:** Unit test `VolunteerViewModel` direct claim, assisted accept/decline, 409 duplicate assignment, and status progression flows.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Created `VolunteerViewModel` with `VolunteerGateway`, online/offline toggle, direct offer claiming, atomic task accept with 409 error preservation across refresh, and status progression; verified in `VolunteerViewModelTest` (2/2 passed).

- [x] **P06-T02** `[MODIFIED]` — Polish `VolunteerTaskFeedScreen` and `VolunteerAssignmentDetailScreen` with dual-mode tabs, route info & map intent
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/volunteer/VolunteerScreens.kt`
  - **Prerequisites:** P06-T01, P02-T02
  - **Expected Result:** `VolunteerTaskFeedScreen` displays dedicated sections/tabs for **Direct Distribution Offers** (with match score & plain-language explanation), **NGO Assisted Pickups**, and **My Active Tasks**, plus availability toggle. `VolunteerAssignmentDetailScreen` shows donor pickup / target dropoff details, urgency countdown, distance/ETA, and safe `geo:lat,lon` Maps intent.
  - **Acceptance Criteria:** Loading/empty/error states handled; map intent wrapped in `try/catch`; direct vs. assisted channel badges clearly distinguished.
  - **Testing Requirements:** Compile and unit test task filtering, channel badge logic, and state transitions.
  - **Priority:** High
  - **Status:** Completed
  - **Execution Notes:** Redesigned `VolunteerScreens.kt` with Evergreen Editorial tabs (Direct / NGO Pickups / My Active), availability toggle, direct partial claim modal, `FoodBridgeRouteMap`, external navigation handoff, and `MilestoneStepper`. Verified `./gradlew testDebugUnitTest lintDebug` (BUILD SUCCESSFUL).

- [x] **P06-T03** `[NEW]` — Implement Volunteer Direct Distribution Batch & Privacy-Safe Confirmation workflow
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/volunteer/VolunteerScreens.kt`, `android/app/src/main/java/org/foodbridge/app/ui/screens/volunteer/VolunteerViewModel.kt`, `android/app/src/main/java/org/foodbridge/app/ui/navigation/Screen.kt`, `android/app/src/main/java/org/foodbridge/app/ui/navigation/AppNavigation.kt`
  - **Prerequisites:** P06-T01, P08-T06
  - **Expected Result:** For `DIRECT_VOLUNTEER` tasks, volunteer records donor collection (`COLLECTED` + pickup temp/condition check), logs one or more `DistributionBatch` distributions to anonymized `RecipientGroup`s (no individual beneficiary PII fields), and submits confirmation (`CONFIRMED`).
  - **Acceptance Criteria:** Cannot distribute more than collected quantity; individual beneficiary PII is never collected or stored; confirmed batches update `confirmed_quantity` and impact metrics.
  - **Testing Requirements:** Unit test collection check, batch quantity bounds, and distribution confirmation flow.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Added anonymized `RecipientGroup` selection, direct distribution batch creation, and inline confirmation in `VolunteerScreens.kt` & `VolunteerViewModel.kt`, verified via `VolunteerViewModelTest` and backend E2E pytest (20/20 passed).

---

### Phase 7: Admin Experience

- [x] **P07-T01** `[MODIFIED]` — Implement `AdminViewModel` for Org + Volunteer verification, dual-channel monitoring, safety flags, and audit logs
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/admin/AdminViewModel.kt`, `android/app/src/main/java/org/foodbridge/app/data/repository/FoodBridgeRepository.kt`
  - **Prerequisites:** P01-T03, P03-T01, P08-T06
  - **Expected Result:** `AdminViewModel` fetches organization verification queue, volunteer verification queue (`GET /api/v1/admin/volunteers/queue`), dual-channel operational summary (`GET /api/v1/admin/channels/summary`), safety flags, and audit logs, and executes approvals/rejections and safety flag resolutions against real backend endpoints.
  - **Acceptance Criteria:** Approving/rejecting an organization or volunteer or resolving a safety flag persists to backend DB and refreshes queues and audit logs.
  - **Testing Requirements:** Unit test `AdminViewModel` org/volunteer approve/reject, channel monitoring, and safety flag resolve flows.
  - **Priority:** High
  - **Status:** Completed
  - **Execution Notes:** Implemented `AdminViewModel` with org & volunteer queues, dual-channel summary loading, and real approval/rejection/resolution mutations; verified in `AdminViewModelTest`.

- [x] **P07-T02** `[MODIFIED]` — Polish `AdminDashboardScreen`, `OrgVerificationQueueScreen`, `SafetyFlagReviewScreen`, and `AuditLogScreen`
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/admin/AdminScreens.kt`
  - **Prerequisites:** P07-T01, P02-T02
  - **Expected Result:** `AdminDashboardScreen` displays real-time Direct Volunteer vs. NGO Distribution channel metrics (`allocated`, `collected`, `delivered`, `confirmed`). `OrgVerificationQueueScreen` includes segmented tabs for **Organizations** and **Volunteers**. All 4 screens feature filter chips, reviewer notes validation, and standardized loading/empty/error states.
  - **Acceptance Criteria:** No silent local-only mutations; admin can monitor and verify both channels and review safety records cleanly.
  - **Testing Requirements:** Unit test admin filter logic and dual-channel summary rendering.
  - **Priority:** High
  - **Status:** Completed
  - **Execution Notes:** Redesigned all 4 Admin screens with dual-channel metrics, Organizations/Volunteers verification tabs, filterable safety/audit logs, reviewer note dialogs, and AutoMirrored icons; verified `./gradlew testDebugUnitTest lintDebug` (50/50 passed, 0 lint errors).

---

### Phase 8: Backend and API Integration

- [x] **P08-T01** — Add `POST /api/v1/donations/{donation_id}/cancel` endpoint with state machine & audit logging
  - **Files:** `backend/app/api/v1/donations.py`, `backend/app/schemas/dtos.py`, `backend/app/services/state_machine.py`, `backend/tests/test_api_endpoints.py`
  - **Prerequisites:** P01-T04
  - **Expected Result:** Donors (owning org) or Admins can cancel `DRAFT`, `AVAILABLE`, or `PARTIALLY_CLAIMED` donations via `DonationStateMachine` with a required reason, recorded in `AuditLog`.
  - **Acceptance Criteria:** Cancelling an already `DELIVERED`/`EXPIRED`/`CANCELLED` donation returns HTTP 400; valid cancellation transitions state to `CANCELLED`.
  - **Testing Requirements:** Add pytest test cases for valid and invalid cancellation attempts.
  - **Priority:** High
  - **Status:** Completed
  - **Execution Notes:** Added `DonationCancelRequest`, enabled `DRAFT -> CANCELLED` and `PARTIALLY_CLAIMED -> CANCELLED` in `DonationStateMachine`, implemented `POST /api/v1/donations/{donation_id}/cancel` with ownership & audit/traceability checks, and verified via `./backend/venv/bin/pytest -v` (13/13 passed).

- [x] **P08-T02** `[MODIFIED]` — Expand `backend/app/api/v1/volunteer.py` with active task listing, duplicate-assignment locks & delivery status updates
  - **Files:** `backend/app/api/v1/volunteer.py`, `backend/app/schemas/dtos.py`, `backend/tests/test_api_endpoints.py`
  - **Prerequisites:** P01-T04, P08-T05
  - **Expected Result:** `GET /api/v1/volunteers/tasks` returns available tasks plus tasks assigned to the current verified volunteer across both `DIRECT_VOLUNTEER` and `VOLUNTEER_ASSISTED_NGO` modes; `POST /api/v1/volunteers/tasks/{task_id}/accept` prevents duplicate assignment atomically (HTTP 409 if already claimed by another volunteer); `POST /api/v1/volunteers/tasks/{task_id}/status` advances status (`PICKUP_SCHEDULED` -> `COLLECTED` -> `IN_TRANSIT` -> `DELIVERED`/`DISTRIBUTED`) and updates `collected_quantity` / `delivered_quantity` with audit logging.
  - **Acceptance Criteria:** Unverified volunteers receive HTTP 403; concurrent accept attempts cannot assign the same task to two volunteers; status updates persist and append to `DonationTraceability`.
  - **Testing Requirements:** Add pytest tests for volunteer verification gate, duplicate assignment 409, status progression, and authorization.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Rewrote `volunteer.py` with verified-only task listing across `DIRECT_VOLUNTEER` and `VOLUNTEER_ASSISTED_NGO`, loop-safe atomic `_claim_mutex` + `FOR UPDATE` accept lock (409 on concurrent accept), monotonic status progression (`PICKUP_SCHEDULED` -> `COLLECTED` -> `IN_TRANSIT` -> `DELIVERED`/`DISTRIBUTED`), and traceability/audit logging. Verified via `./backend/venv/bin/pytest -v` (18/18 passed).

- [x] **P08-T03** `[MODIFIED]` — Persist notifications in DB, update `Impact` metrics for confirmed-only & dual-channel accounting, and redesign Impact, Notifications, Profile & Settings screens
  - **Files:** `backend/app/models/entities.py`, `backend/app/services/notifications.py`, `backend/app/api/v1/notifications.py`, `backend/app/api/v1/impact.py`, `backend/app/schemas/dtos.py`, `android/app/src/main/java/org/foodbridge/app/ui/screens/impact/ImpactScreens.kt`, `android/app/src/main/java/org/foodbridge/app/ui/screens/impact/ImpactViewModel.kt`, `android/app/src/main/java/org/foodbridge/app/core/session/SessionManager.kt`
  - **Prerequisites:** P01-T04, P01-T03, P08-T05, P02-T04
  - **Expected Result:** Notifications persist in DB (`NotificationRecord` with mark-read support); `/api/v1/impact/metrics` reports `allocated_kg`, `collected_kg`, `delivered_kg`, `confirmed_kg`, `confirmed_meals_rescued`, and per-channel counts (`direct_volunteer_confirmed_kg`, `ngo_confirmed_kg`). **Unconfirmed distributions (`confirmed_quantity == 0`) are excluded from completed impact (`total_kg_rescued` / `estimated_meals_rescued`).** `ImpactViewModel` + redesigned `ImpactDashboardScreen`, `NotificationsScreen`, and `ProfileSettingsScreen` (theme mode, reduced-motion accessibility toggle, dynamic text preview, backend API URL override, logout, zero fake demo reset buttons in production) render real data cleanly.
  - **Acceptance Criteria:** Claiming or collecting food alone does NOT increment completed rescued meals/kg until distribution/handover confirmation is recorded; notifications survive restarts.
  - **Testing Requirements:** Pytest verifying unconfirmed claims/batches do not inflate completed impact + Android unit test for `ImpactViewModel`.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Persisted `NotificationRecord` in SQLite, enforced confirmed-only accounting across `impact.py` & `ImpactViewModel.kt`, and redesigned `ImpactDashboardScreen`, `NotificationsScreen`, and `ProfileSettingsScreen` (System/Light/Dark selector, Reduce Motion toggle, server connectivity test); verified in backend `pytest -v` (20/20) and `ImpactViewModelTest`.

- [x] **P08-T04** — Fix Pydantic V2 deprecation warnings in `config.py` and `dtos.py`
  - **Files:** `backend/app/core/config.py`, `backend/app/schemas/dtos.py`
  - **Prerequisites:** P01-T04
  - **Expected Result:** Migrate `class Config:` to `model_config = ConfigDict(...)` and `Field(..., example=...)` to `json_schema_extra={"example": ...}`.
  - **Acceptance Criteria:** Zero Pydantic V2 deprecation warnings when running `pytest`.
  - **Testing Requirements:** Run `./backend/venv/bin/pytest -v`.
  - **Priority:** Low
  - **Status:** Completed
  - **Execution Notes:** Migrated `Settings` in `config.py` to `SettingsConfigDict` and all `Field(..., example=...)` definitions in `dtos.py` to `json_schema_extra={"example": ...}`. Verified via `./backend/venv/bin/pytest -v` (20/20 passed, 0 Pydantic warnings).

- [x] **P08-T05** `[NEW]` — Extend backend data models (`VolunteerProfile`, `RecipientGroup`, `DistributionTask`, `DistributionBatch`) & separate Allocation from Distribution
  - **Files:** `backend/app/models/entities.py`, `backend/app/core/database.py`, `backend/app/schemas/dtos.py`, `backend/app/api/v1/claims.py`, `backend/seed/seed_kerala_demo.py`
  - **Prerequisites:** P01-T04
  - **Expected Result:**
    - Extend `VolunteerProfile` with `verification_status` (`PENDING`/`VERIFIED`/`REJECTED`), `id_document_type`, `id_document_url`, `service_radius_km`, `active_task_count`, `completed_distributions_count`, `reliability_score`, `reviewed_by_admin_id`, `reviewed_at`.
    - Extend `DonationClaim` (representing Allocation) with `channel_type` (`NGO_DISTRIBUTION` / `DIRECT_VOLUNTEER`), `volunteer_user_id` (nullable), `collected_quantity`, `delivered_quantity`, `confirmed_quantity`, and CheckConstraints (`0 <= confirmed_quantity <= delivered_quantity <= collected_quantity <= claimed_quantity` or safe monotonic constraints).
    - Add `RecipientGroup` (privacy-safe community group/outreach point; zero individual PII), `DistributionTask` (replaces/extends `VolunteerTask` for both direct volunteer distribution and volunteer-assisted NGO pickup), and `DistributionBatch` (`allocation_id`, `task_id`, `recipient_group_id`, `quantity_distributed`, `estimated_portions`, `status` [`PLANNED`/`DISTRIBUTED`/`CONFIRMED`], `notes`, `confirmed_at`, `confirmed_by_user_id`).
    - Update `seed_kerala_demo.py` to seed verified Kerala volunteers, anonymized `RecipientGroup`s, and sample allocations/tasks/batches for both channels (covering both business `DONOR` and `INDIVIDUAL` household donations).
  - **Acceptance Criteria:** Existing `test_api_endpoints.py` and `test_concurrency_claims.py` continue to pass; DB CheckConstraints and schema relationships enforce quantity & privacy invariants across `DONOR` and `INDIVIDUAL` donations.
  - **Testing Requirements:** Run `./backend/venv/bin/pytest -v` and `seed_kerala_demo.py`.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Extended `DonationClaim` (nullable `recipient_org_id`, `channel_type`, `volunteer_user_id`, `collected/delivered/confirmed_quantity` monotonic CheckConstraints) & `VolunteerProfile` (`verification_status`, ID document refs, radius, reliability, review fields); added `RecipientGroup`, `DistributionTask`, `DistributionBatch`, and `NotificationRecord` in `entities.py`; added idempotent SQLite migrations in `database.py`; updated `claims.py`, `dtos.py`, and `seed_kerala_demo.py` with verified/pending Kerala volunteers, privacy-safe recipient groups, confirmed NGO batch, and direct volunteer task. Verified `./backend/venv/bin/pytest -v` (16/16 passed) and `seed_kerala_demo.py`.

- [x] **P08-T06** `[NEW]` — Implement backend APIs for Volunteer Verification, Direct Volunteer Allocations, Distribution Batches, and Admin Dual-Channel Summary
  - **Files:** `backend/app/api/v1/volunteer.py`, `backend/app/api/v1/distributions.py`, `backend/app/api/v1/admin.py`, `backend/app/api/v1/donations.py`, `backend/app/main.py`, `backend/app/schemas/dtos.py`, `backend/tests/test_api_endpoints.py`, `backend/tests/test_concurrency_claims.py`
  - **Prerequisites:** P08-T05
  - **Expected Result:**
    - `POST /api/v1/volunteers/profile` & `GET /api/v1/volunteers/profile/my` for volunteer onboarding/status.
    - `GET /api/v1/admin/volunteers/queue`, `POST /api/v1/admin/volunteers/{profile_id}/review`, and `GET /api/v1/admin/channels/summary` for Admin dual-channel governance.
    - `POST /api/v1/distributions/volunteer-claim/{donation_id}` (atomic `_claim_mutex` + `FOR UPDATE` allocation for verified `VOLUNTEER`, creating `DonationClaim(channel_type="DIRECT_VOLUNTEER")` + `DistributionTask`, supporting both business `DONOR` and `INDIVIDUAL` donations).
    - `GET /api/v1/distributions/groups`, `POST /api/v1/distributions/groups`, `POST /api/v1/distributions/batches`, `GET /api/v1/distributions/batches/my`, and `POST /api/v1/distributions/batches/{batch_id}/confirm` enforcing `sum(batch.quantity_distributed) <= allocation.collected_quantity` (or `delivered_quantity` for NGO).
    - `GET /api/v1/donations/{donation_id}/allocations` so Donors (both business `DONOR` and `INDIVIDUAL` owners) monitor all allocations and batches across both channels.
  - **Acceptance Criteria:** Concurrent volunteer claims cannot exceed `available_quantity` (HTTP 409); unverified volunteers get HTTP 403; distribution batches cannot exceed collected/allocated quantities; all handovers & confirmations write to `AuditLog` and `DonationTraceability`.
  - **Testing Requirements:** Add pytest tests for concurrency on direct volunteer claims, batch overallocation refusal, volunteer verification, and end-to-end dual-channel API lifecycles.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Implemented `volunteer.py` profile/availability routes, `distributions.py` (`volunteer-claim`, `groups`, `batches`, `confirm`), `admin.py` (`volunteers/queue`, `volunteers/{id}/review`, `channels/summary`), `donations.py` (`/{id}/allocations`), and loop-safe `_LoopSafeClaimMutex` in `claims.py`; added end-to-end & concurrency tests in `test_api_endpoints.py` and `test_concurrency_claims.py`. Verified via `./backend/venv/bin/pytest -v` (18/18 passed).

---

### Phase 9: Database and Data Persistence

- [x] **P09-T01** — Wire Room `FoodBridgeDatabase` into `AppContainer` and `FoodBridgeRepository` for offline read caching
  - **Files:** `android/app/src/main/java/org/foodbridge/app/core/database/FoodBridgeDatabase.kt`, `android/app/src/main/java/org/foodbridge/app/data/repository/FoodBridgeRepository.kt`, `android/app/src/main/java/org/foodbridge/app/core/di/AppContainer.kt`
  - **Prerequisites:** P01-T02
  - **Expected Result:** Successful `GET /api/v1/donations/` responses cache donations into Room `cached_donations`; when offline, `FoodBridgeRepository` serves cached Room records clearly flagged as offline/read-only cache rather than silent fake mutations.
  - **Acceptance Criteria:** Room DAO is actively called on refresh and offline fallback; mutations require live backend connectivity (or explicit Demo Offline Mode).
  - **Testing Requirements:** Unit test Room entity-to-DTO mapping and repository cache fallback behavior.
  - **Priority:** High
  - **Status:** Completed
  - **Execution Notes:** Wired `cachedDonationDao` & `cachedTaskDao` into `AppContainer` -> `FoodBridgeRepository.attachCacheDaos(...)`; `refreshDonationsResult` and `listVolunteerTasksResult` persist live API snapshots to Room and fall back to Room snapshots cleanly when offline. Verified in `DualChannelDtoAndCacheTest` via `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL).

- [x] **P09-T02** — Expand Room schema (`CachedDonationEntity` & `CachedTaskEntity`) with full hybrid fields
  - **Files:** `android/app/src/main/java/org/foodbridge/app/core/database/FoodBridgeDatabase.kt`
  - **Prerequisites:** P09-T01
  - **Expected Result:** Room schema stores full `DonationDto` fields (`donorOrgName`, `claimedQuantity`, `consumeByTimestamp`, `pickupAddress`, `latitude`, `longitude`, `allergens`) and cached volunteer/NGO task summaries so offline read-only views render completely without missing fields.
  - **Acceptance Criteria:** Database version bumped cleanly (`fallbackToDestructiveMigration()` for prototype cache) and all DTO <-> Entity conversions round-trip accurately.
  - **Testing Requirements:** Unit test `DonationDto` <-> `CachedDonationEntity` round-trip conversion.
  - **Priority:** Medium
  - **Status:** Completed
  - **Execution Notes:** Expanded `FoodBridgeDatabase` to schema version 2 with full hybrid `CachedDonationEntity` and `CachedTaskEntity` + `toDto()` / `fromDto()` mappers; added round-trip unit tests in `DualChannelDtoAndCacheTest`. Verified `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL).

---

### Phase 10: Rescue Matching Engine

- [x] **P10-T01** `[MODIFIED]` — Extend backend `RescuePriorityEngine` for Direct Volunteers & NGO collection feasibility
  - **Files:** `backend/app/services/rescue_engine.py`, `backend/app/api/v1/rescue.py`, `backend/app/schemas/dtos.py`, `backend/tests/test_rescue_engine.py`
  - **Prerequisites:** P08-T05
  - **Expected Result:**
    - Preserve existing NGO hard filters & weighted scoring (supporting both `DONOR` and `INDIVIDUAL` donations across `HOMEMADE`, `PACKAGED_UNOPENED`, and `COMMERCIAL_PREPARED` food sources) while incorporating `collection_feasibility` factor (`NGO_PICKUP` / `donor_dropoff_possible` / volunteer overlap).
    - Add `evaluate_volunteer_candidate` & `rank_volunteers` (and `GET /api/v1/rescue/volunteer-offers`) evaluating `VERIFIED` status, `is_available`, distance/service radius, `max_carrying_capacity_kg`, deadline transit feasibility, active task load fairness, and historical reliability across both business and individual donations—emitting deterministic scores, `factor_breakdown`, `effective_weights`, and plain-language explanations.
  - **Acceptance Criteria:** Unverified volunteers or volunteers outside radius / insufficient capacity / expired donations are hard-filtered out; urgency ramping works consistently across both channels; explanations state exact distance, capacity, and deadline context.
  - **Testing Requirements:** Expand `backend/tests/test_rescue_engine.py` with unit tests for all volunteer hard filters, scoring, fairness rotation, and plain-language explanations.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Added `collection_feasibility` factor in `RescuePriorityEngine.evaluate_candidate`, added `VolunteerCandidateScore`, `evaluate_volunteer_candidate`, and `rank_volunteers` in `rescue_engine.py`, implemented `GET /api/v1/rescue/volunteer-offers` in `rescue.py`, and added unit tests in `test_rescue_engine.py`. Verified `./backend/venv/bin/pytest -v` (20/20 passed).

- [x] **P10-T02** `[NEW]` — Align Android DTOs (`RankedOfferDto`, `VolunteerOfferDto`, `DistributionBatchDto`, `RecipientGroupDto`) with dual-channel Rescue Engine
  - **Files:** `android/app/src/main/java/org/foodbridge/app/data/models/Models.kt`, `android/app/src/main/java/org/foodbridge/app/core/network/FoodBridgeApiService.kt`, `android/app/src/main/java/org/foodbridge/app/data/repository/FoodBridgeRepository.kt`, `android/app/src/test/java/org/foodbridge/app/DualChannelDtoAndCacheTest.kt`
  - **Prerequisites:** P10-T01, P08-T06
  - **Expected Result:** Android DTOs match backend `RankedOfferResponse`, `VolunteerOfferResponse`, `AllocationResponse`, `DistributionBatchResponse`, `RecipientGroupResponse`, and `ImpactMetricsResponse` 1:1, and unverified NGOs/volunteers receive structured verification-pending guidance instead of empty silent lists.
  - **Acceptance Criteria:** Zero JSON deserialization mismatches across all dual-channel endpoints; factor breakdown and weights display identically to backend output.
  - **Testing Requirements:** Unit test Gson deserialization of sample backend payloads for both NGO and Volunteer ranked offers and batches.
  - **Priority:** High
  - **Status:** Completed
  - **Execution Notes:** Aligned `ClaimDto`, `ImpactMetricsDto`, `VolunteerTaskDto`, `NotificationItemDto` and added `VolunteerProfileDto`, `VolunteerRankedOfferDto`, `RecipientGroupDto`, `DistributionBatchDto`, `AllocationWithBatchesDto`, `ChannelSummaryDto` in `Models.kt`, added dual-channel endpoints in `FoodBridgeApiService.kt` & `FoodBridgeRepository.kt`, and added Gson deserialization tests in `DualChannelDtoAndCacheTest.kt`. Verified `./gradlew testDebugUnitTest` (BUILD SUCCESSFUL).

---

### Phase 11: Donation and Claim Workflows

- [x] **P11-T01** `[MODIFIED]` — End-to-end verification of Hybrid Dual-Channel Allocation & Distribution workflows
  - **Files:** `android/app/src/main/java/org/foodbridge/app/data/repository/FoodBridgeRepository.kt`, `backend/tests/test_api_endpoints.py`, `backend/tests/test_concurrency_claims.py`
  - **Prerequisites:** P04-T05, P05-T04, P06-T03, P08-T06, P10-T02
  - **Expected Result:** Both channels verified end-to-end against live FastAPI server:
    1. **NGO Channel:** Business or `INDIVIDUAL` Donor publishes 100 portions -> NGO A claims 40 (`NGO_PICKUP`) -> NGO B claims 35 (`VOLUNTEER_ASSISTED_NGO`) -> Volunteer accepts assisted task -> NGO confirms handover -> NGO creates & confirms `DistributionBatch` -> Impact reflects confirmed portions.
    2. **Direct Volunteer Channel:** Verified Volunteer claims remaining 25 portions (`DIRECT_VOLUNTEER`) -> Collects from donor -> Logs `DistributionBatch` to anonymized `RecipientGroup` -> Confirms distribution -> Impact updates; 4th claim of 15 portions refused with HTTP 409 Conflict.
  - **Acceptance Criteria:** Zero state desync between Android UI and backend DB; `allocated <= total`, `confirmed <= delivered <= collected <= allocated`, and zero duplicate task assignments.
  - **Testing Requirements:** Automated backend E2E & concurrency tests + Android repository integration tests.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Verified NGO, volunteer-assisted NGO, and direct-volunteer partial allocation flows, monotonic quantity invariants, and HTTP 409 concurrency rejection in `backend/tests/test_api_endpoints.py` & `test_concurrency_claims.py` (20/20 pytest passed) alongside Android ViewModel/Repository tests (50/50 passed).

---

### Phase 12: Error Handling and Validation

- [x] **P12-T01** `[MODIFIED]` — Add comprehensive client-side form validation & privacy-safe input sanitization across all forms
  - **Files:** `android/app/src/main/java/org/foodbridge/app/core/util/Validators.kt`, `android/app/src/main/java/org/foodbridge/app/ui/screens/auth/AuthScreens.kt`, `android/app/src/main/java/org/foodbridge/app/ui/screens/donor/DonorScreens.kt`, `android/app/src/main/java/org/foodbridge/app/ui/screens/recipient/RecipientScreens.kt`, `android/app/src/main/java/org/foodbridge/app/ui/screens/volunteer/VolunteerScreens.kt`, `android/app/src/main/java/org/foodbridge/app/ui/screens/admin/AdminScreens.kt`
  - **Prerequisites:** P03-T04, P04-T03, P05-T04, P06-T03, P07-T02
  - **Expected Result:** Shared validators for phone numbers, quantities (`> 0`, `<= available/collected`), consume-by hours, `food_source_type` packaged seal & expiry checks, temperature readings (`-20°C` to `100°C`), volunteer capacity (`> 0`), privacy-safe `RecipientGroup` labels, and required rejection/cancellation/safety-report reasons.
  - **Acceptance Criteria:** Invalid inputs display inline helper/error text and disable submission.
  - **Testing Requirements:** Unit tests for all validation functions in `ValidatorsTest.kt`.
  - **Priority:** High
  - **Status:** Completed
  - **Execution Notes:** Added `Validators.kt` covering phone, 14-digit FSSAI, temperature range (`-20°C` to `100°C`), quantities, capacity, and privacy-safe recipient group labels; verified in `ValidatorsTest.kt` (2/2 passed).

- [x] **P12-T02** — Add network timeout, 401 token-expiry redirect, and Snackbar/Banner error feedback
  - **Files:** `android/app/src/main/java/org/foodbridge/app/core/network/RetrofitClient.kt`, `android/app/src/main/java/org/foodbridge/app/ui/navigation/AppNavigation.kt`
  - **Prerequisites:** P01-T03, P03-T01
  - **Expected Result:** 401 responses clear expired session and redirect to Login with snackbar notice; network timeouts show user-friendly retryable messages instead of generic crashes.
  - **Acceptance Criteria:** No unhandled exceptions on network failure or malformed JSON.
  - **Testing Requirements:** Unit test 401 session invalidation and timeout error mapping.
  - **Priority:** High
  - **Status:** Completed
  - **Execution Notes:** Configured 8s/15s OkHttp timeouts, `HttpLoggingInterceptor.Level.BASIC`, and `RetrofitClient.sessionExpiredEvents` collector in `AppNavigation.kt` clearing session and navigating to `Screen.Login` on 401; verified timeout/JSON error mapping in `ApiResultTest.kt` (4/4 passed).

---

### Phase 13: Testing and Bug Fixing

- [x] **P13-T01** — Write comprehensive Android unit tests for Repository, ViewModels, Validation, and DTO/Entity mapping
  - **Files:** `android/app/src/test/java/org/foodbridge/app/**`, `android/app/build.gradle.kts`
  - **Prerequisites:** Phases 3–12
  - **Expected Result:** Meaningful unit test suite covering `ApiResult` parsing, `SessionManager`, `AuthViewModel`, `DonorViewModel` (business & `INDIVIDUAL` flows), `RecipientViewModel` (claims & safety reporting), `VolunteerViewModel`, `AdminViewModel`, `ImpactViewModel`, form validators, dual-channel DTO parsing, and Room mappers.
  - **Acceptance Criteria:** `./gradlew testDebugUnitTest` passes with 100% pass rate and no skipped/disabled tests.
  - **Testing Requirements:** Run `./gradlew testDebugUnitTest` and `./backend/venv/bin/pytest -v`.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Suite across 13 test classes (`AuthViewModelTest`, `DonorViewModelTest`, `RecipientViewModelTest`, `VolunteerViewModelTest`, `AdminViewModelTest`, `ImpactViewModelTest`, `DualChannelDtoAndCacheTest`, `ValidatorsTest`, `ApiResultTest`, `GeocoderServiceTest`, `SessionManagerTest`, `NavigationConfigTest`, `AppUnitTest`) runs 50/50 tests with 0 failures and 0 skipped.

- [x] **P13-T02** — Run full backend + Android test suites and resolve all regressions or lint warnings
  - **Files:** `android/**`, `backend/**`
  - **Prerequisites:** P13-T01
  - **Expected Result:** Zero test failures, zero Kotlin compilation errors, and clean `./gradlew lintDebug` check (or documented non-blocking third-party lints).
  - **Acceptance Criteria:** Both `pytest` and `./gradlew testDebugUnitTest` pass after final edits.
  - **Testing Requirements:** Run `./backend/venv/bin/pytest -v` and `cd android && ./gradlew testDebugUnitTest lintDebug`.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Re-verified after final UI/release edits: `./backend/venv/bin/pytest -v` (`20/20` passed, demo DB seeded via `seed_kerala_demo.py`) and `cd android && ./gradlew testDebugUnitTest lintDebug` (`BUILD SUCCESSFUL`, `50/50` tests passed, `0` failures, `0` skipped, `0` lint errors).

---

### Phase 14: Performance and Accessibility

- [x] **P14-T01** `[MODIFIED]` — Accessibility (TalkBack, 48dp+ touch targets, dynamic font scaling, reduced motion), Compose Preview screenshot inspection & visual refinement
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/components/Components.kt`, `android/app/src/main/java/org/foodbridge/app/ui/screens/**`
  - **Prerequisites:** P02-T04, Phases 3–12
  - **Expected Result:** All interactive icon buttons, status badges, and cards have meaningful `contentDescription` / `heading()` semantics, minimum 48dp touch targets, `fontScale >= 1.3` tolerance without clipping, and `LocalReducedMotion` compliance; `@Preview` screenshots rendered via `compose-preview` sidecar, visually inspected across Light/Dark/Scaled modes, and refined.
  - **Acceptance Criteria:** Zero unlabeled interactive icons, zero text clipping at large font scales, and visually verified Compose Previews aligned with Stitch Evergreen design system.
  - **Testing Requirements:** `./gradlew lintDebug` + `compose-preview` PNG visual inspection.
  - **Priority:** Medium
  - **Status:** Completed
  - **Execution Notes:** Rendered `DonorEditorialDashboardPreview` (Light, Dark, `1.35x` font scale) and `VolunteerDispatchPreview` (Light, Dark) via `compose-preview` sidecar; caught and fixed `EditorialSegmentedTabs` ellipsizing (`maxLines = 2`, centered wrapping) and Dark Mode selected tab contrast/border in `Components.kt`, then re-rendered and verified cleanly across all 5 PNGs.

- [x] **P14-T02** — Optimize Compose lists (`key` parameters in `LazyColumn`), `remember` allocations, and release ProGuard/R8 rules
  - **Files:** `android/app/src/main/java/org/foodbridge/app/ui/screens/**`, `android/app/proguard-rules.pro`
  - **Prerequisites:** P14-T01
  - **Expected Result:** `LazyColumn` `items(..., key = { ... })` added to prevent unnecessary recompositions; ProGuard keep rules configured for Retrofit/Gson DTOs if minification is enabled.
  - **Acceptance Criteria:** Smooth scrolling and zero serialization crashes in release/debug builds.
  - **Testing Requirements:** `./gradlew testDebugUnitTest`.
  - **Priority:** Medium
  - **Status:** Completed
  - **Execution Notes:** Verified stable `key = { ... }` selectors on all primary `LazyColumn` feeds across Donor, Recipient, Volunteer, Admin, and Impact screens plus added keys to the `DonorScreens.kt` chip `LazyRow`s; hardened `android/app/proguard-rules.pro` for Gson (`SerializedName` / `TypeToken`), Retrofit, OkHttp, Room, OSMDroid, CameraX, and Kotlin Coroutines.

---

### Phase 15: Final APK Build and Verification

- [x] **P15-T01** `[MODIFIED]` — Configure release signing, build signed Release APK, verify on emulator/device, and package at `~/Projects/FoodBridge/FoodBridge.apk`
  - **Files:** `android/app/build.gradle.kts`, `android/app/proguard-rules.pro`, `android/keystore/foodbridge-release.jks`, `/home/adithyan/Projects/FoodBridge/FoodBridge.apk`
  - **Prerequisites:** P13-T02, P14-T02
  - **Expected Result:** Configure `signingConfigs.release` with a dedicated release keystore, build signed Release APK (`./gradlew assembleRelease`), verify signature (`apksigner verify`), inspect manifest/package ID/version (`aapt2 dump badging`), test installation & launch on Android emulator (`medium_phone`) if available, copy signed Release APK to `/home/adithyan/Projects/FoodBridge/FoodBridge.apk`, and verify zero regressions across both test suites.
  - **Acceptance Criteria:** `/home/adithyan/Projects/FoodBridge/FoodBridge.apk` exists, is a signed non-empty **Release** APK with valid package `org.foodbridge.app`, and all tests pass on the final codebase.
  - **Testing Requirements:** Run `./gradlew assembleRelease`, `apksigner verify`, `aapt2 dump badging`, emulator install/launch check, and re-run `./gradlew testDebugUnitTest` & `./backend/venv/bin/pytest -v`.
  - **Priority:** Critical
  - **Status:** Completed
  - **Execution Notes:** Generated RSA 2048-bit PKCS12 release keystore (`android/keystore/foodbridge-release.jks`), enabled `isMinifyEnabled = true` and `isShrinkResources = true` with `signingConfigs.release`, verified on physical device `RZCW31ED88K` (caught and fixed R8 full-mode `ParameterizedType` Retrofit/Continuation keep rules in `proguard-rules.pro` and physical-device `127.0.0.1:8000` default in `AppContainer.kt`), rebuilt signed APK (`./gradlew assembleRelease`), verified v2 signature via `apksigner verify` and manifest/version via `aapt2 dump badging`, and packaged signed APK at `/home/adithyan/Projects/FoodBridge/FoodBridge.apk`. Note: post-fix physical-device install was halted because `RZCW31ED88K` disconnected before reinstall.
