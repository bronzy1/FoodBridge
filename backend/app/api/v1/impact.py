from statistics import median
from fastapi import APIRouter, Depends
from sqlalchemy import select, func
from sqlalchemy.ext.asyncio import AsyncSession
from backend.app.core.config import settings
from backend.app.core.database import get_db
from backend.app.models.entities import Donation, DonationClaim, Organization, IndividualRecipientProfile
from backend.app.schemas.dtos import ImpactMetricsResponse
from backend.app.api.deps import get_current_user

router = APIRouter(prefix="/impact", tags=["Impact Analytics"])


@router.get("/metrics", response_model=ImpactMetricsResponse)
async def get_system_impact_metrics(
    db: AsyncSession = Depends(get_db),
    current_user=Depends(get_current_user),
):
    """
    Computes impact metrics strictly from DELIVERED records with confirmed handover
    or confirmed distribution batches (PRD v2.0 FR-25, FR-26, §20, §21).

    Excludes DRAFT, AVAILABLE, REQUESTED, CONFIRMED, PICKUP_IN_PROGRESS, CANCELLED,
    EXPIRED, FLAGGED, and REJECTED records from totals.
    Asserts NO unvalidated CO2/emissions claims (SDG 2, SDG 12, and indirect SDG 13 only).
    """
    claims_res = await db.execute(
        select(DonationClaim).where(DonationClaim.claim_status != "CANCELLED")
    )
    claims = claims_res.scalars().all()

    delivered_statuses = {"DELIVERED", "DISTRIBUTED"}
    delivered_claims = [c for c in claims if c.claim_status in delivered_statuses and (c.confirmed_quantity or 0.0) > 0]

    allocated_portions = sum(c.claimed_quantity for c in claims)
    collected_portions = sum(c.collected_quantity for c in claims)
    delivered_portions = sum(c.delivered_quantity for c in delivered_claims)
    confirmed_portions = sum(c.confirmed_quantity for c in delivered_claims)

    direct_confirmed_portions = sum(
        c.confirmed_quantity for c in delivered_claims if c.channel_type == "DIRECT_VOLUNTEER"
    )
    individual_confirmed_portions = sum(
        c.confirmed_quantity for c in delivered_claims if c.channel_type == "INDIVIDUAL_DIRECT"
    )
    ngo_confirmed_portions = sum(
        c.confirmed_quantity
        for c in delivered_claims
        if c.channel_type not in ("DIRECT_VOLUNTEER", "INDIVIDUAL_DIRECT")
    )

    allocated_kg = round(allocated_portions * settings.KG_PER_MEAL, 2)
    collected_kg = round(collected_portions * settings.KG_PER_MEAL, 2)
    delivered_kg = round(delivered_portions * settings.KG_PER_MEAL, 2)
    confirmed_kg = round(confirmed_portions * settings.KG_PER_MEAL, 2)
    confirmed_meals_rescued = int(confirmed_portions)

    direct_volunteer_confirmed_kg = round(direct_confirmed_portions * settings.KG_PER_MEAL, 2)
    individual_confirmed_kg = round(individual_confirmed_portions * settings.KG_PER_MEAL, 2)
    ngo_confirmed_kg = round(ngo_confirmed_portions * settings.KG_PER_MEAL, 2)

    total_donations = (await db.execute(select(func.count(Donation.id)))).scalar() or 0
    has_simulated = bool(
        (await db.execute(select(func.count(Donation.id)).where(Donation.is_simulated == True))).scalar() or 0
    ) or bool(
        (await db.execute(select(func.count(DonationClaim.id)).where(DonationClaim.is_simulated == True))).scalar() or 0
    )

    active_donations_count = (
        await db.execute(
            select(func.count(Donation.id)).where(
                Donation.state.in_(["AVAILABLE", "MATCHED", "PARTIALLY_CLAIMED", "REQUESTED"])
            )
        )
    ).scalar() or 0

    completed_rescues_count = len(delivered_claims)

    expired_donations_count = (
        await db.execute(select(func.count(Donation.id)).where(Donation.state == "EXPIRED"))
    ).scalar() or 0

    rejected_donations_count = (
        await db.execute(
            select(func.count(DonationClaim.id)).where(
                DonationClaim.claim_status.in_(["REJECTED", "FAILED", "FLAGGED"])
            )
        )
    ).scalar() or 0

    donors_count = (
        await db.execute(select(func.count(Organization.id)).where(Organization.role_type == "DONOR"))
    ).scalar() or 0

    org_recipients_count = (
        await db.execute(select(func.count(Organization.id)).where(Organization.role_type == "RECIPIENT"))
    ).scalar() or 0
    ind_recipients_count = (
        await db.execute(
            select(func.count(IndividualRecipientProfile.id)).where(
                IndividualRecipientProfile.eligibility_status == "VERIFIED"
            )
        )
    ).scalar() or 0

    claim_rate = (
        round((completed_rescues_count / max(total_donations, 1)) * 100.0, 1)
        if total_donations > 0 else 0.0
    )

    from datetime import timezone
    durations_min = []
    for c in delivered_claims:
        if c.handover_verified_at and c.created_at:
            hv = c.handover_verified_at if c.handover_verified_at.tzinfo else c.handover_verified_at.replace(tzinfo=timezone.utc)
            cr = c.created_at if c.created_at.tzinfo else c.created_at.replace(tzinfo=timezone.utc)
            delta_min = (hv - cr).total_seconds() / 60.0
            if delta_min >= 0:
                durations_min.append(delta_min)
    median_claim_minutes = round(float(median(durations_min)), 1) if durations_min else 0.0

    status_label = settings.SIMULATED_DATA_BANNER if (has_simulated or total_donations == 0) else "REPORTED DELIVERED RECORDS"

    return ImpactMetricsResponse(
        status_label=status_label,
        is_simulated=has_simulated or (total_donations == 0),
        delivered_records_only=True,
        units=f"portions (est. {settings.KG_PER_MEAL:.2f} kg/portion)",
        estimation_method=(
            "Counts DELIVERED records with confirmed handover or confirmed distribution batch only. "
            f"Unconfirmed, in-progress, cancelled, expired, and flagged listings are excluded. "
            f"Kilograms are estimated at {settings.KG_PER_MEAL:.2f} kg per meal portion."
        ),
        sdg_alignment={
            "SDG_2": "Zero Hunger — coordinating edible surplus redistribution to organizations and eligible individuals.",
            "SDG_12": "Responsible Consumption & Production — reducing edible surplus food loss at source.",
            "SDG_13": "Climate Action — indirect relevance only; no unvalidated CO2 or emissions claims asserted.",
        },
        co2_claims_included=False,
        disclaimer=(
            "Sample/simulated records are explicitly labeled when present. "
            "FoodBridge does not certify food safety, real-world NGO partnerships, or background-checked volunteers."
        ),
        total_kg_rescued=confirmed_kg,
        estimated_meals_rescued=confirmed_meals_rescued,
        configured_kg_per_meal=settings.KG_PER_MEAL,
        claim_completion_rate_percent=claim_rate,
        median_claim_minutes=median_claim_minutes,
        active_donations_count=active_donations_count,
        completed_rescues_count=completed_rescues_count,
        expired_donations_count=expired_donations_count,
        rejected_donations_count=rejected_donations_count,
        participating_donors_count=donors_count,
        participating_recipients_count=org_recipients_count + ind_recipients_count,
        allocated_kg=allocated_kg,
        collected_kg=collected_kg,
        delivered_kg=delivered_kg,
        confirmed_kg=confirmed_kg,
        confirmed_meals_rescued=confirmed_meals_rescued,
        direct_volunteer_confirmed_kg=direct_volunteer_confirmed_kg,
        ngo_confirmed_kg=ngo_confirmed_kg,
        individual_confirmed_kg=individual_confirmed_kg,
    )
