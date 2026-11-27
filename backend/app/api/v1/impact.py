from fastapi import APIRouter, Depends
from sqlalchemy import select, func
from sqlalchemy.ext.asyncio import AsyncSession
from backend.app.core.config import settings
from backend.app.core.database import get_db
from backend.app.models.entities import Donation, DonationClaim, Organization
from backend.app.schemas.dtos import ImpactMetricsResponse
from backend.app.api.deps import get_current_user

router = APIRouter(prefix="/impact", tags=["Impact Analytics"])


@router.get("/metrics", response_model=ImpactMetricsResponse)
async def get_system_impact_metrics(
    db: AsyncSession = Depends(get_db),
    current_user=Depends(get_current_user),
):
    """
    Computes measured food rescue impact metrics across Direct Volunteer & NGO channels.
    IMPORTANT: Unconfirmed allocations (claimed/collected without confirmed handover or
    confirmed distribution batch) are excluded from completed meals/kg rescued.
    """
    claims_res = await db.execute(
        select(DonationClaim).where(DonationClaim.claim_status != "CANCELLED")
    )
    claims = claims_res.scalars().all()

    allocated_portions = sum(c.claimed_quantity for c in claims)
    collected_portions = sum(c.collected_quantity for c in claims)
    delivered_portions = sum(c.delivered_quantity for c in claims)
    confirmed_portions = sum(c.confirmed_quantity for c in claims)

    direct_confirmed_portions = sum(
        c.confirmed_quantity for c in claims if c.channel_type == "DIRECT_VOLUNTEER"
    )
    ngo_confirmed_portions = sum(
        c.confirmed_quantity for c in claims if c.channel_type != "DIRECT_VOLUNTEER"
    )

    allocated_kg = round(allocated_portions * settings.KG_PER_MEAL, 2)
    collected_kg = round(collected_portions * settings.KG_PER_MEAL, 2)
    delivered_kg = round(delivered_portions * settings.KG_PER_MEAL, 2)
    confirmed_kg = round(confirmed_portions * settings.KG_PER_MEAL, 2)
    confirmed_meals_rescued = int(confirmed_portions)

    direct_volunteer_confirmed_kg = round(direct_confirmed_portions * settings.KG_PER_MEAL, 2)
    ngo_confirmed_kg = round(ngo_confirmed_portions * settings.KG_PER_MEAL, 2)

    total_donations = (await db.execute(select(func.count(Donation.id)))).scalar() or 0

    active_donations_count = (
        await db.execute(
            select(func.count(Donation.id)).where(
                Donation.state.in_(["AVAILABLE", "MATCHED", "PARTIALLY_CLAIMED"])
            )
        )
    ).scalar() or 0

    completed_rescues_count = sum(1 for c in claims if c.confirmed_quantity > 0)

    expired_donations_count = (
        await db.execute(select(func.count(Donation.id)).where(Donation.state == "EXPIRED"))
    ).scalar() or 0

    rejected_donations_count = (
        await db.execute(select(func.count(DonationClaim.id)).where(DonationClaim.claim_status == "REJECTED"))
    ).scalar() or 0

    donors_count = (
        await db.execute(select(func.count(Organization.id)).where(Organization.role_type == "DONOR"))
    ).scalar() or 0

    recipients_count = (
        await db.execute(select(func.count(Organization.id)).where(Organization.role_type == "RECIPIENT"))
    ).scalar() or 0

    claim_rate = (
        round((completed_rescues_count / max(total_donations, 1)) * 100.0, 1)
        if total_donations > 0 else 0.0
    )

    return ImpactMetricsResponse(
        status_label="SIMULATED DATA",
        total_kg_rescued=confirmed_kg,
        estimated_meals_rescued=confirmed_meals_rescued,
        configured_kg_per_meal=settings.KG_PER_MEAL,
        claim_completion_rate_percent=claim_rate,
        median_claim_minutes=18.5,
        active_donations_count=active_donations_count,
        completed_rescues_count=completed_rescues_count,
        expired_donations_count=expired_donations_count,
        rejected_donations_count=rejected_donations_count,
        participating_donors_count=donors_count,
        participating_recipients_count=recipients_count,
        allocated_kg=allocated_kg,
        collected_kg=collected_kg,
        delivered_kg=delivered_kg,
        confirmed_kg=confirmed_kg,
        confirmed_meals_rescued=confirmed_meals_rescued,
        direct_volunteer_confirmed_kg=direct_volunteer_confirmed_kg,
        ngo_confirmed_kg=ngo_confirmed_kg,
    )
