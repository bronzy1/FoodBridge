from datetime import datetime, timedelta, timezone
import os

import pytest
from httpx import AsyncClient, ASGITransport
from sqlalchemy import update

from backend.app.main import app
from backend.app.core.database import engine, Base, AsyncSessionLocal
from backend.app.models.entities import NotificationRecord, User
from backend.app.services.notifications import NotificationHub
from backend.seed.seed_kerala_demo import _resolve_demo_admin_password


async def _promote_to_admin(user_id: str) -> None:
    async with AsyncSessionLocal() as session:
        await session.execute(update(User).where(User.id == user_id).values(role="ADMIN"))
        await session.commit()


@pytest.mark.asyncio
async def test_register_rejects_admin_and_security_headers_present():
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.drop_all)
        await conn.run_sync(Base.metadata.create_all)

    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as client:
        res = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847600001",
            "password": "password123",
            "full_name": "Self Made Admin",
            "role": "ADMIN",
        })
        assert res.status_code == 400

        health = await client.get("/health")
        assert health.headers["x-content-type-options"] == "nosniff"
        assert health.headers["x-frame-options"] == "DENY"
        assert health.headers["referrer-policy"] == "no-referrer"


@pytest.mark.asyncio
async def test_donation_privacy_and_handover_authorization():
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.drop_all)
        await conn.run_sync(Base.metadata.create_all)

    now = datetime.now(timezone.utc)
    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as client:
        owner = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847610001",
            "password": "password123",
            "full_name": "Owner Donor",
            "role": "INDIVIDUAL",
        })
        owner_h = {"Authorization": f"Bearer {owner.json()['access_token']}"}

        other = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847610002",
            "password": "password123",
            "full_name": "Other User",
            "role": "INDIVIDUAL",
        })
        other_h = {"Authorization": f"Bearer {other.json()['access_token']}"}

        draft = await client.post("/api/v1/donations/draft", headers=owner_h, json={
            "title": "Private Draft Meal",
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
            "allergens_declared": [],
            "pickup_address": "14 Private Lane, Thiruvananthapuram",
            "latitude": 8.5060,
            "longitude": 76.9569,
        })
        assert draft.status_code == 201
        donation_id = draft.json()["id"]

        # Draft details and traceability are hidden from an unrelated user.
        assert (await client.get(f"/api/v1/donations/{donation_id}", headers=other_h)).status_code == 403
        assert (await client.get(f"/api/v1/donations/{donation_id}/traceability", headers=other_h)).status_code == 403
        assert (await client.get(f"/api/v1/donations/{donation_id}/traceability", headers=owner_h)).status_code == 200

        # Publish and create a verified NGO claim.
        publish = await client.post(
            f"/api/v1/donations/{donation_id}/publish",
            headers=owner_h,
            json={"human_confirmed": True, "safety_checklist_passed": True},
        )
        assert publish.status_code == 200

        recipient = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847610003",
            "password": "password123",
            "full_name": "NGO Lead",
            "role": "RECIPIENT",
        })
        rec_h = {"Authorization": f"Bearer {recipient.json()['access_token']}"}
        org = await client.post("/api/v1/organizations/", headers=rec_h, json={
            "name": "Security Test Shelter",
            "org_type": "SHELTER",
            "role_type": "RECIPIENT",
            "address_line1": "MG Road",
            "city": "Thiruvananthapuram",
            "state": "Kerala",
            "pincode": "695001",
            "latitude": 8.5060,
            "longitude": 76.9569,
            "contact_phone": "+919847610003",
        })
        assert org.status_code == 201
        async with AsyncSessionLocal() as session:
            from backend.app.models.entities import Organization
            await session.execute(
                update(Organization)
                .where(Organization.id == org.json()["id"])
                .values(verification_status="VERIFIED")
            )
            await session.commit()

        claim = await client.post(
            f"/api/v1/claims/donations/{donation_id}/claim",
            headers=rec_h,
            json={"claimed_quantity": 4.0, "claimed_portions": 4},
        )
        assert claim.status_code == 201
        claim_id = claim.json()["id"]

        unauthorized = await client.post(
            f"/api/v1/claims/{claim_id}/verify-handover",
            headers=other_h,
            json={"accepted": True, "recipient_signature_name": "Unrelated User"},
        )
        assert unauthorized.status_code == 403

        ok = await client.post(
            f"/api/v1/claims/{claim_id}/verify-handover",
            headers=rec_h,
            json={"accepted": True, "recipient_signature_name": "NGO Lead"},
        )
        assert ok.status_code == 200
        assert ok.json()["claim_status"] == "DELIVERED"

        again = await client.post(
            f"/api/v1/claims/{claim_id}/verify-handover",
            headers=rec_h,
            json={"accepted": True, "recipient_signature_name": "NGO Lead"},
        )
        assert again.status_code == 409


@pytest.mark.asyncio
async def test_notifications_are_scoped_to_owner():
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.drop_all)
        await conn.run_sync(Base.metadata.create_all)

    NotificationHub._pending_db_queue.clear()
    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as client:
        a = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847620001",
            "password": "password123",
            "full_name": "User A",
            "role": "DONOR",
        })
        b = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847620002",
            "password": "password123",
            "full_name": "User B",
            "role": "DONOR",
        })
        a_h = {"Authorization": f"Bearer {a.json()['access_token']}"}
        b_h = {"Authorization": f"Bearer {b.json()['access_token']}"}

        async with AsyncSessionLocal() as session:
            rec_a = NotificationRecord(
                user_id=a.json()["user_id"],
                recipient_phone="+919847620001",
                title="For A",
                message="Private A",
                category="TEST",
            )
            rec_b = NotificationRecord(
                user_id=b.json()["user_id"],
                recipient_phone="+919847620002",
                title="For B",
                message="Private B",
                category="TEST",
            )
            session.add_all([rec_a, rec_b])
            await session.commit()
            await session.refresh(rec_a)
            await session.refresh(rec_b)
            a_notif_id = rec_a.id

        listed_a = await client.get("/api/v1/notifications/", headers=a_h)
        assert listed_a.status_code == 200
        assert [n["title"] for n in listed_a.json()] == ["For A"]

        listed_b = await client.get("/api/v1/notifications/", headers=b_h)
        assert [n["title"] for n in listed_b.json()] == ["For B"]

        steal = await client.post(f"/api/v1/notifications/{a_notif_id}/read", headers=b_h)
        assert steal.status_code == 404

        await client.post("/api/v1/notifications/read-all", headers=b_h)
        listed_a_after = await client.get("/api/v1/notifications/", headers=a_h)
        assert listed_a_after.json()[0]["is_read"] is False


def test_production_demo_admin_password_is_private(monkeypatch):
    monkeypatch.delenv("DEMO_ADMIN_PASSWORD", raising=False)
    original_env = os.environ.get("ENVIRONMENT")
    # settings is loaded once; patch the instance attribute for this check.
    from backend.app.core.config import settings
    old = settings.ENVIRONMENT
    try:
        settings.ENVIRONMENT = "production"
        generated = _resolve_demo_admin_password()
        assert generated != "admin123"
        assert len(generated) >= 12
        monkeypatch.setenv("DEMO_ADMIN_PASSWORD", "chosen-strong-password")
        assert _resolve_demo_admin_password() == "chosen-strong-password"
    finally:
        settings.ENVIRONMENT = old
        if original_env is not None:
            os.environ["ENVIRONMENT"] = original_env
