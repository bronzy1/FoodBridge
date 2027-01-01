import asyncio
import os
import secrets
import sys
from datetime import datetime, timedelta, timezone

# Ensure backend package is in python path
sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "../..")))

from backend.app.core.config import settings
from backend.app.core.database import engine, Base, AsyncSessionLocal, migrate_schema_if_needed
from backend.app.core.security import hash_password
from backend.app.models.entities import (
    User,
    Organization,
    RecipientProfile,
    IndividualRecipientProfile,
    Donation,
    DonationClaim,
    DonationTraceability,
    SafetyFlag,
    VolunteerProfile,
    RecipientGroup,
    DistributionTask,
    DistributionBatch,
    StatusEvent,
    AdminAction,
)
from backend.app.services.rescue_engine import RescuePriorityEngine


async def reset_database():
    # Guard against wiping hosted PostgreSQL databases by accident.
    if engine.dialect.name != "sqlite" and os.getenv("ALLOW_DATABASE_RESET") != "1":
        raise SystemExit(
            "Refusing to reset a non-SQLite database. "
            "Set ALLOW_DATABASE_RESET=1 only when you intend to replace all hosted data."
        )
    print("🧹 [SAMPLE / SIMULATED DATA] Dropping and recreating tables...")
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.drop_all)
        await conn.run_sync(Base.metadata.create_all)
        await conn.run_sync(migrate_schema_if_needed)
    print("✅ Database reset complete.")


def _resolve_demo_admin_password() -> str:
    """Use the operator-provided password, or generate a private one in production."""
    configured = (os.getenv("DEMO_ADMIN_PASSWORD") or "").strip()
    if configured:
        return configured
    if settings.ENVIRONMENT.lower() in {"production", "prod"}:
        generated = secrets.token_urlsafe(12)
        print(
            "[SAMPLE / SIMULATED DATA] Generated production demo admin password for "
            f"+919847000000: {generated} (set DEMO_ADMIN_PASSWORD to choose your own)."
        )
        return generated
    return "admin123"


async def run_kerala_demo():
    await reset_database()

    print("\n🌱 [SAMPLE / SIMULATED DATA] Seeding Thiruvananthapuram, Kerala demo records...")
    admin_password = _resolve_demo_admin_password()
    async with AsyncSessionLocal() as db:
        now = datetime.now(timezone.utc)

        # 1. Admin User: Nithya Rajendran (Thiruvananthapuram)
        admin_user = User(
            phone_number="+919847000000",
            email="nithya.rajendran@foodbridge-demo.in",
            password_hash=hash_password(admin_password),
            full_name="Nithya Rajendran",
            role="ADMIN",
        )
        db.add(admin_user)

        # 2. Donor: Anjali Menon — Azad Hotel & Bakery, Palayam, Thiruvananthapuram
        donor_user = User(
            phone_number="+919847011111",
            email="anjali.menon@azadpalayam-demo.in",
            password_hash=hash_password("donor123"),
            full_name="Anjali Menon",
            role="DONOR",
            donor_category="BUSINESS",
        )
        db.add(donor_user)
        await db.flush()

        donor_org = Organization(
            owner_user_id=donor_user.id,
            name="Azad Hotel & Bakery, Palayam",
            org_type="RESTAURANT",
            role_type="DONOR",
            donor_category="BUSINESS",
            fssai_license_number="11322007000888",
            address_line1="University Road, Palayam",
            city="Thiruvananthapuram",
            state="Kerala",
            pincode="695034",
            latitude=8.5060,
            longitude=76.9569,
            contact_phone="+919847011111",
            operating_hours_start="07:00",
            operating_hours_end="23:00",
            verification_status="VERIFIED",
        )
        db.add(donor_org)

        # 3. Recipient Org A: Karunalayam Trust, Pattom — Fr. Mathews George
        rec_a_user = User(
            phone_number="+919847022222",
            email="mathews.george@karunalayam-demo.in",
            password_hash=hash_password("shelter123"),
            full_name="Fr. Mathews George",
            role="RECIPIENT",
        )
        db.add(rec_a_user)
        await db.flush()

        rec_a_org = Organization(
            owner_user_id=rec_a_user.id,
            name="Karunalayam Trust, Pattom",
            org_type="SHELTER",
            role_type="RECIPIENT",
            darpan_registration_id="KL/2021/0289110",
            address_line1="Kesavadasapuram Road, Pattom",
            city="Thiruvananthapuram",
            state="Kerala",
            pincode="695004",
            latitude=8.5241,
            longitude=76.9366,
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

        # 4. Recipient Org B: Kowdiar Community Care Kitchen
        rec_b_user = User(
            phone_number="+919847033333",
            email="care@kowdiarkitchen-demo.in",
            password_hash=hash_password("ashraya123"),
            full_name="Suresh Nair",
            role="RECIPIENT",
        )
        db.add(rec_b_user)
        await db.flush()

        rec_b_org = Organization(
            owner_user_id=rec_b_user.id,
            name="Kowdiar Community Care Kitchen",
            org_type="COMMUNITY_KITCHEN",
            role_type="RECIPIENT",
            darpan_registration_id="KL/2019/0154332",
            address_line1="Tutors Lane, Kowdiar",
            city="Thiruvananthapuram",
            state="Kerala",
            pincode="695003",
            latitude=8.5246,
            longitude=76.9598,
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
            service_radius_km=12.0,
            historical_claims_completed=19,
            historical_claims_cancelled=0,
        )
        db.add(rec_b_profile)

        # 5. Recipient Org C: Kazhakkoottam Food Bank
        rec_c_user = User(
            phone_number="+919847044444",
            email="contact@kazhakfoodbank-demo.in",
            password_hash=hash_password("karunya123"),
            full_name="Abdul Rasheed",
            role="RECIPIENT",
        )
        db.add(rec_c_user)
        await db.flush()

        rec_c_org = Organization(
            owner_user_id=rec_c_user.id,
            name="Kazhakkoottam Community Food Bank",
            org_type="FOOD_BANK",
            role_type="RECIPIENT",
            darpan_registration_id="KL/2022/0311200",
            address_line1="NH Bypass Junction, Kazhakkoottam",
            city="Thiruvananthapuram",
            state="Kerala",
            pincode="695582",
            latitude=8.5686,
            longitude=76.8731,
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

        # 6. Individual Household Donor: Vineeth Krishnan (Kowdiar, Thiruvananthapuram)
        individual_user = User(
            phone_number="+919847066666",
            email="vineeth.krishnan@kowdiar-demo.in",
            password_hash=hash_password("home123"),
            full_name="Vineeth Krishnan",
            role="INDIVIDUAL",
        )
        db.add(individual_user)

        # 7. Private Individual Recipient: Meenu Suresh (Kazhakkoottam — NO public directory!)
        ind_rec_user = User(
            phone_number="+919847099111",
            email="meenu.suresh@private-demo.in",
            password_hash=hash_password("recipient123"),
            full_name="Meenu Suresh",
            role="INDIVIDUAL_RECIPIENT",
        )
        db.add(ind_rec_user)
        await db.flush()

        ind_rec_profile = IndividualRecipientProfile(
            user_id=ind_rec_user.id,
            eligibility_status="VERIFIED",
            approximate_area="Kazhakkoottam, Thiruvananthapuram",
            exact_address_private="TC 14/228, Green Valley Lane, Kazhakkoottam (demo masked)",
            contact_phone_private="+919847099111",
            preferred_latitude=8.5686,
            preferred_longitude=76.8731,
            service_radius_km=15.0,
            delivery_preferences={
                "veg_only": True,
                "pickup_or_delivery": "DELIVERY_PREFERRED",
                "preferred_window": "18:00-20:00",
                "forbidden_allergens": [],
                "max_portions": 4,
            },
            consent_accepted=True,
            consent_accepted_at=now - timedelta(days=2),
            verification_notes="Sample/simulated eligibility review for prototype demonstration.",
            reviewed_by_admin_id=admin_user.id,
            reviewed_at=now - timedelta(days=1),
            is_simulated=True,
        )
        db.add(ind_rec_profile)

        # 8. Volunteers: Biju Thomas (verified) & Kavya Nair (pending)
        vol_verified_user = User(
            phone_number="+919847077777",
            email="biju.thomas@foodbridge-demo.in",
            password_hash=hash_password("vol123"),
            full_name="Biju Thomas",
            role="VOLUNTEER",
        )
        vol_pending_user = User(
            phone_number="+919847088888",
            email="kavya.nair@foodbridge-demo.in",
            password_hash=hash_password("vol123"),
            full_name="Kavya Nair",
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
                current_lat=8.5241,
                current_lon=76.9366,
                verification_status="VERIFIED",
                id_document_type="DRIVING_LICENSE",
                id_document_url="https://storage.foodbridge.in/volunteers/kl01-dl-4444.pdf",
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
                current_lat=8.5500,
                current_lon=76.9100,
                verification_status="PENDING",
                id_document_type="AADHAAR_REF",
                id_document_url="https://storage.foodbridge.in/volunteers/pending-5555.pdf",
                service_radius_km=20.0,
            )
        )

        # Community outreach groups (anonymized, no individual resident PII)
        group_east_fort = RecipientGroup(
            name="East Fort Transit Outreach Point",
            area_label="East Fort Bus Stand Area, Thiruvananthapuram",
            community_type="OUTREACH_POINT",
            managed_by_org_id=rec_a_org.id,
            approximate_headcount=45,
            dietary_notes="Veg preferred; zero nut-allergen meals.",
            latitude=8.4830,
            longitude=76.9476,
        )
        group_kazhak = RecipientGroup(
            name="Kazhakkoottam Evening Kitchen",
            area_label="Near Technopark Phase 1 Gate, Kazhakkoottam",
            community_type="COMMUNITY_KITCHEN",
            managed_by_org_id=rec_c_org.id,
            approximate_headcount=35,
            dietary_notes="Balanced warm dinner portions.",
            latitude=8.5581,
            longitude=76.8816,
        )
        db.add(group_east_fort)
        db.add(group_kazhak)
        await db.commit()

        # ==========================================
        # DONATION 1: Organization-only surplus (Azad Hotel & Bakery, Palayam)
        # ==========================================
        donation_org = Donation(
            donor_org_id=donor_org.id,
            created_by_user_id=donor_user.id,
            donor_type="DONOR",
            donor_category="BUSINESS",
            food_source_type="COMMERCIAL_PREPARED",
            donor_display_label="Azad Hotel & Bakery, Palayam",
            title="Surplus Vegetable Biryani & Kurma",
            food_category="COOKED_MEALS",
            veg_non_veg="VEG",
            total_quantity=100.0,
            available_quantity=35.0,
            claimed_quantity=65.0,
            unit="PORTIONS",
            estimated_portions=100,
            preparation_timestamp=now - timedelta(hours=2),
            consume_by_timestamp=now + timedelta(hours=3),
            pickup_start_timestamp=now,
            pickup_end_timestamp=now + timedelta(hours=2),
            storage_condition_declared="HEATED_WARMER",
            allergens_declared=["DAIRY", "NUTS"],
            pickup_address="Azad Hotel & Bakery, University Road, Palayam, Thiruvananthapuram",
            latitude=8.5060,
            longitude=76.9569,
            allowed_pathways="ORGANIZATION",
            is_simulated=True,
            state="PARTIALLY_CLAIMED",
            human_listing_confirmed=True,
            additional_notes="Sample/simulated banquet surplus kept in insulated stainless steel trays.",
        )
        db.add(donation_org)
        await db.flush()

        # Rules-based ranking preview
        ranked = RescuePriorityEngine.rank_recipients(
            donation_org,
            [(rec_a_org, rec_a_profile), (rec_b_org, rec_b_profile), (rec_c_org, rec_c_profile)],
            current_time=now,
        )
        for i, offer in enumerate(ranked, 1):
            print(f"   Rules-based Rank #{i}: {offer.recipient_org.name} | Score: {offer.score:.4f} | {offer.distance_km} km")

        # Claim 1 (DELIVERED — counted in impact!)
        claim_delivered = DonationClaim(
            donation_id=donation_org.id,
            recipient_org_id=rec_a_org.id,
            claimed_by_user_id=rec_a_user.id,
            channel_type="NGO_DISTRIBUTION",
            recipient_pathway="ORGANIZATION",
            claimed_quantity=40.0,
            claimed_portions=40,
            collected_quantity=40.0,
            delivered_quantity=40.0,
            confirmed_quantity=40.0,
            claim_status="DELIVERED",
            transport_mode="RECIPIENT_PICKUP",
            handover_accepted=True,
            verifier_role="RECIPIENT",
            verified_by_name="Fr. Mathews George",
            handover_verified_at=now - timedelta(minutes=10),
            is_simulated=True,
        )
        db.add(claim_delivered)
        await db.flush()

        db.add(
            DistributionBatch(
                allocation_id=claim_delivered.id,
                recipient_group_id=group_east_fort.id,
                quantity_distributed=40.0,
                estimated_portions=40,
                status="CONFIRMED",
                notes="Sample/simulated confirmed delivery at East Fort Transit Outreach Point.",
                confirmed_at=now - timedelta(minutes=5),
                confirmed_by_user_id=rec_a_user.id,
            )
        )

        # Claim 2 (CLAIMED / pending pickup — NOT counted in delivered impact!)
        claim_pending = DonationClaim(
            donation_id=donation_org.id,
            recipient_org_id=rec_b_org.id,
            claimed_by_user_id=rec_b_user.id,
            channel_type="NGO_DISTRIBUTION",
            recipient_pathway="ORGANIZATION",
            claimed_quantity=25.0,
            claimed_portions=25,
            claim_status="CLAIMED",
            transport_mode="RECIPIENT_PICKUP",
            estimated_pickup_time=now + timedelta(minutes=45),
            is_simulated=True,
        )
        db.add(claim_pending)

        # ==========================================
        # DONATION 2: BOTH pathways — Household surplus (Vineeth Krishnan, Kowdiar)
        # ==========================================
        home_donation = Donation(
            donor_org_id=None,
            created_by_user_id=individual_user.id,
            donor_type="INDIVIDUAL",
            donor_category="INDIVIDUAL",
            food_source_type="HOMEMADE",
            donor_display_label="Household Donor • Kowdiar, Thiruvananthapuram",
            title="Home-Prepared Appam & Vegetable Stew",
            food_category="COOKED_MEALS",
            veg_non_veg="VEG",
            total_quantity=12.0,
            available_quantity=6.0,
            claimed_quantity=6.0,
            unit="PORTIONS",
            estimated_portions=12,
            preparation_timestamp=now - timedelta(hours=1),
            consume_by_timestamp=now + timedelta(hours=4),
            pickup_start_timestamp=now,
            pickup_end_timestamp=now + timedelta(hours=3),
            storage_condition_declared="AMBIENT",
            allergens_declared=[],
            pickup_address="Flat 4B, Kowdiar Gardens, Thiruvananthapuram",
            latitude=8.5246,
            longitude=76.9598,
            donor_dropoff_possible=True,
            allowed_pathways="BOTH",
            is_simulated=True,
            state="PARTIALLY_CLAIMED",
            human_listing_confirmed=True,
            additional_notes="Sample/simulated household surplus in covered steel containers.",
        )
        db.add(home_donation)
        await db.flush()

        direct_claim = DonationClaim(
            donation_id=home_donation.id,
            recipient_org_id=None,
            claimed_by_user_id=vol_verified_user.id,
            channel_type="DIRECT_VOLUNTEER",
            recipient_pathway="ORGANIZATION",
            volunteer_user_id=vol_verified_user.id,
            claimed_quantity=6.0,
            claimed_portions=6,
            collected_quantity=6.0,
            delivered_quantity=0.0,
            confirmed_quantity=0.0,
            claim_status="COLLECTED",
            transport_mode="DIRECT_VOLUNTEER",
            pickup_verified_at=now - timedelta(minutes=8),
            is_simulated=True,
        )
        db.add(direct_claim)
        await db.flush()

        db.add(
            DistributionTask(
                claim_id=direct_claim.id,
                channel_type="DIRECT_VOLUNTEER",
                volunteer_user_id=vol_verified_user.id,
                status="COLLECTED",
                pickup_lat=home_donation.latitude,
                pickup_lon=home_donation.longitude,
                dropoff_lat=group_kazhak.latitude,
                dropoff_lon=group_kazhak.longitude,
                pickup_address=home_donation.pickup_address,
                dropoff_label=group_kazhak.name,
                distance_km=9.8,
                accepted_at=now - timedelta(minutes=15),
                collected_at=now - timedelta(minutes=8),
            )
        )

        # ==========================================
        # DONATION 3: INDIVIDUAL-only pathway (Bakery packs for direct household pickup/delivery)
        # ==========================================
        individual_only_donation = Donation(
            donor_org_id=donor_org.id,
            created_by_user_id=donor_user.id,
            donor_type="DONOR",
            donor_category="BUSINESS",
            food_source_type="PACKAGED_UNOPENED",
            is_unopened_packaged=True,
            package_expiry_date=now + timedelta(days=3),
            donor_display_label="Azad Hotel & Bakery, Palayam",
            title="Sealed Whole Wheat Bread & Bun Packs",
            food_category="BAKERY_AND_BREAD",
            veg_non_veg="VEG",
            total_quantity=10.0,
            available_quantity=10.0,
            claimed_quantity=0.0,
            unit="PORTIONS",
            estimated_portions=10,
            preparation_timestamp=now - timedelta(hours=3),
            consume_by_timestamp=now + timedelta(hours=10),
            pickup_start_timestamp=now,
            pickup_end_timestamp=now + timedelta(hours=6),
            storage_condition_declared="AMBIENT",
            allergens_declared=["GLUTEN"],
            pickup_address="Azad Hotel & Bakery, University Road, Palayam, Thiruvananthapuram",
            latitude=8.5060,
            longitude=76.9569,
            donor_dropoff_possible=True,
            allowed_pathways="INDIVIDUAL",
            is_simulated=True,
            state="AVAILABLE",
            human_listing_confirmed=True,
            additional_notes="Sample/simulated unopened packs reserved for private individual recipient pathway.",
        )
        db.add(individual_only_donation)

        # ==========================================
        # DONATION 4: EXPIRED sample (must block requests & exclude from impact)
        # ==========================================
        expired_donation = Donation(
            donor_org_id=donor_org.id,
            created_by_user_id=donor_user.id,
            donor_type="DONOR",
            donor_category="BUSINESS",
            food_source_type="COMMERCIAL_PREPARED",
            donor_display_label="Azad Hotel & Bakery, Palayam",
            title="Expired Lunch Chappathi Pack (Demo)",
            food_category="COOKED_MEALS",
            veg_non_veg="VEG",
            total_quantity=15.0,
            available_quantity=15.0,
            claimed_quantity=0.0,
            unit="PORTIONS",
            estimated_portions=15,
            preparation_timestamp=now - timedelta(hours=8),
            consume_by_timestamp=now - timedelta(hours=1),
            pickup_start_timestamp=now - timedelta(hours=7),
            pickup_end_timestamp=now - timedelta(hours=2),
            storage_condition_declared="AMBIENT",
            allergens_declared=["GLUTEN"],
            pickup_address="Azad Hotel & Bakery, University Road, Palayam, Thiruvananthapuram",
            latitude=8.5060,
            longitude=76.9569,
            allowed_pathways="BOTH",
            is_simulated=True,
            state="EXPIRED",
            human_listing_confirmed=True,
        )
        db.add(expired_donation)

        # Traceability & Audit Trail Samples
        db.add(
            DonationTraceability(
                donation_id=donation_org.id,
                full_trace_log=[
                    {
                        "timestamp": now.isoformat(),
                        "event": "DONATION_PUBLISHED",
                        "actor_name": donor_user.full_name,
                        "pathway": "ORGANIZATION",
                        "is_simulated": True,
                    }
                ],
            )
        )
        db.add(
            StatusEvent(
                entity_type="DONATION",
                entity_id=donation_org.id,
                from_status="DRAFT",
                to_status="AVAILABLE",
                actor_user_id=donor_user.id,
                actor_role="DONOR",
                reason="Human donor confirmed listing and safety checklist (sample/simulated).",
                is_simulated=True,
            )
        )
        db.add(
            AdminAction(
                admin_user_id=admin_user.id,
                action_type="REVIEW_INDIVIDUAL_RECIPIENT",
                target_type="INDIVIDUAL_RECIPIENT",
                target_id=ind_rec_profile.id,
                reason="Sample/simulated eligibility review approved for Thiruvananthapuram prototype.",
                details_json={"approximate_area": ind_rec_profile.approximate_area, "is_simulated": True},
            )
        )

        # Add a flagged sample donation for moderation queue visibility
        flagged_donation = Donation(
            donor_org_id=donor_org.id,
            created_by_user_id=donor_user.id,
            donor_type="DONOR",
            donor_category="BUSINESS",
            food_source_type="COMMERCIAL_PREPARED",
            donor_display_label="Azad Hotel & Bakery, Palayam",
            title="Flagged Evening Curry Batch (Demo)",
            food_category="COOKED_MEALS",
            veg_non_veg="VEG",
            total_quantity=10.0,
            available_quantity=10.0,
            claimed_quantity=0.0,
            unit="PORTIONS",
            estimated_portions=10,
            preparation_timestamp=now - timedelta(hours=3),
            consume_by_timestamp=now + timedelta(hours=2),
            pickup_start_timestamp=now,
            pickup_end_timestamp=now + timedelta(hours=1),
            storage_condition_declared="AMBIENT",
            allergens_declared=[],
            pickup_address="Azad Hotel & Bakery, University Road, Palayam, Thiruvananthapuram",
            latitude=8.5060,
            longitude=76.9569,
            allowed_pathways="BOTH",
            is_simulated=True,
            state="FLAGGED",
            safety_flag_count=1,
            human_listing_confirmed=True,
        )
        db.add(flagged_donation)
        await db.flush()
        db.add(
            SafetyFlag(
                donation_id=flagged_donation.id,
                flag_type="CONTAINER_SEAL_CONCERN",
                severity="HIGH",
                reported_by_user_id=vol_verified_user.id,
                description="Sample/simulated flag: lid seal requires admin verification before pickup.",
                is_resolved=False,
            )
        )

        await db.commit()
        print("✅ Seeded Thiruvananthapuram / Kerala demo data (ALL marked is_simulated=True).")
        print("   Personas: Anjali Menon (Donor, Palayam), Fr. Mathews George (Karunalayam Trust, Pattom),")
        print("             Biju Thomas (Volunteer, Pattom), Vineeth Krishnan (Household Donor, Kowdiar),")
        print("             Nithya Rajendran (Admin), Meenu Suresh (Private Individual Recipient, Kazhakkoottam).")


if __name__ == "__main__":
    asyncio.run(run_kerala_demo())
