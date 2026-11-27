import asyncio
import os
import sys
from datetime import datetime, timedelta, timezone

# Ensure backend package is in python path
sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "../..")))

from backend.app.core.database import engine, Base, AsyncSessionLocal, migrate_schema_if_needed
from backend.app.core.security import hash_password
from backend.app.models.entities import (
    User,
    Organization,
    OrganizationVerification,
    RecipientProfile,
    Donation,
    DonationPhoto,
    DonationClaim,
    DonationTraceability,
    VolunteerProfile,
    RecipientGroup,
    DistributionTask,
    DistributionBatch,
    AuditLog,
)
from backend.app.services.rescue_engine import RescuePriorityEngine
from backend.app.services.notifications import NotificationHub


async def reset_database():
    print("🧹 [SIMULATED DATA] Dropping and recreating tables...")
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.drop_all)
        await conn.run_sync(Base.metadata.create_all)
        await conn.run_sync(migrate_schema_if_needed)
    print("✅ Database reset complete.")


async def run_kerala_demo():
    await reset_database()

    print("\n🌱 [SIMULATED DATA] Seeding Kerala Organizations (Kochi / Ernakulam)...")
    async with AsyncSessionLocal() as db:
        now = datetime.now(timezone.utc)

        # 1. Admin User
        admin_user = User(
            phone_number="+919847000000",
            email="admin@foodbridge.kerala.gov.in",
            password_hash=hash_password("admin123"),
            full_name="Deepa Nambiar (Food Safety Officer)",
            role="ADMIN",
        )
        db.add(admin_user)

        # 2. Donor: Grand Malabar Spice Restaurant (Marine Drive, Kochi)
        donor_user = User(
            phone_number="+919847011111",
            email="manager@malabarspice.in",
            password_hash=hash_password("donor123"),
            full_name="Chef Ramesh Pillai",
            role="DONOR",
            donor_category="BUSINESS",
        )
        db.add(donor_user)
        await db.flush()

        donor_org = Organization(
            owner_user_id=donor_user.id,
            name="Grand Malabar Spice Restaurant",
            org_type="RESTAURANT",
            role_type="DONOR",
            donor_category="BUSINESS",
            fssai_license_number="11322007000888",
            address_line1="Shanmugham Road, Marine Drive",
            city="Kochi",
            state="Kerala",
            pincode="682011",
            latitude=9.9816,
            longitude=76.2798,
            contact_phone="+919847011111",
            operating_hours_start="07:00",
            operating_hours_end="23:30",
            verification_status="VERIFIED",
        )
        db.add(donor_org)

        # 3. Recipient A: Snehabhavan Children's Shelter (Kaloor, Kochi - 3.2 km away)
        rec_a_user = User(
            phone_number="+919847022222",
            email="director@snehabhavan.org",
            password_hash=hash_password("shelter123"),
            full_name="Sister Mary Grace",
            role="RECIPIENT",
        )
        db.add(rec_a_user)
        await db.flush()

        rec_a_org = Organization(
            owner_user_id=rec_a_user.id,
            name="Snehabhavan Children's Shelter",
            org_type="SHELTER",
            role_type="RECIPIENT",
            darpan_registration_id="KL/2021/0289110",
            address_line1="St. Antony Road, Kaloor",
            city="Kochi",
            state="Kerala",
            pincode="682017",
            latitude=9.9984,
            longitude=76.2921,
            contact_phone="+919847022222",
            verification_status="VERIFIED",
        )
        db.add(rec_a_org)
        await db.flush()

        rec_a_profile = RecipientProfile(
            organization_id=rec_a_org.id,
            daily_expected_demand_meals=120,
            daily_meals_received_today=20,
            meals_received_past_7_days=140,
            max_storage_capacity_kg=200.0,
            current_storage_utilized_kg=30.0,
            has_cold_storage=True,
            accepts_non_veg=True,
            service_radius_km=15.0,
            historical_claims_completed=28,
            historical_claims_cancelled=1,
        )
        db.add(rec_a_profile)

        # 4. Recipient B: Ashraya Senior Care & Kitchen (Ravipuram, Kochi - 2.8 km away)
        rec_b_user = User(
            phone_number="+919847033333",
            email="care@ashraya.org",
            password_hash=hash_password("ashraya123"),
            full_name="Dr. K. G. Menon",
            role="RECIPIENT",
        )
        db.add(rec_b_user)
        await db.flush()

        rec_b_org = Organization(
            owner_user_id=rec_b_user.id,
            name="Ashraya Senior Care Home",
            org_type="COMMUNITY_KITCHEN",
            role_type="RECIPIENT",
            darpan_registration_id="KL/2019/0154332",
            address_line1="Ravipuram Road, MG Road South",
            city="Kochi",
            state="Kerala",
            pincode="682016",
            latitude=9.9620,
            longitude=76.2890,
            contact_phone="+919847033333",
            verification_status="VERIFIED",
        )
        db.add(rec_b_org)
        await db.flush()

        rec_b_profile = RecipientProfile(
            organization_id=rec_b_org.id,
            daily_expected_demand_meals=80,
            daily_meals_received_today=10,
            meals_received_past_7_days=180,
            max_storage_capacity_kg=120.0,
            current_storage_utilized_kg=25.0,
            has_cold_storage=True,
            accepts_non_veg=True,
            service_radius_km=10.0,
            historical_claims_completed=19,
            historical_claims_cancelled=0,
        )
        db.add(rec_b_profile)

        # 5. Recipient C: Karunya Food Bank (Edappally, Kochi - 6.5 km away)
        rec_c_user = User(
            phone_number="+919847044444",
            email="contact@karunyafoodbank.in",
            password_hash=hash_password("karunya123"),
            full_name="Abdul Rasheed",
            role="RECIPIENT",
        )
        db.add(rec_c_user)
        await db.flush()

        rec_c_org = Organization(
            owner_user_id=rec_c_user.id,
            name="Karunya Community Food Bank",
            org_type="FOOD_BANK",
            role_type="RECIPIENT",
            darpan_registration_id="KL/2022/0311200",
            address_line1="Toll Junction, Edappally",
            city="Kochi",
            state="Kerala",
            pincode="682024",
            latitude=10.0240,
            longitude=76.3080,
            contact_phone="+919847044444",
            verification_status="VERIFIED",
        )
        db.add(rec_c_org)
        await db.flush()

        rec_c_profile = RecipientProfile(
            organization_id=rec_c_org.id,
            daily_expected_demand_meals=150,
            daily_meals_received_today=40,
            meals_received_past_7_days=250,
            max_storage_capacity_kg=300.0,
            current_storage_utilized_kg=60.0,
            has_cold_storage=True,
            accepts_non_veg=True,
            service_radius_km=20.0,
            historical_claims_completed=45,
            historical_claims_cancelled=2,
        )
        db.add(rec_c_profile)

        # 6. Recipient D: Hope Haven (Thevara, Kochi - 4.1 km away)
        rec_d_user = User(
            phone_number="+919847055555",
            email="admin@hopehaven.org",
            password_hash=hash_password("haven123"),
            full_name="Mathew Varghese",
            role="RECIPIENT",
        )
        db.add(rec_d_user)
        await db.flush()

        rec_d_org = Organization(
            owner_user_id=rec_d_user.id,
            name="Hope Haven Transit Shelter",
            org_type="SHELTER",
            role_type="RECIPIENT",
            darpan_registration_id="KL/2023/0445500",
            address_line1="Ferry Road, Thevara",
            city="Kochi",
            state="Kerala",
            pincode="682013",
            latitude=9.9320,
            longitude=76.2990,
            contact_phone="+919847055555",
            verification_status="VERIFIED",
        )
        db.add(rec_d_org)
        await db.flush()

        rec_d_profile = RecipientProfile(
            organization_id=rec_d_org.id,
            daily_expected_demand_meals=50,
            daily_meals_received_today=15,
            meals_received_past_7_days=90,
            max_storage_capacity_kg=80.0,
            current_storage_utilized_kg=20.0,
            has_cold_storage=True,
            accepts_non_veg=True,
            service_radius_km=10.0,
            historical_claims_completed=12,
            historical_claims_cancelled=1,
        )
        db.add(rec_d_profile)

        # 7. Individual Household Donor: Meera Nair (Panampilly Nagar, Kochi)
        individual_user = User(
            phone_number="+919847066666",
            email="meera.nair@keralahome.in",
            password_hash=hash_password("home123"),
            full_name="Meera Nair",
            role="INDIVIDUAL",
        )
        db.add(individual_user)

        await db.commit()
        print("✅ Registered 1 Business Donor, 1 Individual Donor, and 4 Verified Recipient Organizations in Kochi.")

        # ==========================================
        # STEP 1: CREATE 100-PORTION DONATION
        # ==========================================
        print("\n🍲 [STEP 1] Donor creates 100-portion banquet surplus donation...")
        donation = Donation(
            donor_org_id=donor_org.id,
            created_by_user_id=donor_user.id,
            title="Surplus Kerala Vegetable Biryani & Soya Kurma",
            food_category="COOKED_MEALS",
            veg_non_veg="VEG",
            total_quantity=100.0,
            available_quantity=100.0,
            claimed_quantity=0.0,
            unit="PORTIONS",
            estimated_portions=100,
            preparation_timestamp=now - timedelta(hours=2),
            consume_by_timestamp=now + timedelta(hours=3),  # 3 hours remaining!
            pickup_start_timestamp=now,
            pickup_end_timestamp=now + timedelta(hours=2),
            storage_condition_declared="HEATED_WARMER",
            allergens_declared=["DAIRY", "NUTS"],
            pickup_address="Grand Malabar Spice, Shanmugham Road, Marine Drive, Kochi",
            latitude=9.9816,
            longitude=76.2798,
            state="AVAILABLE",
            human_listing_confirmed=True,
            additional_notes="Prepared for evening wedding banquet. Packed safely in stainless steel insulated chafing trays.",
        )
        db.add(donation)
        await db.flush()

        # Add trace
        trace = DonationTraceability(
            donation_id=donation.id,
            full_trace_log=[
                {
                    "timestamp": now.isoformat(),
                    "event": "DONATION_PUBLISHED",
                    "actor_name": donor_user.full_name,
                    "quantity": 100.0,
                    "unit": "PORTIONS",
                    "human_confirmed": True,
                }
            ],
        )
        db.add(trace)
        await db.commit()
        await db.refresh(donation)
        print(f"✅ Published Donation #{donation.id[:8]} with Total: {donation.total_quantity} portions.")

        # ==========================================
        # STEP 2: RESCUE ENGINE RANKING
        # ==========================================
        print("\n⚖️ [STEP 2] Running Rescue Priority Engine to rank eligible recipients...")
        candidates = [
            (rec_a_org, rec_a_profile),
            (rec_b_org, rec_b_profile),
            (rec_c_org, rec_c_profile),
            (rec_d_org, rec_d_profile),
        ]
        ranked_offers = RescuePriorityEngine.rank_recipients(donation, candidates, current_time=now)
        for i, offer in enumerate(ranked_offers, 1):
            print(f"   Rank #{i}: {offer.recipient_org.name} | Score: {offer.score:.4f} | Dist: {offer.distance_km} km ({offer.transit_minutes} min)")
            print(f"           Explanation: {offer.explanation}")

        # ==========================================
        # STEP 3: THREE PARTIAL CLAIMS (40 + 35 + 25 = 100)
        # ==========================================
        print("\n📦 [STEP 3] Executing 3 sequential partial claims...")

        # Claim 1: Snehabhavan (40 portions)
        print("   -> Recipient A (Snehabhavan) claiming 40 portions...")
        donation.available_quantity -= 40.0
        donation.claimed_quantity += 40.0
        donation.state = "PARTIALLY_CLAIMED"
        claim_1 = DonationClaim(
            donation_id=donation.id,
            recipient_org_id=rec_a_org.id,
            claimed_by_user_id=rec_a_user.id,
            claimed_quantity=40.0,
            claimed_portions=40,
            claim_status="CLAIMED",
            transport_mode="RECIPIENT_PICKUP",
            estimated_pickup_time=now + timedelta(minutes=45),
        )
        db.add(claim_1)
        await db.commit()
        print(f"      Success! Claimed: 40 portions. Remaining: {donation.available_quantity} portions.")

        # Claim 2: Ashraya Senior Care (35 portions)
        print("   -> Recipient B (Ashraya Senior Care) claiming 35 portions...")
        donation.available_quantity -= 35.0
        donation.claimed_quantity += 35.0
        donation.state = "PARTIALLY_CLAIMED"
        claim_2 = DonationClaim(
            donation_id=donation.id,
            recipient_org_id=rec_b_org.id,
            claimed_by_user_id=rec_b_user.id,
            claimed_quantity=35.0,
            claimed_portions=35,
            claim_status="CLAIMED",
            transport_mode="RECIPIENT_PICKUP",
            estimated_pickup_time=now + timedelta(minutes=60),
        )
        db.add(claim_2)
        await db.commit()
        print(f"      Success! Claimed: 35 portions. Remaining: {donation.available_quantity} portions.")

        # Claim 3: Karunya Food Bank (25 portions)
        print("   -> Recipient C (Karunya Food Bank) claiming remaining 25 portions...")
        donation.available_quantity -= 25.0
        donation.claimed_quantity += 25.0
        donation.state = "CLAIMED"  # Available is now 0!
        claim_3 = DonationClaim(
            donation_id=donation.id,
            recipient_org_id=rec_c_org.id,
            claimed_by_user_id=rec_c_user.id,
            claimed_quantity=25.0,
            claimed_portions=25,
            claim_status="CLAIMED",
            transport_mode="RECIPIENT_PICKUP",
            estimated_pickup_time=now + timedelta(minutes=75),
        )
        db.add(claim_3)
        await db.commit()
        print(f"      Success! Claimed: 25 portions. Remaining: {donation.available_quantity} portions (State: {donation.state}).")

        # ==========================================
        # STEP 4: 4TH CLAIM ATTEMPT REFUSAL
        # ==========================================
        print("\n🚫 [STEP 4] 4th Recipient (Hope Haven) attempts to claim 15 portions...")
        requested_qty = 15.0
        if requested_qty > donation.available_quantity:
            print(f"   [BACKEND REFUSAL CODE 409 CONFLICT]")
            print(f"   ❌ Claim Refused: Requested {requested_qty} portions, but available is {donation.available_quantity} portions.")
            print(f"   🛡️ Invariant Maintained: total_claimed ({donation.claimed_quantity}) <= total_quantity ({donation.total_quantity}).")

        print("\n🏠 [STEP 5] Seeding Individual Household Donation (Meera Nair, Panampilly Nagar)...")
        home_donation = Donation(
            donor_org_id=None,
            created_by_user_id=individual_user.id,
            donor_type="INDIVIDUAL",
            donor_category="INDIVIDUAL",
            food_source_type="HOMEMADE",
            donor_display_label="Household Donor • Panampilly Nagar, Kochi",
            title="Home-Prepared Appam & Coconut Vegetable Stew",
            food_category="COOKED_MEALS",
            veg_non_veg="VEG",
            total_quantity=12.0,
            available_quantity=12.0,
            claimed_quantity=0.0,
            unit="PORTIONS",
            estimated_portions=12,
            preparation_timestamp=now - timedelta(hours=1),
            consume_by_timestamp=now + timedelta(hours=4),
            pickup_start_timestamp=now,
            pickup_end_timestamp=now + timedelta(hours=3),
            storage_condition_declared="AMBIENT",
            allergens_declared=[],
            pickup_address="Flat 4B, Green Meadows, Panampilly Nagar, Kochi",
            latitude=9.9635,
            longitude=76.2940,
            donor_dropoff_possible=True,
            state="AVAILABLE",
            human_listing_confirmed=True,
            additional_notes="Freshly cooked at home for family gathering, kept covered in food-grade steel containers.",
        )
        db.add(home_donation)
        await db.flush()
        db.add(
            DonationTraceability(
                donation_id=home_donation.id,
                full_trace_log=[
                    {
                        "timestamp": now.isoformat(),
                        "event": "DONATION_PUBLISHED",
                        "actor_id": individual_user.id,
                        "donor_type": "INDIVIDUAL",
                        "food_source_type": "HOMEMADE",
                        "human_confirmed": True,
                    }
                ],
            )
        )
        await db.commit()
        print(f"✅ Seeded Household Donation #{home_donation.id[:8]} ({home_donation.title}).")

        # ==========================================
        # STEP 6: VOLUNTEERS, RECIPIENT GROUPS & DUAL-CHANNEL SEED
        # ==========================================
        print("\n🚴 [STEP 6] Seeding Verified & Pending Volunteers + Privacy-Safe Recipient Groups...")
        vol_verified_user = User(
            phone_number="+919847077777",
            email="volunteer@foodbridge.in",
            password_hash=hash_password("vol123"),
            full_name="Arjun Menon",
            role="VOLUNTEER",
        )
        vol_pending_user = User(
            phone_number="+919847088888",
            email="pendingvol@foodbridge.in",
            password_hash=hash_password("vol123"),
            full_name="Lakshmi Krishnan",
            role="VOLUNTEER",
        )
        db.add(vol_verified_user)
        db.add(vol_pending_user)
        await db.flush()

        db.add(
            VolunteerProfile(
                user_id=vol_verified_user.id,
                vehicle_type="TWO_WHEELER",
                max_carrying_capacity_kg=30.0,
                is_available=True,
                current_lat=9.9740,
                current_lon=76.2880,
                verification_status="VERIFIED",
                id_document_type="DRIVING_LICENSE",
                id_document_url="https://storage.foodbridge.in/volunteers/kl07-dl-4444.pdf",
                service_radius_km=15.0,
                completed_distributions_count=14,
                reliability_score=0.97,
                reviewed_by_admin_id=admin_user.id,
                reviewed_at=now - timedelta(days=3),
            )
        )
        db.add(
            VolunteerProfile(
                user_id=vol_pending_user.id,
                vehicle_type="CAR",
                max_carrying_capacity_kg=60.0,
                is_available=True,
                current_lat=10.0150,
                current_lon=76.3400,
                verification_status="PENDING",
                id_document_type="AADHAAR_REF",
                id_document_url="https://storage.foodbridge.in/volunteers/pending-5555.pdf",
                service_radius_km=20.0,
            )
        )

        group_south = RecipientGroup(
            name="Ernakulam South Community Kitchen",
            area_label="Ernakulam South Junction Area, Kochi",
            community_type="COMMUNITY_KITCHEN",
            managed_by_org_id=rec_a_org.id,
            approximate_headcount=45,
            dietary_notes="Veg preferred; zero nut-allergen meals.",
            latitude=9.9692,
            longitude=76.2904,
        )
        group_harbour = RecipientGroup(
            name="Mattancherry Night Shelter Outreach",
            area_label="Mattancherry Ferry Road, West Kochi",
            community_type="OUTREACH_POINT",
            managed_by_org_id=None,
            approximate_headcount=30,
            dietary_notes="Balanced warm dinner portions.",
            latitude=9.9578,
            longitude=76.2590,
        )
        db.add(group_south)
        db.add(group_harbour)
        await db.flush()

        # Mark Snehabhavan Claim #1 as delivered & confirmed via community batch for accurate initial metrics
        claim_1.claim_status = "DELIVERED"
        claim_1.collected_quantity = 40.0
        claim_1.delivered_quantity = 40.0
        claim_1.confirmed_quantity = 40.0
        claim_1.handover_accepted = True
        claim_1.handover_verified_at = now - timedelta(minutes=10)

        db.add(
            DistributionBatch(
                allocation_id=claim_1.id,
                recipient_group_id=group_south.id,
                quantity_distributed=40.0,
                estimated_portions=40,
                status="CONFIRMED",
                notes="Hot biryani trays verified at 68C and served at Ernakulam South Community Kitchen.",
                confirmed_at=now - timedelta(minutes=5),
                confirmed_by_user_id=rec_a_user.id,
            )
        )

        # Seed Direct Volunteer Allocation + Task on portion of Home-Prepared Appam & Stew
        home_donation.available_quantity = 6.0
        home_donation.claimed_quantity = 6.0
        home_donation.state = "PARTIALLY_CLAIMED"
        direct_claim = DonationClaim(
            donation_id=home_donation.id,
            recipient_org_id=None,
            claimed_by_user_id=vol_verified_user.id,
            channel_type="DIRECT_VOLUNTEER",
            volunteer_user_id=vol_verified_user.id,
            claimed_quantity=6.0,
            claimed_portions=6,
            collected_quantity=6.0,
            delivered_quantity=0.0,
            confirmed_quantity=0.0,
            claim_status="COLLECTED",
            transport_mode="DIRECT_VOLUNTEER",
            pickup_verified_at=now - timedelta(minutes=8),
        )
        db.add(direct_claim)
        await db.flush()

        direct_task = DistributionTask(
            claim_id=direct_claim.id,
            channel_type="DIRECT_VOLUNTEER",
            volunteer_user_id=vol_verified_user.id,
            status="COLLECTED",
            pickup_lat=home_donation.latitude,
            pickup_lon=home_donation.longitude,
            dropoff_lat=group_harbour.latitude,
            dropoff_lon=group_harbour.longitude,
            pickup_address=home_donation.pickup_address,
            dropoff_label=group_harbour.name,
            distance_km=4.1,
            accepted_at=now - timedelta(minutes=15),
            collected_at=now - timedelta(minutes=8),
        )
        db.add(direct_task)
        await db.commit()
        print("✅ Seeded dual-channel volunteers, community recipient groups, confirmed NGO batch, and direct volunteer task.")

        print("\n🎉 Demonstration complete. Database is populated with realistic Kochi demo data.")


if __name__ == "__main__":
    asyncio.run(run_kerala_demo())
