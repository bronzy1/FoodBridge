from datetime import datetime, timedelta, timezone
import os
import tempfile
from pathlib import Path
import pytest
from httpx import AsyncClient, ASGITransport
from sqlalchemy import select, update
from sqlalchemy.ext.asyncio import create_async_engine, async_sessionmaker, AsyncSession

from backend.app.main import app
from backend.app.core.database import Base, engine, AsyncSessionLocal
from backend.app.models.entities import Donation, Organization, RecipientProfile, IndividualRecipientProfile, User


async def _promote_to_admin(user_id: str) -> None:
    async with AsyncSessionLocal() as session:
        await session.execute(update(User).where(User.id == user_id).values(role="ADMIN"))
        await session.commit()
from backend.app.services.rescue_engine import RescuePriorityEngine


def _make_org_candidate(org_id="org-1", name="Karunalayam Trust, Pattom", lat=8.5241, lon=76.9366, verified=True):
    org = Organization(
        id=org_id,
        owner_user_id="u-org",
        name=name,
        org_type="SHELTER",
        role_type="RECIPIENT",
        address_line1="Pattom",
        city="Thiruvananthapuram",
        state="Kerala",
        pincode="695004",
        latitude=lat,
        longitude=lon,
        contact_phone="+919847022222",
        verification_status="VERIFIED" if verified else "PENDING",
    )
    prof = RecipientProfile(
        id=f"rp-{org_id}",
        organization_id=org_id,
        daily_expected_demand_meals=100,
        daily_meals_received_today=20,
        max_storage_capacity_kg=120.0,
        current_storage_utilized_kg=10.0,
        has_cold_storage=True,
        has_deep_freeze=True,
        accepts_non_veg=True,
        service_radius_km=15.0,
        forbidden_allergens=[],
    )
    return org, prof


def _make_individual_candidate(user_id="ind-u1", area="Kazhakkoottam, Thiruvananthapuram", lat=8.5686, lon=76.8731, verified=True, consent=True):
    user = User(
        id=user_id,
        phone_number="+919847099111",
        password_hash="x",
        full_name="Meenu Suresh",
        role="INDIVIDUAL_RECIPIENT",
    )
    prof = IndividualRecipientProfile(
        id=f"irp-{user_id}",
        user_id=user_id,
        eligibility_status="VERIFIED" if verified else "PENDING",
        approximate_area=area,
        exact_address_private="Private Lane 12",
        contact_phone_private="+919847099111",
        preferred_latitude=lat,
        preferred_longitude=lon,
        service_radius_km=15.0,
        delivery_preferences={"veg_only": True, "pickup_or_delivery": "DELIVERY_PREFERRED", "max_portions": 4},
        consent_accepted=consent,
    )
    return user, prof


def _make_donation(allowed_pathways="BOTH", state="AVAILABLE", consume_hours=3.0, safety_flags=0, qty=20.0, veg="VEG"):
    now = datetime.now(timezone.utc)
    return Donation(
        id="don-v2",
        created_by_user_id="donor-u1",
        donor_type="DONOR",
        donor_category="BUSINESS",
        title="Vegetable Meals",
        food_category="COOKED_MEALS",
        veg_non_veg=veg,
        total_quantity=qty,
        available_quantity=qty,
        claimed_quantity=0.0,
        unit="PORTIONS",
        estimated_portions=int(qty),
        preparation_timestamp=now - timedelta(hours=1),
        consume_by_timestamp=now + timedelta(hours=consume_hours),
        pickup_start_timestamp=now,
        pickup_end_timestamp=now + timedelta(hours=2),
        storage_condition_declared="AMBIENT",
        allergens_declared=[],
        pickup_address="Palayam, Thiruvananthapuram",
        latitude=8.5060,
        longitude=76.9569,
        donor_dropoff_possible=True,
        allowed_pathways=allowed_pathways,
        state=state,
        safety_flag_count=safety_flags,
        human_listing_confirmed=True,
    )


def test_matching_engine_hard_gates_and_deterministic_weights():
    org, org_prof = _make_org_candidate()
    ind_user, ind_prof = _make_individual_candidate()

    # Pathway restriction gates
    ind_only = _make_donation(allowed_pathways="INDIVIDUAL")
    org_res = RescuePriorityEngine.evaluate_candidate(ind_only, org, org_prof)
    assert not org_res.hard_filter_passed
    assert org_res.rejection_reason == "PATHWAY_NOT_ALLOWED"
    ind_res = RescuePriorityEngine.evaluate_individual_candidate(ind_only, ind_user, ind_prof)
    assert ind_res.hard_filter_passed
    assert ind_res.method_label == "Rules-based matching"
    assert ind_res.is_ai is False
    assert ind_res.weights == {
        "pickup_feasibility_distance": 0.35,
        "urgency": 0.30,
        "quantity_capacity_fit": 0.25,
        "recipient_preference": 0.10,
    }
    assert len(ind_res.reasons) == 4

    org_only = _make_donation(allowed_pathways="ORGANIZATION")
    ind_blocked = RescuePriorityEngine.evaluate_individual_candidate(org_only, ind_user, ind_prof)
    assert not ind_blocked.hard_filter_passed
    assert ind_blocked.rejection_reason == "PATHWAY_NOT_ALLOWED"

    # Cancelled / Flagged / Expired blocked
    for bad_state in ("CANCELLED", "EXPIRED", "FLAGGED", "DRAFT", "DELIVERED"):
        bad_don = _make_donation(state=bad_state)
        assert not RescuePriorityEngine.evaluate_candidate(bad_don, org, org_prof).hard_filter_passed
        assert not RescuePriorityEngine.evaluate_individual_candidate(bad_don, ind_user, ind_prof).hard_filter_passed

    # Non-veg blocked for veg-only individual recipient
    non_veg_don = _make_donation(veg="NON_VEG")
    assert RescuePriorityEngine.evaluate_individual_candidate(non_veg_don, ind_user, ind_prof).rejection_reason == "DIETARY_MISMATCH_NON_VEG"

    # Consent required
    u_noconsent, p_noconsent = _make_individual_candidate(consent=False)
    assert RescuePriorityEngine.evaluate_individual_candidate(_make_donation(), u_noconsent, p_noconsent).rejection_reason == "CONSENT_NOT_ACCEPTED"

    # Determinism check (same inputs => exact same score)
    now = datetime.now(timezone.utc)
    d = _make_donation()
    s1 = RescuePriorityEngine.evaluate_candidate(d, org, org_prof, current_time=now)
    s2 = RescuePriorityEngine.evaluate_candidate(d, org, org_prof, current_time=now)
    assert s1.score == s2.score
    assert s1.factors == s2.factors
    assert "AI" not in s1.method_label


@pytest.mark.asyncio
async def test_dual_pathways_privacy_escalation_trusted_verifier_and_honest_impact():
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.drop_all)
        await conn.run_sync(Base.metadata.create_all)

    now = datetime.now(timezone.utc)
    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as client:
        # Health & root honesty check
        h = (await client.get("/health")).json()
        assert h["city"] == "Thiruvananthapuram"
        assert h["matching_method"] == "Rules-based matching"
        r = (await client.get("/")).json()
        assert "not AI" in r["matching_method"]

        # Register user, then promote in the database (public ADMIN registration is blocked).
        admin = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847900000",
            "password": "password123",
            "full_name": "Nithya Rajendran",
            "role": "DONOR",
        })
        await _promote_to_admin(admin.json()["user_id"])
        admin_h = {"Authorization": f"Bearer {admin.json()['access_token']}"}

        # Register Donor (Anjali Menon — Azad Hotel & Bakery, Palayam)
        donor = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847900001",
            "password": "password123",
            "full_name": "Anjali Menon",
            "role": "DONOR",
        })
        donor_h = {"Authorization": f"Bearer {donor.json()['access_token']}"}
        await client.post("/api/v1/organizations/", headers=donor_h, json={
            "name": "Azad Hotel & Bakery, Palayam",
            "org_type": "RESTAURANT",
            "role_type": "DONOR",
            "fssai_license_number": "11322007000123",
            "address_line1": "University Road, Palayam",
            "city": "Thiruvananthapuram",
            "state": "Kerala",
            "pincode": "695034",
            "latitude": 8.5060,
            "longitude": 76.9569,
            "contact_phone": "+919847900001",
        })

        # Register Org Recipient (Fr. Mathews George — Karunalayam Trust, Pattom)
        rec = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847900002",
            "password": "password123",
            "full_name": "Fr. Mathews George",
            "role": "RECIPIENT",
        })
        rec_h = {"Authorization": f"Bearer {rec.json()['access_token']}"}
        await client.post("/api/v1/organizations/", headers=rec_h, json={
            "name": "Karunalayam Trust, Pattom",
            "org_type": "SHELTER",
            "role_type": "RECIPIENT",
            "address_line1": "Pattom",
            "city": "Thiruvananthapuram",
            "state": "Kerala",
            "pincode": "695004",
            "latitude": 8.5241,
            "longitude": 76.9366,
            "contact_phone": "+919847900002",
        })
        await client.post("/api/v1/organizations/verification", headers=rec_h, json={
            "document_type": "DARPAN_CERT",
            "document_url": "https://storage.foodbridge.in/karunalayam.pdf",
        })
        vq = (await client.get("/api/v1/admin/verifications/queue", headers=admin_h)).json()
        await client.post(
            f"/api/v1/admin/verifications/{vq[0]['verification_id']}/review",
            headers=admin_h,
            json={"approved": True, "reviewer_notes": "Verified sample org"},
        )

        # Register Individual Recipient (Meenu Suresh — private, NO public directory!)
        ind_rec = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847900003",
            "password": "password123",
            "full_name": "Meenu Suresh",
            "role": "INDIVIDUAL_RECIPIENT",
        })
        ind_h = {"Authorization": f"Bearer {ind_rec.json()['access_token']}"}

        # Public directory MUST be forbidden (FR-13)
        assert (await client.get("/api/v1/individual-recipients/", headers=rec_h)).status_code == 403
        assert (await client.get("/api/v1/individual-recipients/directory", headers=donor_h)).status_code == 403

        # Consent required on onboarding
        bad_prof = await client.post("/api/v1/individual-recipients/profile", headers=ind_h, json={
            "approximate_area": "Kazhakkoottam, Thiruvananthapuram",
            "exact_address_private": "Secret Lane 99",
            "consent_accepted": False,
        })
        assert bad_prof.status_code == 400

        good_prof = await client.post("/api/v1/individual-recipients/profile", headers=ind_h, json={
            "approximate_area": "Kazhakkoottam, Thiruvananthapuram",
            "exact_address_private": "Secret Lane 99, Kazhakkoottam",
            "contact_phone_private": "+919847900003",
            "preferred_latitude": 8.5686,
            "preferred_longitude": 76.8731,
            "service_radius_km": 15.0,
            "delivery_preferences": {"veg_only": True, "max_portions": 4, "pickup_or_delivery": "DELIVERY_PREFERRED"},
            "consent_accepted": True,
        })
        assert good_prof.status_code == 201
        profile_id = good_prof.json()["id"]

        # Unrelated user cannot view private individual recipient profile (FR-13)
        assert (await client.get(f"/api/v1/individual-recipients/profile/{profile_id}", headers=rec_h)).status_code == 403
        assert (await client.get(f"/api/v1/individual-recipients/profile/{profile_id}", headers=donor_h)).status_code == 403

        # Admin approves individual recipient with logged reason
        q = (await client.get("/api/v1/admin/individual-recipients/queue", headers=admin_h)).json()
        assert len(q) == 1
        assert "exact_address_private" not in q[0]
        rev = await client.post(
            f"/api/v1/admin/individual-recipients/{profile_id}/review",
            headers=admin_h,
            json={"approved": True, "reason": "Verified via mediated intake (demo)"},
        )
        assert rev.status_code == 200
        assert rev.json()["eligibility_status"] == "VERIFIED"

        # Donor publishes INDIVIDUAL-only listing
        ind_don = (await client.post("/api/v1/donations/draft", headers=donor_h, json={
            "title": "Whole Wheat Bun Packs",
            "food_category": "BAKERY_AND_BREAD",
            "veg_non_veg": "VEG",
            "total_quantity": 10.0,
            "unit": "PORTIONS",
            "estimated_portions": 10,
            "preparation_timestamp": now.isoformat(),
            "consume_by_timestamp": (now + timedelta(hours=6)).isoformat(),
            "pickup_start_timestamp": now.isoformat(),
            "pickup_end_timestamp": (now + timedelta(hours=4)).isoformat(),
            "storage_condition_declared": "AMBIENT",
            "pickup_address": "Azad Hotel & Bakery, Palayam, Thiruvananthapuram",
            "latitude": 8.5060,
            "longitude": 76.9569,
            "allowed_pathways": "INDIVIDUAL",
            "donor_dropoff_possible": True,
        })).json()
        ind_don_id = ind_don["id"]
        assert ind_don["allowed_pathways"] == "INDIVIDUAL"
        assert ind_don["prd_status"] == "DRAFT"

        await client.post(
            f"/api/v1/donations/{ind_don_id}/publish",
            headers=donor_h,
            json={"human_confirmed": True, "safety_checklist_passed": True},
        )

        # Org recipient CANNOT claim INDIVIDUAL-only listing (403)
        blocked_org = await client.post(f"/api/v1/claims/donations/{ind_don_id}/claim", headers=rec_h, json={
            "claimed_quantity": 2.0,
            "claimed_portions": 2,
        })
        assert blocked_org.status_code == 403

        # Individual recipient sees rules-based offer and requests 4 portions
        ind_offers = (await client.get("/api/v1/individual-recipients/offers", headers=ind_h)).json()
        assert len(ind_offers) == 1
        assert ind_offers[0]["method_label"] == "Rules-based matching"
        assert ind_offers[0]["is_ai"] is False
        assert ind_offers[0]["effective_weights"]["pickup_feasibility_distance"] == 0.35

        ind_claim = await client.post(
            f"/api/v1/individual-recipients/donations/{ind_don_id}/request",
            headers=ind_h,
            json={"claimed_quantity": 4.0, "claimed_portions": 4, "notes": "Evening pickup preferred"},
        )
        assert ind_claim.status_code == 201
        ind_claim_id = ind_claim.json()["id"]
        assert ind_claim.json()["recipient_pathway"] == "INDIVIDUAL"
        assert ind_claim.json()["prd_status"] == "REQUESTED"

        # Trusted verifier confirms handover (FR-19)
        handover = await client.post(f"/api/v1/claims/{ind_claim_id}/verify-handover", headers=admin_h, json={
            "accepted": True,
            "recipient_signature_name": "Nithya Rajendran (Trusted Verifier)",
            "verifier_role": "TRUSTED_VERIFIER",
        })
        assert handover.status_code == 200
        assert handover.json()["verifier_role"] == "TRUSTED_VERIFIER"
        assert handover.json()["prd_status"] == "DELIVERED"

        # Admin flags remaining 6 portions -> blocked from requests (FR-08)
        flag_res = await client.post(f"/api/v1/admin/donations/{ind_don_id}/flag", headers=admin_h, json={
            "reason": "Packaging inspection required",
            "flag_type": "PACKAGING_CHECK",
            "severity": "HIGH",
        })
        assert flag_res.status_code == 200
        assert flag_res.json()["state"] == "FLAGGED"

        blocked_flagged = await client.post(
            f"/api/v1/individual-recipients/donations/{ind_don_id}/request",
            headers=ind_h,
            json={"claimed_quantity": 2.0, "claimed_portions": 2},
        )
        assert blocked_flagged.status_code == 409

        # Volunteer failed-delivery escalation & reassignment (FR-20)
        vol = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847900004",
            "password": "password123",
            "full_name": "Biju Thomas",
            "role": "VOLUNTEER",
        })
        vol_h = {"Authorization": f"Bearer {vol.json()['access_token']}"}
        vp = (await client.post("/api/v1/volunteers/profile", headers=vol_h, json={
            "vehicle_type": "TWO_WHEELER",
            "max_carrying_capacity_kg": 25.0,
            "service_radius_km": 15.0,
            "id_document_type": "DRIVING_LICENSE",
            "id_document_url": "https://storage.foodbridge.in/biju-dl.pdf",
        })).json()
        await client.post(
            f"/api/v1/admin/volunteers/{vp['id']}/review",
            headers=admin_h,
            json={"approved": True, "reviewer_notes": "Verified demo volunteer"},
        )

        both_don = (await client.post("/api/v1/donations/draft", headers=donor_h, json={
            "title": "Appam & Veg Stew",
            "food_category": "COOKED_MEALS",
            "veg_non_veg": "VEG",
            "total_quantity": 10.0,
            "unit": "PORTIONS",
            "estimated_portions": 10,
            "preparation_timestamp": now.isoformat(),
            "consume_by_timestamp": (now + timedelta(hours=5)).isoformat(),
            "pickup_start_timestamp": now.isoformat(),
            "pickup_end_timestamp": (now + timedelta(hours=3)).isoformat(),
            "storage_condition_declared": "AMBIENT",
            "pickup_address": "Palayam, Thiruvananthapuram",
            "latitude": 8.5060,
            "longitude": 76.9569,
            "allowed_pathways": "BOTH",
        })).json()
        await client.post(
            f"/api/v1/donations/{both_don['id']}/publish",
            headers=donor_h,
            json={"human_confirmed": True, "safety_checklist_passed": True},
        )
        vc = (await client.post(
            f"/api/v1/distributions/volunteer-claim/{both_don['id']}",
            headers=vol_h,
            json={"claimed_quantity": 6.0, "claimed_portions": 6},
        )).json()
        tasks = (await client.get("/api/v1/volunteers/tasks", headers=vol_h)).json()
        task_id = tasks[0]["task_id"]

        fail_res = await client.post(f"/api/v1/volunteers/tasks/{task_id}/report-failed", headers=vol_h, json={
            "reason": "Heavy rain blocked pickup lane; returning task to pool",
            "reassign_to_pool": True,
            "escalate_to_admin": True,
        })
        assert fail_res.status_code == 200
        assert fail_res.json()["status"] == "AVAILABLE"
        assert fail_res.json()["escalation_status"] == "ESCALATED"
        assert fail_res.json()["reassigned_count"] == 1

        # Audit trails recorded with reasons (FR-24)
        events = (await client.get("/api/v1/admin/status-events", headers=admin_h)).json()
        actions = (await client.get("/api/v1/admin/actions", headers=admin_h)).json()
        assert len(events) >= 3
        assert any(a["action_type"] == "DELIVERY_FAILURE_ESCALATED" for a in actions)
        assert any(a["action_type"] == "FLAG_DONATION" for a in actions)
        assert any(a["action_type"] == "REVIEW_INDIVIDUAL_RECIPIENT" for a in actions)

        # Impact honesty guardrails: ONLY the 4 delivered portions count (6 failed/unconfirmed excluded!)
        imp = (await client.get("/api/v1/impact/metrics", headers=admin_h)).json()
        assert imp["delivered_records_only"] is True
        assert imp["co2_claims_included"] is False
        assert imp["estimated_meals_rescued"] == 4
        assert imp["individual_confirmed_kg"] == 1.6
        assert "SDG_2" in imp["sdg_alignment"]
        assert "SDG_12" in imp["sdg_alignment"]
        assert "indirect" in imp["sdg_alignment"]["SDG_13"].lower()


@pytest.mark.asyncio
async def test_donor_edit_confirm_claim_and_cancel_notifications():
    from backend.app.services.notifications import NotificationHub

    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.drop_all)
        await conn.run_sync(Base.metadata.create_all)

    now = datetime.now(timezone.utc)
    NotificationHub._notifications_log.clear()
    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as client:
        donor = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847910001",
            "password": "password123",
            "full_name": "Anjali Menon",
            "role": "DONOR",
        })
        donor_h = {"Authorization": f"Bearer {donor.json()['access_token']}"}
        await client.post("/api/v1/organizations/", headers=donor_h, json={
            "name": "Azad Bakery Palayam",
            "org_type": "RESTAURANT",
            "role_type": "DONOR",
            "fssai_license_number": "11324007000199",
            "address_line1": "University Road, Palayam",
            "city": "Thiruvananthapuram",
            "state": "Kerala",
            "pincode": "695034",
            "latitude": 8.5060,
            "longitude": 76.9569,
            "contact_phone": "+919847910001",
        })

        admin = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847910002",
            "password": "password123",
            "full_name": "Admin Reviewer",
            "role": "DONOR",
        })
        await _promote_to_admin(admin.json()["user_id"])
        admin_h = {"Authorization": f"Bearer {admin.json()['access_token']}"}

        ind = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847910003",
            "password": "password123",
            "full_name": "Meenu Suresh",
            "role": "INDIVIDUAL_RECIPIENT",
        })
        ind_h = {"Authorization": f"Bearer {ind.json()['access_token']}"}
        prof = (await client.post("/api/v1/individual-recipients/profile", headers=ind_h, json={
            "approximate_area": "Kowdiar, Thiruvananthapuram",
            "preferred_latitude": 8.5241,
            "preferred_longitude": 76.9602,
            "consent_accepted": True,
        })).json()
        await client.post(
            f"/api/v1/admin/individual-recipients/{prof['id']}/review",
            headers=admin_h,
            json={"approved": True, "reason": "Verified for FR-06/FR-09 test"},
        )

        don = (await client.post("/api/v1/donations/draft", headers=donor_h, json={
            "title": "Idiyappam & Kadala Packs",
            "food_category": "COOKED_MEALS",
            "veg_non_veg": "VEG",
            "total_quantity": 8.0,
            "unit": "PORTIONS",
            "estimated_portions": 8,
            "preparation_timestamp": now.isoformat(),
            "consume_by_timestamp": (now + timedelta(hours=5)).isoformat(),
            "pickup_start_timestamp": now.isoformat(),
            "pickup_end_timestamp": (now + timedelta(hours=3)).isoformat(),
            "storage_condition_declared": "AMBIENT",
            "pickup_address": "Palayam, Thiruvananthapuram",
            "latitude": 8.5060,
            "longitude": 76.9569,
            "allowed_pathways": "INDIVIDUAL",
        })).json()
        await client.post(
            f"/api/v1/donations/{don['id']}/publish",
            headers=donor_h,
            json={"human_confirmed": True, "safety_checklist_passed": True},
        )

        claim = (await client.post(
            f"/api/v1/individual-recipients/donations/{don['id']}/request",
            headers=ind_h,
            json={"claimed_quantity": 3.0, "claimed_portions": 3},
        )).json()
        assert claim["claim_status"] == "REQUESTED"

        # Donor confirms request -> CONFIRMED
        confirmed = await client.post(f"/api/v1/claims/{claim['id']}/confirm", headers=donor_h)
        assert confirmed.status_code == 200
        assert confirmed.json()["claim_status"] == "CONFIRMED"

        # Donor edits listing (FR-06/FR-09) -> notifies affected recipient (in-memory + DB inbox)
        NotificationHub._notifications_log.clear()
        edited = await client.patch(f"/api/v1/donations/{don['id']}", headers=donor_h, json={
            "title": "Idiyappam & Kadala Curry Packs (Updated)",
            "additional_notes": "Pickup moved to side counter",
            "edit_reason": "Clarified pickup desk",
        })
        assert edited.status_code == 200
        assert edited.json()["title"] == "Idiyappam & Kadala Curry Packs (Updated)"
        assert any(
            n.get("recipient_phone") == "+919847910003" and n.get("category") == "DONATION_UPDATED"
            for n in NotificationHub._notifications_log
        )

        # Donor cancels listing (FR-09) -> notifies affected recipient
        NotificationHub._notifications_log.clear()
        cancelled = await client.post(f"/api/v1/donations/{don['id']}/cancel", headers=donor_h, json={
            "reason": "Container damaged before dispatch",
        })
        assert cancelled.status_code == 200
        assert cancelled.json()["state"] == "CANCELLED"
        assert any(
            n.get("recipient_phone") == "+919847910003" and n.get("category") == "DONATION_CANCELLED"
            for n in NotificationHub._notifications_log
        )

        inbox = (await client.get("/api/v1/notifications/", headers=ind_h)).json()
        categories = {item["category"] for item in inbox}
        assert {"CLAIM_CONFIRMED", "DONATION_UPDATED", "DONATION_CANCELLED"}.issubset(categories)


@pytest.mark.asyncio
async def test_thiruvananthapuram_seed_script_runs_cleanly():
    import backend.seed.seed_kerala_demo as seed_mod
    from backend.app.core import database as db_mod

    with tempfile.TemporaryDirectory() as tmpdir:
        db_url = f"sqlite+aiosqlite:///{(Path(tmpdir) / 'seed_test.db').as_posix()}"
        temp_engine = create_async_engine(db_url, echo=False, future=True)
        temp_session = async_sessionmaker(bind=temp_engine, class_=AsyncSession, expire_on_commit=False)

        orig_engine = seed_mod.engine
        orig_session = seed_mod.AsyncSessionLocal
        seed_mod.engine = temp_engine
        seed_mod.AsyncSessionLocal = temp_session
        try:
            await seed_mod.run_kerala_demo()
            async with temp_session() as db:
                orgs = (await db.execute(select(Organization))).scalars().all()
                assert all(o.city == "Thiruvananthapuram" for o in orgs)
                donations = (await db.execute(select(Donation))).scalars().all()
                assert len(donations) >= 4
                assert all(d.is_simulated is True for d in donations)
                pathways = {d.allowed_pathways for d in donations}
                assert {"ORGANIZATION", "INDIVIDUAL", "BOTH"}.issubset(pathways)
                ind_profiles = (await db.execute(select(IndividualRecipientProfile))).scalars().all()
                assert len(ind_profiles) == 1
                assert "Kazhakkoottam" in ind_profiles[0].approximate_area
        finally:
            seed_mod.engine = orig_engine
            seed_mod.AsyncSessionLocal = orig_session
            await temp_engine.dispose()
