# FoodBridge — Surplus Food Rescue & Redistribution Platform

> [!IMPORTANT]
> **Safety & Authenticity Mandates:**
> - **AI Never Certifies Food Safety:** AI vision and NLP services strictly provide draft item extractions and advisory flags. All safety-critical parameters (preparation time, shelf-life, allergens, storage, visual acceptance) require explicit human confirmation at listing, collection, and handover.
> - **All Prototype Targets are PROPOSED:** System benchmarks and throughput goals are proposed engineering targets, not validated production metrics.
> - **Synthetic Data Notice:** All seed data, organizations, geographic coordinates, and transaction logs in this project are strictly **SIMULATED DATA** representing Kerala, India (Kochi / Ernakulam district).

---

## 1. Project Overview

**FoodBridge** is a coordination layer connecting food donors (restaurants, caterers, banquet halls, canteens) with verified recipient organizations (shelters, orphanages, food banks, community kitchens) to coordinate the rescue and redistribution of surplus safe food before it spoils.

### Core Principles
- **Speed matters:** Perishable food nearing its consume-by deadline receives automated urgency prioritization.
- **Recipient pickup is primary:** The default delivery model is recipient pickup; donor drop-off is secondary; backup volunteer transport is matched only when routes overlap.
- **Human verification is mandatory:** Donors confirm safety and freshness checklists before publishing; recipients physically inspect food before acceptance.
- **AI assists data entry only:** AI vision assists in drafting item names and categories from photos—it never certifies food safety, shelf-life, or edibility.
- **Fairness & starvation prevention:** Weighted scoring penalizes recently over-served organizations to rotate surplus across smaller shelters.
- **Strict concurrency safety:** PostgreSQL transactions and row-level locking strictly uphold `claimed_quantity <= total_quantity`.
- **Traceability & auditability:** Every status change, custody handover, and temperature log is permanently recorded in the audit trail.

---

## 2. Tech Stack

### Android Client
- **Platform:** Native Android (Kotlin)
- **UI Framework:** Jetpack Compose with Material 3 Design Tokens
- **Architecture:** MVVM + Clean Architecture with Coroutines & StateFlow
- **Navigation:** Navigation Compose across 27 distinct screens and 4 role dashboards
- **Networking:** Retrofit 2 + OkHttp 3 with JWT Authorization interceptor
- **Local Persistence:** Room Database for caching active rescue listings
- **Image & Camera:** Coil for Compose + CameraX photo capture integration
- **Design Tokens:** High-contrast palette (`#245C45`, `#183C2D`, `#6BA47C`, `#E8F0E8`, `#F7F7F2`, `#202821`, `#E8A23A`, `#C84F49`)

### Backend Service
- **Runtime:** Python 3.14 + FastAPI (Asynchronous REST API)
- **Database:** PostgreSQL + PostGIS (via async SQLAlchemy 2.0 + asyncpg), with zero-dependency `aiosqlite` support for fast local test execution
- **Authentication:** JWT Bearer tokens with bcrypt password hashing
- **Rescue Engine:** Deterministic, explainable two-stage ranking engine (Hard filters + Dynamic weighted scoring)
- **State Machine:** 14-state lifecycle table preventing invalid transitions
- **Notifications:** Sandbox SMS & push notification provider with `[SIMULATED]` badges
- **AI Vision:** Google Gemini 2.5 Flash multimodal vision API with fallback Kerala cuisine mock detector

---

## 3. System Architecture & 27 Screens Map

```mermaid
graph TD
    Splash["1. Splash & Brand"] --> Onboarding["2. Onboarding"]
    Onboarding --> Auth["3. Login & Register"]
    Auth --> RoleSelect["4. Role Selection (Donor / Recipient / Volunteer)"]
    RoleSelect --> OrgReg["5. Organization Registration"]
    OrgReg --> VerifyWait["6. Verification Pending"]

    subgraph DonorNavGraph["Donor Flow"]
        DonorNav["Donor Bottom Bar"] --> D_Home["7. Donor Home Dashboard"]
        D_Home --> D_Create["8. Create Donation (Camera)"]
        D_Create --> D_AI["9. AI Extraction Screen"]
        D_AI --> D_Confirm["10. Editable Draft Confirmation"]
        D_Home --> D_Detail["11. Donation Detail & Claim Progress"]
        D_Home --> D_Handover["18. Handover Verification Scan"]
    end

    subgraph RecipientNavGraph["Recipient Flow"]
        RecipientNav["Recipient Bottom Bar"] --> R_Home["12. Recipient Home Dashboard"]
        R_Home --> R_Feed["13. Available Food Feed"]
        R_Feed --> R_Offer["14. Ranked Offer Details"]
        R_Offer --> R_Reason["15. Ranking Explanation Modal"]
        R_Offer --> R_Claim["16. Partial Claim Quantity Selector"]
        R_Home --> R_Pickup["17. Pickup Coordination Screen"]
        R_Pickup --> R_Inspect["18. Handover Inspection & Acceptance/Rejection"]
    end

    subgraph VolNavGraph["Volunteer Flow"]
        VolNav["Volunteer Bottom Bar"] --> V_Tasks["19. Volunteer Task Feed"]
        V_Tasks --> V_Detail["20. Task Route & Accept/Decline"]
    end

    subgraph GlobalCommon["Common & Admin"]
        AdminNav["Admin Bottom Bar"] --> A_Dash["24. Admin Dashboard"]
        A_Dash --> A_Queue["25. Org Verification Queue"]
        A_Queue --> A_Flag["26. Safety Flag Review"]
        A_Dash --> A_Audit["27. Audit & Override Log"]
        R_Home --> Impact["21. Impact Dashboard (Rescued kg, Est. Meals)"]
        D_Home --> Notifs["22. Notifications Hub"]
        R_Home --> Profile["23. Profile & Settings"]
    end
```

---

## 4. Getting Started

### Prerequisites
- Python 3.10+ (Python 3.14 recommended)
- Java 17+ or OpenJDK 21+ for Android tooling
- Android SDK 34 / Android Studio Iguana+ (or `android-cli`)

### Backend Setup
1. Create and activate a Python virtual environment:
   ```bash
   python3 -m venv backend/venv
   source backend/venv/bin/activate
   ```
2. Install dependencies:
   ```bash
   pip install -r backend/requirements.txt
   ```
3. Run automated tests (13 tests verifying concurrency, state machine, rescue engine, and full API lifecycle):
   ```bash
   pytest backend/tests -v
   ```
4. Seed the Kerala demo scenario:
   ```bash
   python backend/seed/seed_kerala_demo.py
   ```
5. Start the FastAPI development server:
   ```bash
   uvicorn backend.app.main:app --host 0.0.0.0 --port 8000 --reload
   ```
   Interactive Swagger documentation is available at `http://127.0.0.1:8000/docs`.

### Android Setup
1. Open the `/android` folder in **Android Studio** or build via command line:
   ```bash
   cd android
   ./gradlew test
   ./gradlew assembleDebug
   ```
2. Launch on an Android Emulator or connected physical device.
3. The app connects to `http://10.0.2.2:8000/` by default in emulator mode (configurable in Profile & Settings).

---

## 5. The Kerala 100-Portion Demo Scenario

To demonstrate deterministic partial claims and over-allocation prevention:
```bash
python backend/seed/seed_kerala_demo.py
```

### Scenario Steps:
1. **Donor (Grand Malabar Spice Restaurant, Marine Drive, Kochi)** lists **100 portions** of wedding banquet Vegetable Biryani.
2. **Rescue Priority Engine** evaluates verified Kerala recipients and ranks:
   - Rank #1: **Snehabhavan Children's Shelter** (Kaloor, 2.3 km) — Score: `0.8686`
   - Rank #2: **Ashraya Senior Care Home** (Ravipuram, 2.4 km) — Score: `0.8643`
   - Rank #3: **Hope Haven Transit Shelter** (Thevara, 5.9 km) — Score: `0.8404`
   - Rank #4: **Karunya Community Food Bank** (Edappally, 5.6 km) — Score: `0.7844`
3. **Sequential Partial Claims:**
   - **Recipient A (Snehabhavan):** Claims **40 portions** $\rightarrow$ Remaining: **60 portions**.
   - **Recipient B (Ashraya):** Claims **35 portions** $\rightarrow$ Remaining: **25 portions**.
   - **Recipient C (Karunya):** Claims **25 portions** $\rightarrow$ Remaining: **0 portions** (State transitions to `CLAIMED`).
4. **4th Claim Refusal:**
   - **Recipient D (Hope Haven):** Attempts to claim **15 portions**.
   - Backend refuses with `HTTP 409 Conflict: Requested 15.0 exceeds remaining 0.0`.
   - Invariant `claimed_quantity (100.0) <= total_quantity (100.0)` is strictly upheld.

---

## 6. Pre-Seeded Demo Accounts

| Role | Name | Phone Number | Password | Notes |
|---|---|---|---|---|
| **Admin** | Deepa Nambiar (Safety Officer) | `+919847000000` | `admin123` | FSSAI / Food Safety Inspector |
| **Donor** | Chef Ramesh Pillai (Grand Malabar Spice) | `+919847011111` | `donor123` | Marine Drive, Kochi |
| **Recipient A** | Sister Mary Grace (Snehabhavan Shelter) | `+919847022222` | `shelter123` | Kaloor, Kochi |
| **Recipient B** | Dr. K. G. Menon (Ashraya Senior Care) | `+919847033333` | `ashraya123` | Ravipuram, Kochi |
| **Recipient C** | Abdul Rasheed (Karunya Food Bank) | `+919847044444` | `karunya123` | Edappally, Kochi |
| **Recipient D** | Mathew Varghese (Hope Haven Shelter) | `+919847055555` | `haven123` | Thevara, Kochi |

---

## 7. Known Limitations & Future Work

- **Temperature Sensor Interop:** Physical temperature readings at handover are currently entered manually by the inspecting recipient. Future work includes BLE thermocouple integration.
- **Offline Sync Queuing:** Claim transactions require live network connectivity to enforce atomic row locks. Offline mode supports read-only cached listings.
- **Routing API:** Transit time estimates currently use Kerala urban transit models (25 km/h + 15 min handling buffer). Direct Google Maps Distance Matrix integration can be enabled via API key.

---

## 8. Disclaimers

> [!CAUTION]
> **Safety Disclaimer:** AI does not inspect, test, or guarantee food edibility. Human verification checklists are mandatory for all listing, collection, and handover steps.
> **Prototype Data Notice:** All metrics, organization names, and geographic points are synthetic **SIMULATED DATA** for software prototype evaluation.
