# FoodBridge — Surplus Food Rescue Coordination (PRD v2.0)

> [!IMPORTANT]
> **Honesty, Safety & Data Mandates (PRD v2.0 §14, §20):**
> - **No Guaranteed Food Safety:** FoodBridge is a coordination layer only. It does **not** inspect, test, store, or certify food safety or edibility. Mandatory human confirmation checklists apply at listing, collection, and handoff.
> - **Rules-Based Matching — Not AI:** Matching uses deterministic eligibility gates and explainable weighted scoring (**35% / 30% / 25% / 10%**). The optional photo-assisted draft helper only assists listing form entry and never certifies food safety or replaces human review.
> - **No Unverified Claims:** Prototype documentation and UI make **no** claims of real-world NGO partnerships, background-checked volunteers, or unvalidated CO₂/emissions savings.
> - **Sample / Simulated Data:** Seed accounts, listings, organizations, coordinates, and demo metrics are strictly **SIMULATED / SAMPLE DATA** for prototype evaluation.

See [PRD_V2_ALIGNMENT.md](./PRD_V2_ALIGNMENT.md) for the complete PRD v2.0 vision, design tokens, FR-01..FR-26 traceability matrix, and §19 open decisions.

---

## 1. Overview

**FoodBridge** connects food donors (households, restaurants, bakeries, caterers, canteens, and trusts) with **verified recipient organizations** (shelters, food banks, community kitchens) and **eligible individual recipients** through a privacy-first, calm, editorial coordination workflow focused on **Thiruvananthapuram, Kerala**.

### Dual Recipient Pathways
Donors choose which pathway(s) may receive each listing:
- **Organization (`ORGANIZATION`):** Verified shelters, orphanages, food banks, and community kitchens.
- **Direct Individual (`INDIVIDUAL`):** Eligible individuals or households via a private, mediated pathway. **There is no public individual recipient directory**; exact address and contact details remain hidden except to authorized task participants.
- **Both (`BOTH`):** Open to either eligible organizations or individual recipients based on hard eligibility checks and rules-based scoring.

### Five Platform Roles
1. **Donor** (`INDIVIDUAL`, `BUSINESS`, `ORGANIZATION`) — Lists surplus with storage, allergen, pathway, and pickup-window details; business and organization donors provide a 14-digit FSSAI number for onboarding, while household donors do not.
2. **Recipient Organization** (`RECIPIENT`) — Admin-reviewed NGO, shelter, or community kitchen claiming surplus and recording confirmed `DistributionBatch` handoffs.
3. **Individual Recipient** (`INDIVIDUAL_RECIPIENT`) — Private, consented recipient profile storing only eligibility status, approximate area, and delivery preferences.
4. **Volunteer** (`VOLUNTEER`) — Admin-reviewed helper coordinating pickup and handoff for direct individual or volunteer-assisted organization deliveries.
5. **Admin / Moderator** (`ADMIN`) — Reviews verifications, safety flags, and overrides with logged audit reasons.

---

## 2. Design System (PRD v2.0 §10)

Calm, editorial, human-centered Material 3 palette with harmonious accessible Dark Mode (**≥ 4.5:1** contrast), restrained radii, hairline dividers, 48dp+ touch targets, TalkBack semantics, reduced-motion support, and Malayalam localization readiness:

| Token | Hex | Purpose |
|---|---|---|
| **Warm Ivory** | `#F7F5EF` | Canvas and neutral surfaces |
| **Forest Green** | `#244C3A` | Primary actions, active controls, headers |
| **Sage** | `#A7B99E` | Supportive panels and secondary surfaces |
| **Harvest** | `#E7B873` | Deadline highlights (used sparingly) |
| **Charcoal** | `#252923` | Primary readable text |
| **Divider** | `#D9DED6` | Hairline borders and list separators |

Primary navigation tabs align to **Home**, **Discover**, **Activity**, and **Profile** (Admin keeps dedicated governance tabs).

---

## 3. Explainable Rules-Based Matching (PRD v2.0 §9)

Matching is strictly **deterministic and rules-based (NOT AI)**:

1. **Hard Eligibility Gates:** Excludes unavailable, expired, cancelled, flagged, or zero-remaining listings; enforces donor recipient pathway (`ORGANIZATION` / `INDIVIDUAL` / `BOTH`), recipient verification/eligibility, dietary compatibility, remaining quantity, and pickup-window feasibility.
2. **Weighted Scoring:**
   - **Pickup feasibility / distance — 35%**
   - **Urgency (time to consume-by deadline) — 30%**
   - **Quantity / capacity fit — 25%**
   - **Recipient preference — 10%**

Every match exposes its per-factor breakdown and plain-language explanation so donors, recipients, and volunteers can see *why* a listing was prioritized.

---

## 4. Impact & SDG Framing (PRD v2.0 §20, §21)

- Impact metrics count **delivered / confirmed** records only (unconfirmed claims, drafts, expired, and cancelled listings are excluded).
- Units and estimation method (`KG_PER_MEAL`) are disclosed explicitly.
- Demo/seed metrics carry a visible **Sample / Simulated Data** indicator.
- Environmental and social alignment is framed honestly around **SDG 2 (Zero Hunger)**, **SDG 12 (Responsible Consumption & Production)**, and **SDG 13 (Climate Action — indirect relevance only)**, with **no unvalidated CO₂ or emissions savings claims**.

---

## 5. Tech Stack

### Android Client (`/android`)
- **Platform:** Native Android (Kotlin, `minSdk = 24`, `compileSdk / targetSdk = 34`, current release `v2.0.2`)
- **UI:** Jetpack Compose + Material 3 (PRD v2.0 tokens, Light/Dark, reduced motion)
- **Architecture:** MVVM + Coroutines / `StateFlow` + `AppContainer` DI
- **Networking & Storage:** Retrofit 2 / OkHttp 3 (JWT auth) + Room v2 offline read cache
- **Media & Maps:** CameraX + Coil + `osmdroid` (optional map view with privacy radius circles & external `geo:` navigation)

### Backend Service (`/backend`)
- **Runtime:** Python + FastAPI (async REST API)
- **Database:** PostgreSQL / Supabase (`asyncpg`) with local SQLite (`aiosqlite`) support for development and tests
- **Auth:** JWT Bearer tokens + bcrypt password hashing
- **Core Services:** Deterministic `RescuePriorityEngine`, state machine & atomic mutex/row-lock claim guards, `AuditLog` + `DonationTraceability`, DB-persisted sandbox notifications, photo upload (`/uploads`)
- **Optional Draft Helper:** Gemini Vision API (`GEMINI_MODEL`) with local fallback to assist listing form entry only — human confirmation is always required

---

## 6. Local Context & Sample Data

PRD v2.0 centers its prototype context on **Thiruvananthapuram, Kerala** (e.g., **Palayam**, **Pattom**, **Kowdiar**, **Kazhakkoottam**) with everyday sample names such as **Anjali Menon**, **Biju Thomas**, **Fr. Mathews George**, **Vineeth Krishnan**, **Nithya Rajendran**, **Azad Hotel & Bakery Palayam**, and **Karunalayam Trust Pattom**.

> [!NOTE]
> **Simulated Data Notice:** All people, organizations, coordinates, and transaction logs in `backend/seed/seed_kerala_demo.py` are **fictional Thiruvananthapuram sample data** for software evaluation—not real partnerships.

---

## 7. Getting Started

### Prerequisites
- Python 3.10+
- JDK 17+ / Android Studio + Android SDK 34

### Backend Setup
```bash
python3 -m venv backend/venv
source backend/venv/bin/activate
pip install -r backend/requirements.txt

# Run automated backend tests (PRD v2.0 + security hardening: 31/31 passing)
pytest backend/tests -v

# Seed simulated demo data
python backend/seed/seed_kerala_demo.py

# Start FastAPI server (Swagger UI at http://127.0.0.1:8000/docs)
uvicorn backend.app.main:app --host 0.0.0.0 --port 8000 --reload
```

### Production Hosting (Render)
The repository includes a [Render Blueprint](./render.yaml) and [Dockerfile](./Dockerfile) for a one-click free deployment with SQLite.

1. In Render, create a Blueprint from this GitHub repository. Render reads `render.yaml`, builds the Docker image, and starts the service at `/health`.
2. The Blueprint sets these variables automatically:
   - `ENVIRONMENT=production`
   - `JWT_SECRET` — generated by Render. Keep it private.
   - `DEMO_ADMIN_PASSWORD` — generated by Render for the seeded production demo admin (`+919847000000`). View it in the Render Environment tab, or set your own strong value. In development the demo admin password remains `admin123`.
   - `SEED_DEMO_ON_START=1` — seeds labeled `SAMPLE / SIMULATED DATA` demo accounts and listings on the first start when the database is empty.
3. Optional: add `GEMINI_API_KEY` in the Render dashboard. The Listing Draft Helper uses a local fallback when it is empty.
4. Open `https://<your-service>.onrender.com/health` and `/docs` to verify the live API.
5. Build the Android release with the live URL (or set it later in Profile & Settings):
   ```bash
   cd android
   ./gradlew assembleRelease -PFOODBRIDGE_API_BASE_URL=https://<your-service>.onrender.com/
   ```

To use hosted PostgreSQL instead of SQLite, add a `DATABASE_URL` variable in Render. The backend accepts `postgresql://`, `postgresql+asyncpg://`, and `sslmode=require`.

Free-tier notes: the Render free web service sleeps after inactivity and starts slowly on the next request. The SQLite file and photo uploads live on the container filesystem, so all data can reset on restart or redeploy. Move to hosted PostgreSQL (and persistent storage) before real usage.

### Android Setup
```bash
cd android
./gradlew testDebugUnitTest   # v0.5.0 baseline: 55/55 passing
./gradlew assembleDebug
```
Open `/android` in Android Studio or install the debug build on an emulator/device. Emulator default API base URL is `http://10.0.2.2:8000/` (configurable in **Profile & Settings**).

---

## 8. Key Documentation

- [PRD_V2_ALIGNMENT.md](./PRD_V2_ALIGNMENT.md) — PRD v2.0 vision, 5 roles, dual pathways, §10 tokens, §9 matching weights, FR-01..FR-26 traceability matrix (**Implemented** vs **Planned/Assumed**), §14/§20 guardrails, and §19 Open Decisions.
- [DEVELOPMENT_PLAN.md](./DEVELOPMENT_PLAN.md) — Historical task-by-task implementation roadmap (`P01`–`P15`) and execution audit trail.
- [CHANGELOG.md](./CHANGELOG.md) — Release history (`v0.2.0`–`v0.5.0`).

---

## 9. Known Limitations & Honest Scope Notes

- **Temperature Checks:** Handover temperature values are entered manually; BLE sensor integration is not implemented.
- **Notifications:** Alerts are persisted in-app with `[SIMULATED]` sandbox badges; live SMS/push (FCM) integration is pending §19 decisions.
- **Offline Mode:** Active claims/allocations require live server connectivity to uphold atomic over-allocation guards. Offline mode serves Room-cached read-only listings or an explicitly labeled Demo Sandbox.
- **Routing ETA:** Distance and transit times use Haversine distance with an urban transit heuristic rather than a live traffic API.
- **Localization:** English is complete; Malayalam (`values-ml/strings.xml`) starter strings cover core navigation, pathways, statuses, and notices ahead of full native-speaker review.
- **Verification:** Prototype Admin review does not perform external government or background checks.

---

## 10. Disclaimers

- **Food Safety:** FoodBridge does not inspect, test, or guarantee food safety or edibility. Human checklists and local judgment are required at every step.
- **Statutory Compliance:** Platform onboarding distinctions (such as omitting FSSAI fields for household donors) are **not** legal advice and do not assert statutory exemptions under Indian food safety laws (FSSAI / IFSA).
- **Prototype Status:** All metrics, identities, locations, and demo scenarios are **SIMULATED DATA** for engineering evaluation.
