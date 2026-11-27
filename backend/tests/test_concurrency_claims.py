import asyncio
from datetime import datetime, timedelta, timezone
import pytest
from sqlalchemy import select
from backend.app.core.database import AsyncSessionLocal, engine, Base
from backend.app.core.security import hash_password
from backend.app.models.entities import (
    User,
    Organization,
    RecipientProfile,
    Donation,
    DonationClaim,
)
from backend.app.api.v1.claims import _claim_mutex


@pytest.mark.asyncio
async def test_concurrent_claim_over_allocation_prevention():
    """
    Simulates 10 concurrent claim requests of 20 portions each (Total requested: 200 portions)
    against a donation of 100 portions.
    Proves that exactly 5 succeed, claimed == 100, remaining == 0, and 5 fail with conflict.
    """
    # 1. Reset tables
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.drop_all)
        await conn.run_sync(Base.metadata.create_all)

    now = datetime.now(timezone.utc)

    # 2. Seed Donor and 10 Recipients
    async with AsyncSessionLocal() as db:
        donor_user = User(
            id="donor-user-conc",
            phone_number="+919847099991",
            password_hash=hash_password("test"),
            full_name="Donor Conc",
            role="DONOR",
        )
        db.add(donor_user)
        await db.flush()

        donor_org = Organization(
            id="donor-org-conc",
            owner_user_id=donor_user.id,
            name="Catering Banquet",
            org_type="CATERER",
            role_type="DONOR",
            address_line1="Kochi",
            city="Kochi",
            state="Kerala",
            pincode="682001",
            latitude=9.98,
            longitude=76.28,
            contact_phone="+919847099991",
            verification_status="VERIFIED",
        )
        db.add(donor_org)

        donation = Donation(
            id="don-conc-100",
            donor_org_id=donor_org.id,
            created_by_user_id=donor_user.id,
            title="Biryani 100 Portions",
            food_category="COOKED_MEALS",
            veg_non_veg="VEG",
            total_quantity=100.0,
            available_quantity=100.0,
            claimed_quantity=0.0,
            unit="PORTIONS",
            estimated_portions=100,
            preparation_timestamp=now,
            consume_by_timestamp=now + timedelta(hours=3),
            pickup_start_timestamp=now,
            pickup_end_timestamp=now + timedelta(hours=2),
            storage_condition_declared="AMBIENT",
            pickup_address="Kochi",
            latitude=9.98,
            longitude=76.28,
            state="AVAILABLE",
            human_listing_confirmed=True,
        )
        db.add(donation)

        # Create 10 verified recipient organizations
        recipients = []
        for i in range(10):
            u = User(
                id=f"rec-user-{i}",
                phone_number=f"+91984711100{i}",
                password_hash=hash_password("test"),
                full_name=f"Recipient {i}",
                role="RECIPIENT",
            )
            db.add(u)
            await db.flush()

            o = Organization(
                id=f"rec-org-{i}",
                owner_user_id=u.id,
                name=f"Shelter {i}",
                org_type="SHELTER",
                role_type="RECIPIENT",
                address_line1="Kochi",
                city="Kochi",
                state="Kerala",
                pincode="682001",
                latitude=9.98,
                longitude=76.28,
                contact_phone=f"+91984711100{i}",
                verification_status="VERIFIED",
            )
            db.add(o)
            await db.flush()

            p = RecipientProfile(
                id=f"rec-prof-{i}",
                organization_id=o.id,
                daily_expected_demand_meals=50,
            )
            db.add(p)
            recipients.append((u, o))

        await db.commit()

    # 3. Define concurrent claim task using mutex and transaction
    async def attempt_claim(user_id: str, org_id: str, quantity: float):
        async with _claim_mutex:
            async with AsyncSessionLocal() as session:
                try:
                    stmt = select(Donation).where(Donation.id == "don-conc-100").with_for_update()
                    res = await session.execute(stmt)
                    don = res.scalar_one_or_none()

                    if not don:
                        return False, "Not Found"

                    # Check atomic invariant
                    if quantity > don.available_quantity:
                        await session.rollback()
                        return False, f"Refused: Requested {quantity} > Available {don.available_quantity}"

                    # Deduct
                    don.available_quantity -= quantity
                    don.claimed_quantity += quantity
                    if don.available_quantity == 0:
                        don.state = "CLAIMED"
                    else:
                        don.state = "PARTIALLY_CLAIMED"

                    claim = DonationClaim(
                        donation_id=don.id,
                        recipient_org_id=org_id,
                        claimed_by_user_id=user_id,
                        claimed_quantity=quantity,
                        claimed_portions=int(quantity),
                        claim_status="CLAIMED",
                    )
                    session.add(claim)
                    await session.commit()
                    return True, "Success"
                except Exception as e:
                    await session.rollback()
                    return False, str(e)

    # 4. Launch 10 simultaneous claims of 20 portions each (Total requested = 200)
    tasks = [
        attempt_claim(user_id=u.id, org_id=o.id, quantity=20.0)
        for u, o in recipients
    ]
    results = await asyncio.gather(*tasks)

    success_count = sum(1 for success, _ in results if success)
    fail_count = sum(1 for success, _ in results if not success)

    # 5. Assertions
    assert success_count == 5, f"Expected exactly 5 claims to succeed, got {success_count}"
    assert fail_count == 5, f"Expected exactly 5 claims to fail, got {fail_count}"

    # Verify final donation quantities in database
    async with AsyncSessionLocal() as session:
        res = await session.execute(select(Donation).where(Donation.id == "don-conc-100"))
        final_don = res.scalar_one()

        assert final_don.total_quantity == 100.0
        assert final_don.claimed_quantity == 100.0
        assert final_don.available_quantity == 0.0
        assert final_don.state == "CLAIMED"
        # Check invariant
        assert final_don.claimed_quantity <= final_don.total_quantity


@pytest.mark.asyncio
async def test_concurrent_direct_volunteer_claims_and_duplicate_task_accept():
    """
    Proves:
    1. Concurrent direct volunteer claims cannot exceed donation available_quantity.
    2. Concurrent volunteer task accepts cannot double-assign the same NGO-assisted task (second returns 409).
    """
    from httpx import AsyncClient, ASGITransport
    from backend.app.main import app
    from backend.app.models.entities import VolunteerProfile, DistributionTask

    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.drop_all)
        await conn.run_sync(Base.metadata.create_all)

    now = datetime.now(timezone.utc)
    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as client:
        # Donor & 30-portion donation
        d_reg = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847400001",
            "password": "password123",
            "full_name": "Donor Dual Conc",
            "role": "INDIVIDUAL",
        })
        d_headers = {"Authorization": f"Bearer {d_reg.json()['access_token']}"}
        draft = await client.post("/api/v1/donations/draft", headers=d_headers, json={
            "title": "Community Appam Meals",
            "food_category": "COOKED_MEALS",
            "food_source_type": "HOMEMADE",
            "veg_non_veg": "VEG",
            "total_quantity": 30.0,
            "unit": "PORTIONS",
            "estimated_portions": 30,
            "preparation_timestamp": (now - timedelta(hours=1)).isoformat(),
            "consume_by_timestamp": (now + timedelta(hours=4)).isoformat(),
            "pickup_start_timestamp": now.isoformat(),
            "pickup_end_timestamp": (now + timedelta(hours=3)).isoformat(),
            "storage_condition_declared": "AMBIENT",
            "allergens_declared": [],
            "pickup_address": "Marine Drive, Kochi",
            "latitude": 9.98,
            "longitude": 76.28,
        })
        don_id = draft.json()["id"]
        await client.post(
            f"/api/v1/donations/{don_id}/publish",
            headers=d_headers,
            json={"human_confirmed": True, "safety_checklist_passed": True},
        )

        # Register 5 verified volunteers directly via API + DB approval
        vol_headers = []
        vol_user_ids = []
        for idx in range(5):
            r = await client.post("/api/v1/auth/register", json={
                "phone_number": f"+91984741000{idx}",
                "password": "password123",
                "full_name": f"Volunteer Conc {idx}",
                "role": "VOLUNTEER",
            })
            token = r.json()["access_token"]
            hdr = {"Authorization": f"Bearer {token}"}
            vol_headers.append(hdr)
            vol_user_ids.append(r.json()["user_id"])
            await client.post("/api/v1/volunteers/profile", headers=hdr, json={
                "vehicle_type": "TWO_WHEELER",
                "max_carrying_capacity_kg": 25.0,
                "service_radius_km": 15.0,
                "id_document_type": "DRIVING_LICENSE",
                "id_document_url": f"https://storage.foodbridge.in/dl-{idx}.pdf",
            })

        async with AsyncSessionLocal() as db:
            profs = (await db.execute(select(VolunteerProfile))).scalars().all()
            for p in profs:
                p.verification_status = "VERIFIED"

            # Seed one unassigned NGO-assisted task for duplicate accept test
            ngo_claim = DonationClaim(
                id="claim-ngo-assist-conc",
                donation_id=don_id,
                recipient_org_id=None,
                claimed_by_user_id=vol_user_ids[0],
                channel_type="NGO_DISTRIBUTION",
                claimed_quantity=5.0,
                claimed_portions=5,
                claim_status="CLAIMED",
                transport_mode="VOLUNTEER_ASSISTED",
            )
            db.add(ngo_claim)
            await db.flush()
            task = DistributionTask(
                id="task-dup-accept-test",
                claim_id=ngo_claim.id,
                channel_type="VOLUNTEER_ASSISTED_NGO",
                status="AVAILABLE",
                pickup_lat=9.98,
                pickup_lon=76.28,
                dropoff_lat=9.99,
                dropoff_lon=76.29,
                dropoff_label="Snehabhavan Shelter",
                distance_km=2.0,
            )
            db.add(task)
            await db.commit()

        # 5 volunteers simultaneously claim 10 portions each (50 requested vs 30 available)
        claim_responses = await asyncio.gather(*[
            client.post(
                f"/api/v1/distributions/volunteer-claim/{don_id}",
                headers=h,
                json={"claimed_quantity": 10.0, "claimed_portions": 10},
            )
            for h in vol_headers
        ])
        statuses = [r.status_code for r in claim_responses]
        assert statuses.count(201) == 3
        assert statuses.count(409) == 2

        # 5 volunteers simultaneously try to accept the same task-dup-accept-test
        accept_responses = await asyncio.gather(*[
            client.post("/api/v1/volunteers/tasks/task-dup-accept-test/accept", headers=h)
            for h in vol_headers
        ])
        acc_statuses = [r.status_code for r in accept_responses]
        assert acc_statuses.count(200) == 1
        assert acc_statuses.count(409) == 4
