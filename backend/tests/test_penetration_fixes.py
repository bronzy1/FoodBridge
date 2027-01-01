from datetime import datetime, timedelta, timezone
import os

import pytest
from httpx import AsyncClient, ASGITransport
from sqlalchemy import select, update

from backend.app.main import app
from backend.app.core.database import engine, Base, AsyncSessionLocal
from backend.app.core.rate_limit import RATE_LIMITER
from backend.app.models.entities import (
    Organization,
    SafetyFlag,
    User,
    VolunteerProfile,
)


async def _reset_db() -> None:
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.drop_all)
        await conn.run_sync(Base.metadata.create_all)


async def _promote_to_admin(user_id: str) -> None:
    async with AsyncSessionLocal() as session:
        await session.execute(update(User).where(User.id == user_id).values(role="ADMIN"))
        await session.commit()


def _draft_payload(title="Security Probe Meal", pathway="BOTH"):
    now = datetime.now(timezone.utc)
    return {
        "title": title,
        "food_category": "COOKED_MEALS",
        "food_source_type": "HOMEMADE",
        "veg_non_veg": "VEG",
        "total_quantity": 8.0,
        "unit": "PORTIONS",
        "estimated_portions": 8,
        "preparation_timestamp": (now - timedelta(hours=1)).isoformat(),
        "consume_by_timestamp": (now + timedelta(hours=5)).isoformat(),
        "pickup_start_timestamp": now.isoformat(),
        "pickup_end_timestamp": (now + timedelta(hours=3)).isoformat(),
        "storage_condition_declared": "AMBIENT",
        "allowed_pathways": pathway,
        "allergens_declared": [],
        "pickup_address": "14 Private Lane, Thiruvananthapuram",
        "latitude": 8.5060,
        "longitude": 76.9569,
    }


@pytest.mark.asyncio
async def test_non_public_state_filter_is_blocked_for_non_owners():
    await _reset_db()
    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as client:
        owner = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847700001",
            "password": "password123",
            "full_name": "Draft Owner",
            "role": "INDIVIDUAL",
        })
        owner_h = {"Authorization": f"Bearer {owner.json()['access_token']}"}

        volunteer = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847700002",
            "password": "password123",
            "full_name": "Curious Volunteer",
            "role": "VOLUNTEER",
        })
        vol_h = {"Authorization": f"Bearer {volunteer.json()['access_token']}"}

        recipient = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847700003",
            "password": "password123",
            "full_name": "Curious Recipient",
            "role": "RECIPIENT",
        })
        rec_h = {"Authorization": f"Bearer {recipient.json()['access_token']}"}

        draft = await client.post("/api/v1/donations/draft", headers=owner_h, json=_draft_payload())
        assert draft.status_code == 201
        donation_id = draft.json()["id"]

        for state in ("DRAFT", "CANCELLED", "FLAGGED", "EXPIRED"):
            assert (await client.get(f"/api/v1/donations/?state={state}", headers=vol_h)).status_code == 403
            assert (await client.get(f"/api/v1/donations/?state={state}", headers=rec_h)).status_code == 403

        # Admin may still inspect every state.
        await _promote_to_admin(owner.json()["user_id"])
        # Owner is now an admin token still valid; check admin can list DRAFT.
        assert (await client.get("/api/v1/donations/?state=DRAFT", headers=owner_h)).status_code == 200

        # Publish and admin-flag the listing; non-owners still cannot see it.
        await client.post(
            f"/api/v1/donations/{donation_id}/publish",
            headers=owner_h,
            json={"human_confirmed": True, "safety_checklist_passed": True},
        )
        flagged = await client.post(
            f"/api/v1/admin/donations/{donation_id}/flag",
            headers=owner_h,
            json={"reason": "Manual moderation check", "flag_type": "ADMIN_REVIEW", "severity": "HIGH"},
        )
        assert flagged.status_code == 200
        assert (await client.get(f"/api/v1/donations/{donation_id}", headers=vol_h)).status_code == 403
        assert (await client.get("/api/v1/donations/?state=FLAGGED", headers=vol_h)).status_code == 403


@pytest.mark.asyncio
async def test_safety_report_requires_published_and_blocks_duplicates():
    await _reset_db()
    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as client:
        donor = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847710001",
            "password": "password123",
            "full_name": "Household Donor",
            "role": "INDIVIDUAL",
        })
        donor_h = {"Authorization": f"Bearer {donor.json()['access_token']}"}

        reporter = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847710002",
            "password": "password123",
            "full_name": "Reporter",
            "role": "VOLUNTEER",
        })
        rep_h = {"Authorization": f"Bearer {reporter.json()['access_token']}"}

        draft = await client.post("/api/v1/donations/draft", headers=donor_h, json=_draft_payload())
        assert draft.status_code == 201
        donation_id = draft.json()["id"]

        body = {"flag_type": "FOOD_SAFETY_CONCERN", "severity": "HIGH", "description": "Unclear preparation time"}
        on_draft = await client.post(f"/api/v1/donations/{donation_id}/report", headers=rep_h, json=body)
        assert on_draft.status_code == 409

        await client.post(
            f"/api/v1/donations/{donation_id}/publish",
            headers=donor_h,
            json={"human_confirmed": True, "safety_checklist_passed": True},
        )
        first = await client.post(f"/api/v1/donations/{donation_id}/report", headers=rep_h, json=body)
        assert first.status_code == 201
        second = await client.post(f"/api/v1/donations/{donation_id}/report", headers=rep_h, json=body)
        assert second.status_code == 409


@pytest.mark.asyncio
async def test_nan_infinity_and_arbitrary_org_role_are_rejected():
    await _reset_db()
    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as client:
        donor = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847720001",
            "password": "password123",
            "full_name": "Business Donor",
            "role": "DONOR",
        })
        donor_h = {"Authorization": f"Bearer {donor.json()['access_token']}"}

        nan_payload = (
            '{"name":"Org","org_type":"RESTAURANT","role_type":"DONOR",'
            '"fssai_license_number":"12345678901234","address_line1":"x",'
            '"latitude":NaN,"longitude":Infinity,"contact_phone":"+919847720001"}'
        )
        res = await client.post(
            "/api/v1/organizations/",
            content=nan_payload,
            headers={**donor_h, "Content-Type": "application/json"},
        )
        assert res.status_code == 422

        weird = await client.post("/api/v1/organizations/", headers=donor_h, json={
            "name": "Org",
            "org_type": "RESTAURANT",
            "role_type": "SUPERADMIN",
            "fssai_license_number": "12345678901234",
            "address_line1": "MG Road",
            "latitude": 8.5,
            "longitude": 76.9,
            "contact_phone": "+919847720001",
        })
        assert weird.status_code == 400

        bad_photo = await client.post(
            "/api/v1/donations/draft",
            headers=donor_h,
            json={**_draft_payload(), "photo_urls": ["javascript:alert(1)"]},
        )
        assert bad_photo.status_code == 400


@pytest.mark.asyncio
async def test_volunteer_cannot_claim_organization_only_donation():
    await _reset_db()
    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as client:
        donor = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847730001",
            "password": "password123",
            "full_name": "Org Donor",
            "role": "DONOR",
        })
        donor_h = {"Authorization": f"Bearer {donor.json()['access_token']}"}
        org = await client.post("/api/v1/organizations/", headers=donor_h, json={
            "name": "Donor Kitchen",
            "org_type": "RESTAURANT",
            "role_type": "DONOR",
            "fssai_license_number": "11322007000123",
            "address_line1": "MG Road",
            "latitude": 8.5060,
            "longitude": 76.9569,
            "contact_phone": "+919847730001",
        })
        assert org.status_code == 201

        donation = await client.post(
            "/api/v1/donations/draft",
            headers=donor_h,
            json={**_draft_payload(pathway="ORGANIZATION"), "food_source_type": "COMMERCIAL_PREPARED", "storage_condition_declared": "AMBIENT"},
        )
        assert donation.status_code == 201, donation.text
        don_id = donation.json()["id"]
        pub = await client.post(
            f"/api/v1/donations/{don_id}/publish",
            headers=donor_h,
            json={"human_confirmed": True, "safety_checklist_passed": True},
        )
        assert pub.status_code == 200

        volunteer = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847730002",
            "password": "password123",
            "full_name": "Volunteer",
            "role": "VOLUNTEER",
        })
        vol_id = volunteer.json()["user_id"]
        vol_h = {"Authorization": f"Bearer {volunteer.json()['access_token']}"}
        prof = await client.post("/api/v1/volunteers/profile", headers=vol_h, json={
            "vehicle_type": "TWO_WHEELER",
            "max_carrying_capacity_kg": 25.0,
            "service_radius_km": 15.0,
            "current_lat": 8.5060,
            "current_lon": 76.9569,
            "id_document_type": "DRIVING_LICENSE",
            "id_document_url": "https://storage.foodbridge.in/dl.pdf",
        })
        assert prof.status_code == 201
        async with AsyncSessionLocal() as session:
            await session.execute(
                update(VolunteerProfile)
                .where(VolunteerProfile.user_id == vol_id)
                .values(verification_status="VERIFIED")
            )
            await session.commit()

        claim = await client.post(
            f"/api/v1/distributions/volunteer-claim/{don_id}",
            headers=vol_h,
            json={"claimed_quantity": 2.0, "claimed_portions": 2},
        )
        assert claim.status_code == 403

        offers = await client.get("/api/v1/rescue/volunteer-offers", headers=vol_h)
        assert offers.status_code == 200
        assert all(o["donation"]["id"] != don_id for o in offers.json())


@pytest.mark.asyncio
async def test_resolve_safety_flag_only_once_and_headers_hardened():
    await _reset_db()
    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as client:
        admin = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847740001",
            "password": "password123",
            "full_name": "Admin",
            "role": "DONOR",
        })
        admin_id = admin.json()["user_id"]
        await _promote_to_admin(admin_id)
        admin_h = {"Authorization": f"Bearer {admin.json()['access_token']}"}

        donor = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847740002",
            "password": "password123",
            "full_name": "Donor",
            "role": "INDIVIDUAL",
        })
        donor_h = {"Authorization": f"Bearer {donor.json()['access_token']}"}
        draft = await client.post("/api/v1/donations/draft", headers=donor_h, json=_draft_payload())
        don_id = draft.json()["id"]
        await client.post(
            f"/api/v1/donations/{don_id}/publish",
            headers=donor_h,
            json={"human_confirmed": True, "safety_checklist_passed": True},
        )
        flag = await client.post(
            f"/api/v1/admin/donations/{don_id}/flag",
            headers=admin_h,
            json={"reason": "Check temperature", "flag_type": "ADMIN_REVIEW", "severity": "HIGH"},
        )
        assert flag.status_code == 200
        async with AsyncSessionLocal() as session:
            flag_id = (await session.execute(
                select(SafetyFlag.id).where(SafetyFlag.donation_id == don_id)
            )).scalar_one()

        first = await client.post(
            f"/api/v1/admin/safety-flags/{flag_id}/resolve",
            params={"resolution_notes": "Reviewed and cleared"},
            headers=admin_h,
        )
        assert first.status_code == 200
        second = await client.post(
            f"/api/v1/admin/safety-flags/{flag_id}/resolve",
            params={"resolution_notes": "Reviewed again"},
            headers=admin_h,
        )
        assert second.status_code == 409

        health = await client.get("/health")
        assert health.headers["permissions-policy"].startswith("camera=")
        assert health.headers["x-permitted-cross-domain-policies"] == "none"


@pytest.mark.asyncio
async def test_register_rate_limit_returns_429():
    await _reset_db()
    for _ in range(30):
        RATE_LIMITER.check("register:127.0.0.1", limit=30, window_seconds=600)
    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as client:
        res = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847750001",
            "password": "password123",
            "full_name": "Flood User",
            "role": "DONOR",
        })
        assert res.status_code == 429
