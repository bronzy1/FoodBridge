# FoodBridge — PRD v2.0 Alignment & Traceability (December 2026)

> **Status:** Active Alignment Document (Prototype / Simulated-Data Pilot)
> **Scope:** Thiruvananthapuram, Kerala (initial civic pilot context; sample data only)
> **Related Docs:** [README.md](./README.md) · [DEVELOPMENT_PLAN.md](./DEVELOPMENT_PLAN.md) · [CHANGELOG.md](./CHANGELOG.md)

---

## 1. PRD v2.0 Vision

**FoodBridge** is a calm, human-centered surplus food coordination platform designed to help donors, verified recipient organizations, eligible individual recipients, volunteers, and civic moderators move edible surplus food quickly and transparently before its consume-by deadline.

The PRD v2.0 alignment shifts FoodBridge from an organization-only, monochrome prototype toward:
- **Dual recipient pathways** supporting both **Organization** (`ORGANIZATION`) and **Direct Individual** (`INDIVIDUAL`) distribution (plus `BOTH`).
- **Privacy-first coordination** with no public directory of individual recipients and task-scoped masking of exact addresses and phone numbers.
- **Explainable, rules-based matching** (explicitly **not** AI) using hard eligibility checks followed by transparent 35/30/25/10 weighted scoring.
- **Warm editorial design** (§10 tokens) built for clarity, accessibility, reduced motion, and Malayalam localization readiness.
- **Strict honesty & safety guardrails** (§14, §20): no guaranteed food safety, no unverified partnership or background-check claims, no unvalidated CO₂/emissions numbers, and explicit labeling of sample/simulated data.

---

## 2. Roles & Dual Recipient Pathways

### Five Platform Roles

| Role | Description | Key Access / Boundaries |
|---|---|---|
| **Donor** (`INDIVIDUAL`, `BUSINESS`, `ORGANIZATION`) | Household, restaurant, caterer, bakery, canteen, or food-donating trust listing surplus food with storage, allergen, and pickup-window details. | Chooses allowed recipient pathway (`ORGANIZATION`, `INDIVIDUAL`, or `BOTH`). Mandatory pre-publish human confirmation checklist. Business/Organization donors submit a 14-digit FSSAI number for onboarding; Individual household donors do not. |
| **Recipient Organization** (`RECIPIENT`) | Registered shelter, orphanage, food bank, or community kitchen requesting/claiming bulk or partial surplus. | Subject to Admin verification before claiming. Can organize confirmed `DistributionBatch` handoffs to anonymized `RecipientGroup` points. |
| **Individual Recipient** (`INDIVIDUAL_RECIPIENT`) | Eligible individual or household receiving surplus directly through a private, mediated pathway. | **No public directory.** Identity, exact address, and phone remain hidden except to authorized task participants; only approximate area is exposed during discovery/matching. Requires explicit consent. |
| **Volunteer** (`VOLUNTEER`) | Helper coordinating pickup and handoff for direct individual or volunteer-assisted organization deliveries. | Subject to Admin review before accepting tasks. Sees restricted, task-scoped pickup/dropoff details only after assignment. Note: FoodBridge does **not** claim background-checked volunteers unless independently verified outside this prototype. |
| **Admin / Moderator** (`ADMIN`) | Platform reviewer overseeing organization/volunteer verification, safety reports, overrides, and audit history. | Every approve, reject, hide, suspend, override, or resolve action requires a logged reason recorded in the audit trail. |

### Dual Recipient Pathways

- **Organization Pathway (`ORGANIZATION`):** Surplus goes to verified shelters, food banks, or community kitchens that inspect handover and manage local redistribution.
- **Direct Individual Pathway (`INDIVIDUAL`):** Surplus may be routed directly to an eligible, consented individual/household without exposing them in any public listing. Exact street address and contact details remain masked until an authorized handoff/task is active.
- **Both Pathways (`BOTH`):** Donor permits either verified organizations or eligible individual recipients to be matched based on hard eligibility gates and rules-based scoring.

---

## 3. Visual Design System (§10)

FoodBridge PRD v2.0 replaces the earlier high-contrast monochrome styling with a calm, editorial, human-centered Material 3 palette.

### Core Palette Tokens

| Token Name | Hex | Role & Usage |
|---|---|---|
| **Warm Ivory** | `#F7F5EF` | Canvas, screen backgrounds, neutral surfaces |
| **Forest Green** | `#244C3A` | Primary actions, active navigation, key headers |
| **Sage** | `#A7B99E` | Supportive panels, secondary chips, calm accents |
| **Harvest** | `#E7B873` | Time-sensitive deadline highlights (used sparingly) |
| **Charcoal** | `#252923` | Primary readable text and high-contrast foregrounds |
| **Divider** | `#D9DED6` | Hairline borders, list separators, subtle dividers |

### Accessibility, Layout & Motion Guidelines
- **Dark Mode:** Harmonious accessible dark scheme derived from deep forest and charcoal hues maintaining **≥ 4.5:1** text contrast.
- **Tone:** Restrained corner radii, hairline dividers, compact list-first spacing. Avoid excessive gradients, glassmorphism, decorative card-nesting, or emoji-as-icons.
- **Targets & Semantics:** Minimum **48dp** interactive touch targets, TalkBack `contentDescription` / heading semantics, and large-font (`1.35x`) scroll tolerance without clipping.
- **Reduced Motion:** Respect system `ANIMATOR_DURATION_SCALE` and in-app reduced-motion toggle.
- **Navigation Labels:** Primary bottom navigation tabs align cleanly to **Home**, **Discover**, **Activity**, and **Profile** (Admin retains dedicated governance tabs).

---

## 4. Explainable Rules-Based Matching (§9)

> [!IMPORTANT]
> Matching in FoodBridge is **deterministic, rules-based scoring — NOT AI / machine learning.** It must never be presented to users as predictive AI or automated safety assessment.

### Stage 1 — Hard Eligibility Gates
Candidates are excluded before scoring if any hard condition fails:
1. Listing is unavailable, expired, cancelled, flagged, or has zero remaining quantity.
2. Recipient role/pathway is not permitted by the donor (`ORGANIZATION` / `INDIVIDUAL` / `BOTH`), or recipient is unverified/ineligible.
3. Dietary or food-source restrictions conflict (e.g., veg/non-veg mismatch, restricted storage compatibility).
4. Requested quantity exceeds remaining quantity (over-allocation prevented atomically).
5. Pickup or delivery is not feasible inside the donor's pickup/consume-by window.

### Stage 2 — Weighted Scoring (100%)

| Factor | Weight | Description |
|---|---:|---|
| **Pickup feasibility / distance** | **35%** | Haversine distance, service radius, and estimated transit feasibility within the pickup window |
| **Urgency** | **30%** | Time remaining until consume-by deadline (perishable items nearing expiry rank higher) |
| **Quantity / capacity fit** | **25%** | Alignment between available surplus quantity and recipient demand/carrying capacity |
| **Recipient preference** | **10%** | Dietary/food-type fit and delivery/pickup preferences |

Every match surfaces a transparent per-factor score breakdown and plain-language explanation labeled **"Rules-based matching"** (or **"Suggested match — rules-based"**).

---

## 5. Privacy, Safety & Honesty Guardrails (§14, §20)

- **No guaranteed food safety:** FoodBridge is a coordination tool, not a food safety inspector. The platform does not inspect, test, store, or certify food edibility. Mandatory human confirmation checklists apply at listing, collection, and handoff.
- **No unverified partnership or background-check claims:** Do not claim active partnerships with real NGOs, municipal bodies, or background-checked volunteers without verifiable evidence.
- **Explicit sample / simulated data labeling:** All demo accounts, listings, organizations, coordinates, and dashboard metrics in prototype/offline modes must carry visible **Sample / Simulated Data** (`[SIMULATED]`) indicators.
- **Rules-based matching ≠ AI:** Matching logic is strictly deterministic and rules-based. The optional photo-assisted listing draft helper (Gemini Vision with local fallback) assists form entry only and never certifies safety or replaces human review.
- **Accurate impact accounting & SDG framing:**
  - Impact totals count **delivered / confirmed** records only (never draft, available, expired, cancelled, or unconfirmed claims) and disclose units and estimation method (`KG_PER_MEAL`).
  - Frame relevance honestly around **SDG 2 (Zero Hunger)**, **SDG 12 (Responsible Consumption & Production)**, and **SDG 13 (Climate Action — indirect relevance only)**.
  - **No unvalidated CO₂ or emissions savings claims** may be shown in UI, API responses, or documentation.
- **Individual recipient privacy:** No public individual recipient directory exists. Exact addresses and phone numbers are masked during discovery and revealed only to authorized participants on an active claim/task.
- **Localization & naming:** Initial context uses natural Thiruvananthapuram / Kerala places and names (e.g., Palayam, Pattom, Kowdiar, Kazhakkoottam; Anjali Menon, Biju Thomas, Fr. Mathews George, Vineeth Krishnan, Nithya Rajendran). Avoid broad statewide generalizations and focus phrasing on Thiruvananthapuram / Kerala.

---

## 6. FR-01..FR-26 Traceability Matrix

Status reflects **repository baseline `main` (`c3f8d98`)** transparently per §20. Where PRD v2.0 alignment updates are actively in flight on sibling swarm branches (`backend`, `design-system`, `android-data`, `android-auth-nav`, `android-features`), they are noted explicitly rather than overstated as merged.

| ID | Requirement Summary | Status (Baseline `main`) | Evidence / Notes |
|---|---|---|---|
| **FR-01** | User registration, login, JWT auth & session restore | **Implemented** | `backend/app/api/v1/auth.py`; `AuthViewModel.kt`, `SessionManager.kt`. |
| **FR-02** | Multi-role onboarding (Donor categories, Recipient Org, Volunteer, Admin) | **Implemented** | `backend/app/api/v1/organizations.py`, `volunteer.py`; `RoleSelectionScreen`, `OrgRegistrationScreen`, `VolunteerRegistrationScreen`. `INDIVIDUAL_RECIPIENT` onboarding is **Planned / Assumed** on `main` (in flight on PRD v2.0 branches). |
| **FR-03** | Organization & volunteer verification workflow via Admin | **Implemented** | `POST /api/v1/organizations/verification`, `GET/POST /api/v1/admin/verifications/*`, `GET/POST /api/v1/admin/volunteers/*`. |
| **FR-04** | Donor surplus listing draft, optional draft-entry helper, photo upload & publish | **Implemented** | `POST /api/v1/donations/upload-photo`, `/ai-draft`, `/draft`, `/{id}/publish`. Reframing UI labels from "AI" to "Listing Draft Helper" is in flight on PRD v2.0 branches. |
| **FR-05** | Conditional FSSAI validation (`BUSINESS`/`ORGANIZATION` vs `INDIVIDUAL`) | **Implemented** | `organizations.py` enforces 14-digit FSSAI for `BUSINESS` and `ORGANIZATION` donors; `INDIVIDUAL` donors omit FSSAI. |
| **FR-06** | Editable listing details & cancellation with reason | **Implemented** (Partial) | `POST /api/v1/donations/{id}/cancel` implemented with audit trail. Full post-publish edit workflow for active listings is **Planned / Assumed**. |
| **FR-07** | Unified PRD v2.0 status lifecycle (`Draft`, `Available`, `Requested`, `Confirmed`, `Pickup in progress`, `Delivered`, `Expired`, `Cancelled`, `Flagged`) | **Partial — Baseline** | `backend/app/services/state_machine.py` currently uses a 14-state machine (`DRAFT`, `AVAILABLE`, `MATCHED`, `PARTIALLY_CLAIMED`, `CLAIMED`, `PICKUP_ASSIGNED`, `COLLECTED`, `DELIVERED`, `REJECTED`, `REASSIGNING`, `ESCALATED`, `DIVERTED`, `CANCELLED`, `EXPIRED`). Exact PRD v2.0 lifecycle mapping and `REQUESTED`/`CONFIRMED`/`PICKUP_IN_PROGRESS`/`FLAGGED` alignment are in flight on `backend` & `android-data` branches. |
| **FR-08** | Block requests on expired, cancelled, flagged, or full listings | **Implemented** (Partial) | Backend `claims.py` and `rescue_engine.py` block expired, zero-remaining, and ineligible claims (HTTP 400/409). Dedicated `FLAGGED` lifecycle blocking & client-side helper alignment in flight on PRD v2.0 branches. |
| **FR-09** | Discovery feed with list-first view, filters (food type, deadline, pathway) & optional map view | **Partial — Baseline** | List + `osmdroid` map toggle and basic search/filters exist in `RecipientScreens.kt`. Pathway filter chip and calm list-first PRD v2.0 refresh in flight on `android-features`. |
| **FR-10** | Dual recipient pathway selector on donations (`ORGANIZATION`, `INDIVIDUAL`, `BOTH`) | **Planned / Assumed** | Not yet in baseline `main` (`c3f8d98`). Being added on `backend`, `android-data`, and `android-features` PRD v2.0 branches. |
| **FR-11** | Individual Recipient profile (`eligibility_status`, `approximate_area`, `delivery_preferences`, `consent_accepted`) | **Planned / Assumed** | Not yet in baseline `main`. Being added on `backend`, `android-data`, and `android-auth-nav` PRD v2.0 branches (subject to §19 Open Decision on verification method). |
| **FR-12** | Atomic partial allocation & over-allocation/conflict prevention (`claimed <= total`) | **Implemented** | `backend/app/api/v1/claims.py`, `distributions.py` (mutex + row locking, HTTP 409 Conflict). Verified by `test_concurrency_claims.py`. |
| **FR-13** | Privacy masking & no public individual directory (task-scoped contact/address access) | **Partial — Baseline** | Baseline masks unclaimed `INDIVIDUAL` donor coordinates (~500m rounding) and street addresses; `RecipientGroup` stores no individual PII. Extending full masking & restricted-access rules to `IndividualRecipientProfile` is in flight on PRD v2.0 branches. |
| **FR-14** | Dual-channel volunteer coordination (`DIRECT_VOLUNTEER` and `VOLUNTEER_ASSISTED_NGO`) | **Implemented** | `backend/app/api/v1/volunteer.py`, `distributions.py`, `VolunteerViewModel.kt`, `VolunteerScreens.kt`. |
| **FR-15** | Explainable rules-based matching (hard checks + 35/30/25/10 weights, labeled NOT AI) | **Partial — Baseline** | `backend/app/services/rescue_engine.py` implements deterministic hard filters, weighted scoring, and plain-language explanations. Aligning weights explicitly to **35/30/25/10** and adding client-side `ExplainableMatcher.kt` are in flight on `backend` & `android-data` branches. |
| **FR-16** | Timestamped status/activity timeline & audit traceability | **Implemented** | `DonationTraceability` (`GET /api/v1/donations/{id}/traceability`) and `AuditLog`. Dedicated `StatusEvent` / `AdminAction` PRD v2.0 alignment in flight on `backend`. |
| **FR-17** | In-app notifications hub & persistence | **Implemented** (In-App) | `NotificationRecord` in `notifications.py` with read/read-all endpoints. Real push notifications (FCM/SMS) are **Planned / Assumed** (see §19). |
| **FR-18** | Offline read-only caching & honest demo/offline separation | **Implemented** | Room v2 `FoodBridgeDatabase` caches donations & tasks for offline reads; live mutations require backend connectivity or explicit demo mode. |
| **FR-19** | Handoff confirmation (recipient or trusted verifier) with inspection checklist | **Partial — Baseline** | `POST /api/v1/claims/{id}/verify-handover` and `DistributionBatch` confirmation exist for org/volunteer handoffs. Explicit trusted-verifier option for individual handoffs is in flight on PRD v2.0 branches. |
| **FR-20** | Failed delivery escalation & reassignment workflow | **Partial — Baseline** | State machine includes `REASSIGNING` / `ESCALATED` / `DIVERTED`. End-to-end failed-delivery escalation/reassignment API & Volunteer UI flow are in flight on `backend` & `android-features`. |
| **FR-21** | Mandatory pre-publish human safety checklist & non-certification disclaimer | **Implemented** | `human_listing_confirmed` enforced on backend publish and `ConfirmDraftScreen`; food-source checks for homemade/packaged items. |
| **FR-22** | Safety concern reporting & flag creation | **Implemented** | `POST /api/v1/donations/{id}/report` creates `SafetyFlag` and removes flagged items from active matching. |
| **FR-23** | Admin safety/report moderation queue & governance dashboard | **Implemented** | `GET /api/v1/admin/safety-flags`, `POST /api/v1/admin/safety-flags/{id}/resolve`, `GET /api/v1/admin/channels/summary`, `AdminScreens.kt`. |
| **FR-24** | Logged reason required for Admin actions (approve/reject/hide/suspend/resolve/override) | **Implemented** (Partial) | Reviewer notes/reasons logged in `AuditLog` for baseline flows. Ensuring logged reasons across every hide/suspend/resolve action is in flight on `backend` & `android-features`. |
| **FR-25** | Impact dashboard counting **delivered/confirmed** records only with units & method note | **Implemented** | `backend/app/api/v1/impact.py` excludes unconfirmed claims and reports `configured_kg_per_meal`. Aligning UI copy to remove any unvalidated CO₂ references and highlight SDG 2 / SDG 12 / indirect SDG 13 is in flight on PRD v2.0 branches. |
| **FR-26** | Prominent **Sample / Simulated Data** labeling & localization readiness | **Partial — Baseline** | Baseline marks `[SIMULATED]` in backend impact/notifications and `strings.xml`. Adding `SimulatedDataNotice` across UI surfaces, `values-ml/strings.xml` Malayalam starter strings, and refreshing `seed_kerala_demo.py` to Thiruvananthapuram are in flight on PRD v2.0 branches. Full Malayalam review is **Planned / Assumed**. |

### Beyond FR-26 — Other Planned / Assumed Capabilities
- **BLE temperature probe integration:** Planned / Assumed (manual temperature entry today).
- **Live routing / traffic ETA API:** Planned / Assumed (baseline uses urban transit heuristic).
- **Full external background checks & real NGO verification integrations:** Planned / Assumed (prototype uses manual Admin review only).
- **Offline mutation sync queue:** Planned / Assumed (atomic claims require live server connectivity).

---

## 7. Open Decisions (§19)

| # | Decision Area | Question to Resolve | Current Prototype Assumption | Status |
|---|---|---|---|---|
| **OD-1** | Individual verification method | How should `INDIVIDUAL_RECIPIENT` eligibility be verified without creating stigma, friction, or excessive PII storage? (e.g., partner/trusted-verifier referral, lightweight OTP + local review, ward/community desk) | Private profile with `eligibility_status`, `approximate_area`, and explicit consent; no public directory. | **Open** |
| **OD-2** | Local handling rules | Which specific Thiruvananthapuram / Kerala food-handling windows, storage rules, and statutory disclosures (FSSAI / IFSA) apply to household vs. commercial surplus and direct individual handoffs? | Platform notices clearly distinguish onboarding rules from statutory law; human checklists required; no safety guarantees. | **Open** |
| **OD-3** | Map scope | Should maps stay strictly lightweight (`osmdroid` + privacy circles + external `geo:` handoff) or remain list-first with optional map toggle only for active pickups? | List-first discovery with optional `osmdroid` map toggle and ~500m privacy radius for masked listings. | **Open** |
| **OD-4** | Push vs. in-app notifications | Should urgent deadline/handoff alerts rely solely on in-app DB notifications for the prototype, or integrate push (FCM) / SMS gateway for live pilots? | Persisted in-app notifications with `[SIMULATED]` sandbox badges; no live SMS/FCM delivery yet. | **Open** |
| **OD-5** | Free-tier hosting constraints | How should cold starts, ephemeral uploads, and DB quotas on free-tier hosting (`render.yaml` Docker free plan + Supabase `ap-south-1`) be handled during demos and pilots? | Render free web service (`region: singapore`, `/health` check) + PostgreSQL/Supabase option + local SQLite fallback; offline demo mode available. | **Open** |
| **OD-6** | Malayalam localization timeline | When should full native-speaker Malayalam (`values-ml/strings.xml`) translation, typography QA, and `1.35x` font-scale review be completed across all screens and backend messages? | English complete; Malayalam starter strings for core nav, statuses, pathways, and key labels scheduled first, full coverage pending review. | **Open** |
