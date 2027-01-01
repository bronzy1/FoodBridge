from datetime import datetime, timedelta, timezone
import pytest
from httpx import AsyncClient, ASGITransport
from sqlalchemy import update
from backend.app.main import app
from backend.app.core.database import engine, Base, AsyncSessionLocal
from backend.app.models.entities import User


async def _promote_to_admin(user_id: str) -> None:
    async with AsyncSessionLocal() as session:
        await session.execute(update(User).where(User.id == user_id).values(role="ADMIN"))
        await session.commit()


@pytest.mark.asyncio
async def test_full_api_lifecycle():
    # 1. Reset tables
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.drop_all)
        await conn.run_sync(Base.metadata.create_all)

    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as client:
        # Health check
        res = await client.get("/health")
        assert res.status_code == 200
        assert res.json()["status"] == "healthy"

        # Register Donor
        res = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847000111",
            "email": "donor@kerala.in",
            "password": "password123",
            "full_name": "Ramesh Chef",
            "role": "DONOR",
        })
        assert res.status_code == 201
        donor_token = res.json()["access_token"]
        donor_headers = {"Authorization": f"Bearer {donor_token}"}

        # Register Donor Org
        res = await client.post("/api/v1/organizations/", headers=donor_headers, json={
            "name": "Kochi Royal Dine",
            "org_type": "RESTAURANT",
            "role_type": "DONOR",
            "fssai_license_number": "11322007000999",
            "address_line1": "Marine Drive",
            "city": "Kochi",
            "state": "Kerala",
            "pincode": "682011",
            "latitude": 9.98,
            "longitude": 76.28,
            "contact_phone": "+919847000111",
        })
        assert res.status_code == 201
        donor_org_id = res.json()["id"]

        # Register Recipient
        res = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847000222",
            "email": "recipient@kerala.in",
            "password": "password123",
            "full_name": "Sister Alphonsa",
            "role": "RECIPIENT",
        })
        assert res.status_code == 201
        rec_token = res.json()["access_token"]
        rec_headers = {"Authorization": f"Bearer {rec_token}"}

        # Register Recipient Org
        res = await client.post("/api/v1/organizations/", headers=rec_headers, json={
            "name": "Mercy Home Shelter",
            "org_type": "SHELTER",
            "role_type": "RECIPIENT",
            "address_line1": "Kaloor",
            "city": "Kochi",
            "state": "Kerala",
            "pincode": "682017",
            "latitude": 9.99,
            "longitude": 76.29,
            "contact_phone": "+919847000222",
            "daily_expected_demand_meals": 100,
            "max_storage_capacity_kg": 150.0,
            "has_cold_storage": True,
            "accepts_non_veg": True,
        })
        assert res.status_code == 201

        # Submit verification document for Recipient
        res = await client.post("/api/v1/organizations/verification", headers=rec_headers, json={
            "document_type": "DARPAN_CERT",
            "document_url": "https://storage.foodbridge.in/darpan.pdf",
        })
        assert res.status_code == 201

        # Register user, then promote in the database (public ADMIN registration is blocked).
        res = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847000999",
            "password": "password123",
            "full_name": "Admin Officer",
            "role": "DONOR",
        })
        assert res.status_code == 201
        await _promote_to_admin(res.json()["user_id"])
        admin_token = res.json()["access_token"]
        admin_headers = {"Authorization": f"Bearer {admin_token}"}

        # Admin approves Recipient verification
        q_res = await client.get("/api/v1/admin/verifications/queue", headers=admin_headers)
        assert q_res.status_code == 200
        verif_queue = q_res.json()
        assert len(verif_queue) >= 1
        verif_id = verif_queue[0]["verification_id"]

        res = await client.post(f"/api/v1/admin/verifications/{verif_id}/review", headers=admin_headers, json={
            "approved": True,
            "reviewer_notes": "All registration documents verified with NGO Darpan portal.",
        })
        assert res.status_code == 200

        # AI Photo Draft Analysis
        res = await client.post("/api/v1/donations/ai-draft", headers=donor_headers, json={
            "photo_url": "https://storage.foodbridge.in/photos/biryani.jpg",
            "notes_hint": "vegetable biryani banquet leftovers",
        })
        assert res.status_code == 200
        ai_draft = res.json()
        assert ai_draft["food_name"] == "Vegetable Biryani & Soya Kurma"
        assert ai_draft["suggested_portions"] == 100

        # Donor creates donation draft
        now = datetime.now(timezone.utc)
        res = await client.post("/api/v1/donations/draft", headers=donor_headers, json={
            "title": "Vegetable Biryani Feast",
            "food_category": "COOKED_MEALS",
            "veg_non_veg": "VEG",
            "total_quantity": 100.0,
            "unit": "PORTIONS",
            "estimated_portions": 100,
            "preparation_timestamp": now.isoformat(),
            "consume_by_timestamp": (now + timedelta(hours=3)).isoformat(),
            "pickup_start_timestamp": now.isoformat(),
            "pickup_end_timestamp": (now + timedelta(hours=2)).isoformat(),
            "storage_condition_declared": "HEATED_WARMER",
            "allergens_declared": ["DAIRY"],
            "pickup_address": "Marine Drive, Kochi",
            "latitude": 9.98,
            "longitude": 76.28,
        })
        assert res.status_code == 201
        donation_id = res.json()["id"]

        # Publish donation with human verification
        res = await client.post(f"/api/v1/donations/{donation_id}/publish", headers=donor_headers, json={
            "human_confirmed": True,
            "safety_checklist_passed": True,
        })
        assert res.status_code == 200
        assert res.json()["state"] == "AVAILABLE"

        # Recipient views ranked offers
        res = await client.get("/api/v1/rescue/offers", headers=rec_headers)
        assert res.status_code == 200
        offers = res.json()
        assert len(offers) == 1
        assert offers[0]["donation"]["id"] == donation_id
        assert "Recommended because" in offers[0]["explanation_text"]

        # Recipient claims 40 portions
        res = await client.post(f"/api/v1/claims/donations/{donation_id}/claim", headers=rec_headers, json={
            "claimed_quantity": 40.0,
            "claimed_portions": 40,
            "transport_mode": "RECIPIENT_PICKUP",
        })
        assert res.status_code == 201
        claim_id = res.json()["id"]

        # Verify donation is partially claimed (60 remaining)
        d_res = await client.get(f"/api/v1/donations/{donation_id}", headers=donor_headers)
        assert d_res.json()["available_quantity"] == 60.0
        assert d_res.json()["claimed_quantity"] == 40.0
        assert d_res.json()["state"] == "PARTIALLY_CLAIMED"

        # Recipient verifies physical handover inspection
        res = await client.post(f"/api/v1/claims/{claim_id}/verify-handover", headers=rec_headers, json={
            "accepted": True,
            "temperature_reading_celsius": 68.5,
            "recipient_signature_name": "Sister Alphonsa",
        })
        assert res.status_code == 200
        assert res.json()["claim_status"] == "DELIVERED"

        # Check impact metrics (live non-simulated API records)
        res = await client.get("/api/v1/impact/metrics", headers=rec_headers)
        assert res.status_code == 200
        impact = res.json()
        assert impact["status_label"] == "REPORTED DELIVERED RECORDS"
        assert impact["is_simulated"] is False
        assert impact["delivered_records_only"] is True
        assert impact["co2_claims_included"] is False
        assert impact["estimated_meals_rescued"] == 40
        assert impact["total_kg_rescued"] == 16.0  # 40 * 0.40 kg

        # Donor creates another draft and cancels it
        draft_res = await client.post("/api/v1/donations/draft", headers=donor_headers, json={
            "title": "Evening Appam & Stew",
            "food_category": "COOKED_MEALS",
            "veg_non_veg": "VEG",
            "total_quantity": 25.0,
            "unit": "PORTIONS",
            "estimated_portions": 25,
            "preparation_timestamp": now.isoformat(),
            "consume_by_timestamp": (now + timedelta(hours=3)).isoformat(),
            "pickup_start_timestamp": now.isoformat(),
            "pickup_end_timestamp": (now + timedelta(hours=2)).isoformat(),
            "storage_condition_declared": "HEATED_WARMER",
            "allergens_declared": [],
            "pickup_address": "Marine Drive, Kochi",
            "latitude": 9.98,
            "longitude": 76.28,
        })
        assert draft_res.status_code == 201
        cancel_id = draft_res.json()["id"]

        # Valid cancel
        c_res = await client.post(
            f"/api/v1/donations/{cancel_id}/cancel",
            headers=donor_headers,
            json={"reason": "Consumed by staff"},
        )
        assert c_res.status_code == 200
        assert c_res.json()["state"] == "CANCELLED"
        assert c_res.json()["available_quantity"] == 25.0

        # Invalid re-cancel returns 400
        c_again = await client.post(
            f"/api/v1/donations/{cancel_id}/cancel",
            headers=donor_headers,
            json={"reason": "Duplicate attempt"},
        )
        assert c_again.status_code == 400


@pytest.mark.asyncio
async def test_individual_donor_lifecycle_safety_privacy_and_reporting():
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.drop_all)
        await conn.run_sync(Base.metadata.create_all)

    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as client:
        now = datetime.now(timezone.utc)

        # 1. Individual registers without any organization
        res = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847166666",
            "password": "password123",
            "full_name": "Meera Nair",
            "role": "INDIVIDUAL",
        })
        assert res.status_code == 201
        ind_data = res.json()
        assert ind_data["role"] == "INDIVIDUAL"
        assert ind_data["organization_id"] is None
        ind_headers = {"Authorization": f"Bearer {ind_data['access_token']}"}

        # Second individual user (for ownership check)
        res = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847166667",
            "password": "password123",
            "full_name": "Another Resident",
            "role": "INDIVIDUAL",
        })
        assert res.status_code == 201
        other_ind_headers = {"Authorization": f"Bearer {res.json()['access_token']}"}

        # Verified NGO Recipient + Profile
        res = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847177777",
            "password": "password123",
            "full_name": "Shelter Lead",
            "role": "RECIPIENT",
        })
        assert res.status_code == 201
        rec_headers = {"Authorization": f"Bearer {res.json()['access_token']}"}

        res = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847188888",
            "password": "password123",
            "full_name": "Admin Officer",
            "role": "DONOR",
        })
        assert res.status_code == 201
        await _promote_to_admin(res.json()["user_id"])
        admin_headers = {"Authorization": f"Bearer {res.json()['access_token']}"}

        res = await client.post("/api/v1/organizations/", headers=rec_headers, json={
            "name": "Kochi Home Care",
            "org_type": "SHELTER",
            "role_type": "RECIPIENT",
            "address_line1": "Kaloor, Kochi",
            "city": "Kochi",
            "state": "Kerala",
            "pincode": "682017",
            "latitude": 9.99,
            "longitude": 76.29,
            "contact_phone": "+919847177777",
            "daily_expected_demand_meals": 60,
            "max_storage_capacity_kg": 100.0,
            "has_cold_storage": True,
            "accepts_non_veg": True,
        })
        assert res.status_code == 201

        res = await client.post("/api/v1/organizations/verification", headers=rec_headers, json={
            "document_type": "DARPAN_CERT",
            "document_url": "https://storage.foodbridge.in/darpan.pdf",
        })
        assert res.status_code == 201

        q_res = await client.get("/api/v1/admin/verifications/queue", headers=admin_headers)
        assert q_res.status_code == 200
        verif_id = q_res.json()[0]["verification_id"]
        res = await client.post(
            f"/api/v1/admin/verifications/{verif_id}/review",
            headers=admin_headers,
            json={"approved": True, "reviewer_notes": "Verified NGO"},
        )
        assert res.status_code == 200

        # 2. Validation failure: PACKAGED_UNOPENED without seal confirmation or future expiry
        bad_pkg = await client.post("/api/v1/donations/draft", headers=ind_headers, json={
            "title": "Packaged Biscuits",
            "food_category": "PACKAGED_DRY",
            "food_source_type": "PACKAGED_UNOPENED",
            "is_unopened_packaged": False,
            "veg_non_veg": "VEG",
            "total_quantity": 10.0,
            "unit": "PORTIONS",
            "estimated_portions": 10,
            "preparation_timestamp": (now - timedelta(days=1)).isoformat(),
            "consume_by_timestamp": (now + timedelta(days=5)).isoformat(),
            "pickup_start_timestamp": now.isoformat(),
            "pickup_end_timestamp": (now + timedelta(hours=4)).isoformat(),
            "storage_condition_declared": "AMBIENT",
            "allergens_declared": [],
            "pickup_address": "Flat 4B, Green Meadows, Panampilly Nagar, Kochi",
            "latitude": 9.9635,
            "longitude": 76.2940,
        })
        assert bad_pkg.status_code == 400

        # 3. Valid homemade household draft & publish without Organization
        good_home = await client.post("/api/v1/donations/draft", headers=ind_headers, json={
            "title": "Homemade Appam & Veg Kurma",
            "food_category": "COOKED_MEALS",
            "food_source_type": "HOMEMADE",
            "veg_non_veg": "VEG",
            "total_quantity": 12.0,
            "unit": "PORTIONS",
            "estimated_portions": 12,
            "preparation_timestamp": (now - timedelta(hours=1)).isoformat(),
            "consume_by_timestamp": (now + timedelta(hours=4)).isoformat(),
            "pickup_start_timestamp": now.isoformat(),
            "pickup_end_timestamp": (now + timedelta(hours=3)).isoformat(),
            "storage_condition_declared": "AMBIENT",
            "allergens_declared": [],
            "pickup_address": "Flat 4B, Green Meadows, Panampilly Nagar, Kochi",
            "latitude": 9.9635,
            "longitude": 76.2940,
            "donor_dropoff_possible": True,
        })
        assert good_home.status_code == 201
        d_body = good_home.json()
        assert d_body["donor_org_id"] is None
        assert d_body["donor_type"] == "INDIVIDUAL"
        assert d_body["food_source_type"] == "HOMEMADE"
        assert "Household Donor" in d_body["donor_display_label"]
        assert "Meera Nair" not in d_body["donor_display_label"]
        donation_id = d_body["id"]

        # Other individual cannot publish or cancel someone else's donation
        forbidden_pub = await client.post(
            f"/api/v1/donations/{donation_id}/publish",
            headers=other_ind_headers,
            json={"human_confirmed": True, "safety_checklist_passed": True},
        )
        assert forbidden_pub.status_code == 403

        # Owner publishes successfully
        pub_res = await client.post(
            f"/api/v1/donations/{donation_id}/publish",
            headers=ind_headers,
            json={"human_confirmed": True, "safety_checklist_passed": True},
        )
        assert pub_res.status_code == 200
        assert pub_res.json()["state"] == "AVAILABLE"

        # 4. Recipient sees privacy-masked address in ranked offers before claiming
        offers_res = await client.get("/api/v1/rescue/offers", headers=rec_headers)
        assert offers_res.status_code == 200
        offers = offers_res.json()
        assert len(offers) == 1
        offer_don = offers[0]["donation"]
        assert offer_don["donor_type"] == "INDIVIDUAL"
        assert offer_don["food_source_type"] == "HOMEMADE"
        assert "Flat 4B" not in offer_don["pickup_address"]
        assert "Exact street address shared after claim" in offer_don["pickup_address"]

        # 5. NGO partially claims 6 portions; after claim, exact pickup address is revealed
        claim_res = await client.post(
            f"/api/v1/claims/donations/{donation_id}/claim",
            headers=rec_headers,
            json={"claimed_quantity": 6.0, "claimed_portions": 6, "transport_mode": "RECIPIENT_PICKUP"},
        )
        assert claim_res.status_code == 201

        detail_after_claim = await client.get(f"/api/v1/donations/{donation_id}", headers=rec_headers)
        assert detail_after_claim.status_code == 200
        assert "Flat 4B" in detail_after_claim.json()["pickup_address"]

        # 6. Reporting safety concern excludes remaining 6 portions from rescue offers
        report_res = await client.post(
            f"/api/v1/donations/{donation_id}/report",
            headers=rec_headers,
            json={
                "flag_type": "TEMPERATURE_CONCERN",
                "severity": "HIGH",
                "description": "Container lid appeared loose on inspection.",
            },
        )
        assert report_res.status_code == 201
        assert report_res.json()["safety_flag_count"] == 1

        offers_after_report = await client.get("/api/v1/rescue/offers", headers=rec_headers)
        assert offers_after_report.status_code == 200
        assert len(offers_after_report.json()) == 0

        # 7. Owner individual can view their own history and cancel remaining 6 portions cleanly
        my_list = await client.get("/api/v1/donations/", headers=ind_headers)
        assert my_list.status_code == 200
        assert len(my_list.json()) == 1
        cancel_res = await client.post(
            f"/api/v1/donations/{donation_id}/cancel",
            headers=ind_headers,
            json={"reason": "Withdrawn after safety check"},
        )
        assert cancel_res.status_code == 200
        assert cancel_res.json()["state"] == "CANCELLED"


def test_sqlite_migration_upgrades_legacy_donations_table():
    from sqlalchemy import create_engine, text
    from backend.app.core.database import migrate_schema_if_needed

    sync_engine = create_engine("sqlite:///:memory:")
    try:
        with sync_engine.begin() as conn:
            conn.execute(text("CREATE TABLE users (id VARCHAR(36) PRIMARY KEY)"))
            conn.execute(text("CREATE TABLE organizations (id VARCHAR(36) PRIMARY KEY)"))
            conn.execute(text("""
                CREATE TABLE donations (
                    id VARCHAR(36) PRIMARY KEY,
                    donor_org_id VARCHAR(36) NOT NULL,
                    created_by_user_id VARCHAR(36) NOT NULL,
                    title VARCHAR(200) NOT NULL,
                    food_category VARCHAR(50) NOT NULL,
                    veg_non_veg VARCHAR(20) NOT NULL,
                    total_quantity FLOAT NOT NULL,
                    available_quantity FLOAT NOT NULL,
                    claimed_quantity FLOAT NOT NULL,
                    unit VARCHAR(20) NOT NULL,
                    estimated_portions INTEGER NOT NULL,
                    preparation_timestamp DATETIME NOT NULL,
                    consume_by_timestamp DATETIME NOT NULL,
                    pickup_start_timestamp DATETIME NOT NULL,
                    pickup_end_timestamp DATETIME NOT NULL,
                    storage_condition_declared VARCHAR(50) NOT NULL,
                    allergens_declared JSON,
                    pickup_address TEXT NOT NULL,
                    latitude FLOAT NOT NULL,
                    longitude FLOAT NOT NULL,
                    donor_dropoff_possible BOOLEAN,
                    state VARCHAR(30) NOT NULL,
                    rescue_round INTEGER,
                    safety_flag_count INTEGER,
                    human_listing_confirmed BOOLEAN,
                    additional_notes TEXT,
                    created_at DATETIME,
                    updated_at DATETIME
                )
            """))
            conn.execute(text("""
                CREATE TABLE safety_flags (
                    id VARCHAR(36) PRIMARY KEY,
                    donation_id VARCHAR(36) NOT NULL,
                    flag_type VARCHAR(50) NOT NULL,
                    severity VARCHAR(20) NOT NULL,
                    is_resolved BOOLEAN
                )
            """))
            migrate_schema_if_needed(conn)
            cols = {row[1]: row for row in conn.execute(text("PRAGMA table_info('donations')")).fetchall()}
            assert cols["donor_org_id"][3] == 0  # now nullable!
            assert "donor_type" in cols
            assert "food_source_type" in cols
            assert "package_expiry_date" in cols
            sf_cols = {row[1] for row in conn.execute(text("PRAGMA table_info('safety_flags')")).fetchall()}
            assert "reported_by_user_id" in sf_cols
            assert "description" in sf_cols
    finally:
        sync_engine.dispose()


@pytest.mark.asyncio
async def test_three_donor_categories_and_conditional_fssai_enforcement():
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.drop_all)
        await conn.run_sync(Base.metadata.create_all)

    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as client:
        # 1. Business donor fails without 14-digit FSSAI, succeeds with 14-digit FSSAI
        res = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847211111",
            "password": "password123",
            "full_name": "Kochi Caterers",
            "role": "BUSINESS",
        })
        assert res.status_code == 201
        assert res.json()["role"] == "DONOR"
        assert res.json()["donor_category"] == "BUSINESS"
        biz_headers = {"Authorization": f"Bearer {res.json()['access_token']}"}

        bad_biz_org = await client.post("/api/v1/organizations/", headers=biz_headers, json={
            "name": "Malabar Event Caterers",
            "org_type": "CATERER",
            "role_type": "DONOR",
            "donor_category": "BUSINESS",
            "address_line1": "MG Road, Kochi",
            "city": "Kochi",
            "state": "Kerala",
            "pincode": "682016",
            "latitude": 9.97,
            "longitude": 76.28,
            "contact_phone": "+919847211111",
        })
        assert bad_biz_org.status_code == 400
        assert "14-digit FSSAI" in bad_biz_org.json()["detail"]

        good_biz_org = await client.post("/api/v1/organizations/", headers=biz_headers, json={
            "name": "Malabar Event Caterers",
            "org_type": "CATERER",
            "role_type": "DONOR",
            "donor_category": "BUSINESS",
            "fssai_license_number": "11322007000123",
            "address_line1": "MG Road, Kochi",
            "city": "Kochi",
            "state": "Kerala",
            "pincode": "682016",
            "latitude": 9.97,
            "longitude": 76.28,
            "contact_phone": "+919847211111",
        })
        assert good_biz_org.status_code == 201
        assert good_biz_org.json()["donor_category"] == "BUSINESS"
        assert "statutory legal" not in (good_biz_org.json()["compliance_notice"] or "").lower()

        # 2. Organization donor fails with invalid FSSAI, succeeds with 14-digit FSSAI
        res = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847222222",
            "password": "password123",
            "full_name": "Campus Annadanam Trust",
            "role": "ORGANIZATION",
        })
        assert res.status_code == 201
        assert res.json()["donor_category"] == "ORGANIZATION"
        org_headers = {"Authorization": f"Bearer {res.json()['access_token']}"}

        bad_org = await client.post("/api/v1/organizations/", headers=org_headers, json={
            "name": "Campus Annadanam Trust",
            "org_type": "TRUST",
            "role_type": "DONOR",
            "donor_category": "ORGANIZATION",
            "fssai_license_number": "12345",
            "address_line1": "Edappally, Kochi",
            "city": "Kochi",
            "state": "Kerala",
            "pincode": "682024",
            "latitude": 10.02,
            "longitude": 76.30,
            "contact_phone": "+919847222222",
        })
        assert bad_org.status_code == 400

        good_org = await client.post("/api/v1/organizations/", headers=org_headers, json={
            "name": "Campus Annadanam Trust",
            "org_type": "TRUST",
            "role_type": "DONOR",
            "donor_category": "ORGANIZATION",
            "fssai_license_number": "11322007000456",
            "address_line1": "Edappally, Kochi",
            "city": "Kochi",
            "state": "Kerala",
            "pincode": "682024",
            "latitude": 10.02,
            "longitude": 76.30,
            "contact_phone": "+919847222222",
        })
        assert good_org.status_code == 201
        assert good_org.json()["donor_category"] == "ORGANIZATION"

        # 3. Individual donor donates without FSSAI, coordinates masked until claim
        res = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847233333",
            "password": "password123",
            "full_name": "Lakshmi Menon",
            "role": "INDIVIDUAL",
        })
        assert res.status_code == 201
        ind_headers = {"Authorization": f"Bearer {res.json()['access_token']}"}
        now = datetime.now(timezone.utc)
        d_res = await client.post("/api/v1/donations/draft", headers=ind_headers, json={
            "title": "Homemade Puttu & Kadala",
            "food_category": "COOKED_MEALS",
            "food_source_type": "HOMEMADE",
            "veg_non_veg": "VEG",
            "total_quantity": 8.0,
            "unit": "PORTIONS",
            "estimated_portions": 8,
            "preparation_timestamp": (now - timedelta(hours=1)).isoformat(),
            "consume_by_timestamp": (now + timedelta(hours=3)).isoformat(),
            "pickup_start_timestamp": now.isoformat(),
            "pickup_end_timestamp": (now + timedelta(hours=2)).isoformat(),
            "storage_condition_declared": "AMBIENT",
            "allergens_declared": [],
            "pickup_address": "12B Sunshine Villas, Panampilly Nagar, Kochi",
            "latitude": 9.9637,
            "longitude": 76.2943,
        })
        assert d_res.status_code == 201
        d_id = d_res.json()["id"]
        assert d_res.json()["donor_category"] == "INDIVIDUAL"
        assert "does not constitute a statutory exemption" in d_res.json()["compliance_notice"]

        await client.post(
            f"/api/v1/donations/{d_id}/publish",
            headers=ind_headers,
            json={"human_confirmed": True, "safety_checklist_passed": True},
        )
        # Business donor inspecting public feed sees masked coords for individual listing
        pub_view = await client.get(f"/api/v1/donations/{d_id}", headers=biz_headers)
        assert pub_view.status_code == 200
        assert pub_view.json()["is_location_masked"] is True
        assert pub_view.json()["latitude"] == 9.96
        assert pub_view.json()["longitude"] == 76.29


@pytest.mark.asyncio
async def test_dual_channel_volunteer_verification_tasks_and_distribution_batches():
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.drop_all)
        await conn.run_sync(Base.metadata.create_all)

    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as client:
        now = datetime.now(timezone.utc)

        # Admin user promoted directly in the database
        a_res = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847300000",
            "password": "password123",
            "full_name": "Admin Dual",
            "role": "DONOR",
        })
        await _promote_to_admin(a_res.json()["user_id"])
        admin_headers = {"Authorization": f"Bearer {a_res.json()['access_token']}"}

        # Individual Donor creates a 20-portion home meal
        i_res = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847300001",
            "password": "password123",
            "full_name": "Householder Asha",
            "role": "INDIVIDUAL",
        })
        ind_headers = {"Authorization": f"Bearer {i_res.json()['access_token']}"}

        d_res = await client.post("/api/v1/donations/draft", headers=ind_headers, json={
            "title": "Homemade Vegetable Pulao",
            "food_category": "COOKED_MEALS",
            "food_source_type": "HOMEMADE",
            "veg_non_veg": "VEG",
            "total_quantity": 20.0,
            "unit": "PORTIONS",
            "estimated_portions": 20,
            "preparation_timestamp": (now - timedelta(hours=1)).isoformat(),
            "consume_by_timestamp": (now + timedelta(hours=4)).isoformat(),
            "pickup_start_timestamp": now.isoformat(),
            "pickup_end_timestamp": (now + timedelta(hours=3)).isoformat(),
            "storage_condition_declared": "AMBIENT",
            "allergens_declared": [],
            "pickup_address": "15C Vyttila Hub Road, Kochi",
            "latitude": 9.9675,
            "longitude": 76.3185,
        })
        assert d_res.status_code == 201
        don_id = d_res.json()["id"]
        pub = await client.post(
            f"/api/v1/donations/{don_id}/publish",
            headers=ind_headers,
            json={"human_confirmed": True, "safety_checklist_passed": True},
        )
        assert pub.status_code == 200

        # Two volunteers register
        v1 = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847300002",
            "password": "password123",
            "full_name": "Volunteer Arjun",
            "role": "VOLUNTEER",
        })
        v1_headers = {"Authorization": f"Bearer {v1.json()['access_token']}"}

        v2 = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847300003",
            "password": "password123",
            "full_name": "Volunteer Meenu",
            "role": "VOLUNTEER",
        })
        v2_headers = {"Authorization": f"Bearer {v2.json()['access_token']}"}

        # Submit volunteer profiles
        vp1 = await client.post("/api/v1/volunteers/profile", headers=v1_headers, json={
            "vehicle_type": "TWO_WHEELER",
            "max_carrying_capacity_kg": 15.0,
            "service_radius_km": 15.0,
            "current_lat": 9.97,
            "current_lon": 76.31,
            "id_document_type": "DRIVING_LICENSE",
            "id_document_url": "https://storage.foodbridge.in/dl1.pdf",
        })
        assert vp1.status_code == 201
        vp1_id = vp1.json()["id"]
        assert vp1.json()["verification_status"] == "PENDING"

        vp2 = await client.post("/api/v1/volunteers/profile", headers=v2_headers, json={
            "vehicle_type": "CAR",
            "max_carrying_capacity_kg": 30.0,
            "service_radius_km": 20.0,
            "current_lat": 9.97,
            "current_lon": 76.31,
            "id_document_type": "AADHAAR_REF",
            "id_document_url": "https://storage.foodbridge.in/dl2.pdf",
        })
        vp2_id = vp2.json()["id"]

        # Unverified volunteer blocked (403)
        blocked_tasks = await client.get("/api/v1/volunteers/tasks", headers=v1_headers)
        assert blocked_tasks.status_code == 403
        blocked_claim = await client.post(
            f"/api/v1/distributions/volunteer-claim/{don_id}",
            headers=v1_headers,
            json={"claimed_quantity": 10.0, "claimed_portions": 10},
        )
        assert blocked_claim.status_code == 403

        # Admin inspects queue & approves both volunteers
        vq = await client.get("/api/v1/admin/volunteers/queue", headers=admin_headers)
        assert vq.status_code == 200
        assert len(vq.json()) == 2
        for pid in [vp1_id, vp2_id]:
            rev = await client.post(
                f"/api/v1/admin/volunteers/{pid}/review",
                headers=admin_headers,
                json={"approved": True, "reviewer_notes": "License checked"},
            )
            assert rev.status_code == 200
            assert rev.json()["verification_status"] == "VERIFIED"

        # Verified volunteer claims 10 portions directly (creating Direct Allocation + Task)
        grp_res = await client.post("/api/v1/distributions/groups", headers=v1_headers, json={
            "name": "Vyttila Daily Wage Outreach",
            "area_label": "Vyttila Mobility Hub Area, Kochi",
            "community_type": "OUTREACH_POINT",
            "approximate_headcount": 20,
            "latitude": 9.968,
            "longitude": 76.320,
        })
        assert grp_res.status_code == 201
        grp_id = grp_res.json()["id"]

        vc = await client.post(
            f"/api/v1/distributions/volunteer-claim/{don_id}",
            headers=v1_headers,
            json={"claimed_quantity": 10.0, "claimed_portions": 10, "recipient_group_id": grp_id},
        )
        assert vc.status_code == 201
        alloc_id = vc.json()["id"]
        assert vc.json()["channel_type"] == "DIRECT_VOLUNTEER"

        # Before COLLECTED, batch logging must be refused (409)
        premature_batch = await client.post("/api/v1/distributions/batches", headers=v1_headers, json={
            "allocation_id": alloc_id,
            "recipient_group_id": grp_id,
            "quantity_distributed": 5.0,
            "estimated_portions": 5,
        })
        assert premature_batch.status_code == 409

        # Volunteer views tasks & progresses PICKUP_SCHEDULED -> COLLECTED
        vt = await client.get("/api/v1/volunteers/tasks", headers=v1_headers)
        assert vt.status_code == 200
        assert len(vt.json()) == 1
        task_id = vt.json()[0]["task_id"]

        st1 = await client.post(
            f"/api/v1/volunteers/tasks/{task_id}/status",
            headers=v1_headers,
            json={"status": "COLLECTED", "notes": "Collected insulated boxes"},
        )
        assert st1.status_code == 200
        assert st1.json()["collected_quantity"] == 10.0

        # Over-allocation batch (> 10.0) refused with 409
        too_big = await client.post("/api/v1/distributions/batches", headers=v1_headers, json={
            "allocation_id": alloc_id,
            "recipient_group_id": grp_id,
            "quantity_distributed": 12.0,
            "estimated_portions": 12,
        })
        assert too_big.status_code == 409

        # Valid 10.0 batch succeeds & confirms
        good_batch = await client.post("/api/v1/distributions/batches", headers=v1_headers, json={
            "allocation_id": alloc_id,
            "recipient_group_id": grp_id,
            "quantity_distributed": 10.0,
            "estimated_portions": 10,
            "notes": "Served hot to 10 community members",
        })
        assert good_batch.status_code == 201
        batch_id = good_batch.json()["id"]

        conf = await client.post(f"/api/v1/distributions/batches/{batch_id}/confirm", headers=v1_headers)
        assert conf.status_code == 200
        assert conf.json()["status"] == "CONFIRMED"

        # Donor monitors allocations across both channels
        don_allocs = await client.get(f"/api/v1/donations/{don_id}/allocations", headers=ind_headers)
        assert don_allocs.status_code == 200
        assert len(don_allocs.json()) == 1
        assert don_allocs.json()[0]["confirmed_quantity"] == 10.0
        assert len(don_allocs.json()[0]["batches"]) == 1

        # Admin monitors dual-channel summary
        summary = await client.get("/api/v1/admin/channels/summary", headers=admin_headers)
        assert summary.status_code == 200
        assert summary.json()["direct_volunteer"]["confirmed_quantity"] == 10.0
        assert summary.json()["verified_volunteers_count"] == 2


@pytest.mark.asyncio
async def test_confirmed_only_impact_and_db_notifications():
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.drop_all)
        await conn.run_sync(Base.metadata.create_all)

    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as client:
        now = datetime.now(timezone.utc)
        d_reg = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847500001",
            "password": "password123",
            "full_name": "Donor Impact",
            "role": "INDIVIDUAL",
        })
        d_headers = {"Authorization": f"Bearer {d_reg.json()['access_token']}"}
        draft = await client.post("/api/v1/donations/draft", headers=d_headers, json={
            "title": "Packaged Biscuit Cartons",
            "food_category": "PACKAGED_DRY",
            "food_source_type": "PACKAGED_UNOPENED",
            "is_unopened_packaged": True,
            "package_expiry_date": (now + timedelta(days=30)).isoformat(),
            "veg_non_veg": "VEG",
            "total_quantity": 25.0,
            "unit": "PORTIONS",
            "estimated_portions": 25,
            "preparation_timestamp": (now - timedelta(hours=1)).isoformat(),
            "consume_by_timestamp": (now + timedelta(hours=10)).isoformat(),
            "pickup_start_timestamp": now.isoformat(),
            "pickup_end_timestamp": (now + timedelta(hours=6)).isoformat(),
            "storage_condition_declared": "AMBIENT",
            "allergens_declared": ["GLUTEN"],
            "pickup_address": "Palayam Junction, Thiruvananthapuram",
            "latitude": 8.5060,
            "longitude": 76.9569,
        })
        don_id = draft.json()["id"]
        await client.post(
            f"/api/v1/donations/{don_id}/publish",
            headers=d_headers,
            json={"human_confirmed": True, "safety_checklist_passed": True},
        )

        # Register volunteer & approve directly via Admin
        a_res = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847500000",
            "password": "password123",
            "full_name": "Admin Impact",
            "role": "DONOR",
        })
        await _promote_to_admin(a_res.json()["user_id"])
        admin_headers = {"Authorization": f"Bearer {a_res.json()['access_token']}"}
        v_res = await client.post("/api/v1/auth/register", json={
            "phone_number": "+919847500002",
            "password": "password123",
            "full_name": "Volunteer Impact",
            "role": "VOLUNTEER",
        })
        v_headers = {"Authorization": f"Bearer {v_res.json()['access_token']}"}
        vp = await client.post("/api/v1/volunteers/profile", headers=v_headers, json={
            "vehicle_type": "TWO_WHEELER",
            "max_carrying_capacity_kg": 25.0,
            "service_radius_km": 15.0,
            "current_lat": 8.5060,
            "current_lon": 76.9569,
            "id_document_type": "DRIVING_LICENSE",
            "id_document_url": "https://storage.foodbridge.in/dl-imp.pdf",
        })
        await client.post(
            f"/api/v1/admin/volunteers/{vp.json()['id']}/review",
            headers=admin_headers,
            json={"approved": True, "reviewer_notes": "Verified"},
        )

        # Volunteer views ranked volunteer offers
        v_offers = await client.get("/api/v1/rescue/volunteer-offers", headers=v_headers)
        assert v_offers.status_code == 200
        assert len(v_offers.json()) == 1
        assert v_offers.json()[0]["donation"]["id"] == don_id

        # Volunteer creates group and claims 15 portions (NOT yet collected/confirmed)
        grp = await client.post("/api/v1/distributions/groups", headers=v_headers, json={
            "name": "Pattom Community Kitchen",
            "area_label": "Pattom, Thiruvananthapuram",
            "community_type": "COMMUNITY_KITCHEN",
            "approximate_headcount": 30,
        })
        grp_id = grp.json()["id"]
        vc = await client.post(
            f"/api/v1/distributions/volunteer-claim/{don_id}",
            headers=v_headers,
            json={"claimed_quantity": 15.0, "claimed_portions": 15, "recipient_group_id": grp_id},
        )
        alloc_id = vc.json()["id"]

        # Claiming alone MUST NOT increment confirmed impact!
        imp_before = (await client.get("/api/v1/impact/metrics", headers=admin_headers)).json()
        assert imp_before["allocated_kg"] == 6.0
        assert imp_before["confirmed_kg"] == 0.0
        assert imp_before["total_kg_rescued"] == 0.0
        assert imp_before["estimated_meals_rescued"] == 0

        # Collecting alone MUST NOT increment confirmed impact!
        tasks = (await client.get("/api/v1/volunteers/tasks", headers=v_headers)).json()
        await client.post(
            f"/api/v1/volunteers/tasks/{tasks[0]['task_id']}/status",
            headers=v_headers,
            json={"status": "COLLECTED"},
        )
        imp_collected = (await client.get("/api/v1/impact/metrics", headers=admin_headers)).json()
        assert imp_collected["collected_kg"] == 6.0
        assert imp_collected["confirmed_kg"] == 0.0

        # Recording + confirming batch increments confirmed impact cleanly
        batch = (await client.post("/api/v1/distributions/batches", headers=v_headers, json={
            "allocation_id": alloc_id,
            "recipient_group_id": grp_id,
            "quantity_distributed": 15.0,
            "estimated_portions": 15,
        })).json()
        await client.post(f"/api/v1/distributions/batches/{batch['id']}/confirm", headers=v_headers)

        imp_after = (await client.get("/api/v1/impact/metrics", headers=admin_headers)).json()
        assert imp_after["confirmed_kg"] == 6.0
        assert imp_after["direct_volunteer_confirmed_kg"] == 6.0
        assert imp_after["estimated_meals_rescued"] == 15

        # Notifications persisted to SQLite & mark-read works
        notifs = await client.get("/api/v1/notifications/", headers=v_headers)
        assert notifs.status_code == 200
        assert len(notifs.json()) >= 1
        first_id = notifs.json()[0]["id"]
        mark_res = await client.post(f"/api/v1/notifications/{first_id}/read", headers=v_headers)
        assert mark_res.status_code == 200
        assert mark_res.json()["is_read"] is True
