from typing import List
from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession
from backend.app.core.database import get_db
from backend.app.models.entities import (
    User,
    Organization,
    RecipientProfile,
    VolunteerProfile,
    Donation,
    DonationClaim,
    RankingSnapshot,
)
from backend.app.schemas.dtos import (
    RankedOfferResponse,
    VolunteerRankedOfferResponse,
    DonationResponse,
)
from backend.app.api.deps import get_current_user, require_roles
from backend.app.services.rescue_engine import RescuePriorityEngine
from backend.app.api.v1.donations import _to_donation_response

router = APIRouter(prefix="/rescue", tags=["Rescue Priority Engine"])


@router.get("/offers", response_model=List[RankedOfferResponse])
async def get_ranked_rescue_offers(
    current_user: User = Depends(require_roles(["RECIPIENT", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    """
    Returns ranked donation offers tailored to the logged-in recipient organization.
    Runs Stage 1 Hard Filters, then Stage 2 Configurable Weighted Multi-factor Scoring.
    Includes human-understandable explanation and exact factor breakdown.
    """
    org_stmt = select(Organization).where(Organization.owner_user_id == current_user.id)
    org_res = await db.execute(org_stmt)
    recipient_org = org_res.scalar_one_or_none()
    if not recipient_org:
        raise HTTPException(status_code=400, detail="Recipient organization profile required.")

    prof_stmt = select(RecipientProfile).where(RecipientProfile.organization_id == recipient_org.id)
    prof_res = await db.execute(prof_stmt)
    recipient_profile = prof_res.scalar_one_or_none()
    if not recipient_profile:
        raise HTTPException(status_code=400, detail="Recipient capacity profile required.")

    # Fetch available donations
    donations_stmt = select(Donation).where(
        Donation.state.in_(["AVAILABLE", "MATCHED", "PARTIALLY_CLAIMED", "REQUESTED"]),
        Donation.available_quantity > 0,
    )
    donations_res = await db.execute(donations_stmt)
    donations = donations_res.scalars().all()

    active_claims_stmt = select(DonationClaim.donation_id).where(
        DonationClaim.recipient_org_id == recipient_org.id,
        DonationClaim.claim_status != "CANCELLED",
    )
    active_claims_res = await db.execute(active_claims_stmt)
    claimed_donation_ids = set(active_claims_res.scalars().all())

    ranked_offers: List[RankedOfferResponse] = []

    for d in donations:
        cand_score = RescuePriorityEngine.evaluate_candidate(
            donation=d,
            recipient_org=recipient_org,
            recipient_profile=recipient_profile,
            rescue_round=d.rescue_round,
        )

        if cand_score.hard_filter_passed:
            ranked_offers.append(
                RankedOfferResponse(
                    donation=_to_donation_response(
                        d,
                        has_active_claim=(d.id in claimed_donation_ids),
                        is_owner_or_admin=(current_user.role == "ADMIN"),
                    ),
                    score=cand_score.score,
                    rescue_round=d.rescue_round,
                    distance_km=cand_score.distance_km,
                    estimated_transit_minutes=cand_score.transit_minutes,
                    explanation_text=cand_score.explanation,
                    factor_breakdown=cand_score.factors,
                    effective_weights=cand_score.weights,
                    method_label=cand_score.method_label,
                    is_ai=cand_score.is_ai,
                    reasons=cand_score.reasons,
                )
            )

            # Record ranking snapshot
            snapshot = RankingSnapshot(
                donation_id=d.id,
                recipient_org_id=recipient_org.id,
                rescue_round=d.rescue_round,
                final_score=cand_score.score,
                hard_filter_passed=True,
                time_feasibility_score=cand_score.factors.get("pickup_feasibility_distance", 0.0),
                unmet_demand_score=cand_score.factors.get("quantity_capacity_fit", 0.0),
                fairness_score=cand_score.factors.get("urgency", 0.0),
                diet_fit_score=cand_score.factors.get("recipient_preference", 0.0),
                storage_score=cand_score.factors.get("quantity_capacity_fit", 0.0),
                reliability_score=cand_score.factors.get("recipient_preference", 0.0),
                effective_weights=cand_score.weights,
                explanation_text=cand_score.explanation,
            )
            db.add(snapshot)

    await db.commit()

    # Sort offers by descending score
    ranked_offers.sort(key=lambda x: x.score, reverse=True)
    return ranked_offers


@router.get("/volunteer-offers", response_model=List[VolunteerRankedOfferResponse])
async def get_volunteer_rescue_offers(
    current_user: User = Depends(require_roles(["VOLUNTEER", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    """
    Returns ranked open donations for direct volunteer community distribution,
    evaluating verification, availability, service radius, capacity, and deadline feasibility.
    """
    prof_res = await db.execute(select(VolunteerProfile).where(VolunteerProfile.user_id == current_user.id))
    vol_profile = prof_res.scalar_one_or_none()

    if current_user.role != "ADMIN":
        if not vol_profile or vol_profile.verification_status != "VERIFIED":
            raise HTTPException(
                status_code=403,
                detail="Volunteer verification required before viewing matched community rescue offers.",
            )
    elif vol_profile is None:
        # Synthetic admin inspection profile
        vol_profile = VolunteerProfile(
            user_id=current_user.id,
            vehicle_type="CAR",
            max_carrying_capacity_kg=50.0,
            is_available=True,
            verification_status="VERIFIED",
            service_radius_km=25.0,
        )

    donations_stmt = select(Donation).where(
        Donation.state.in_(["AVAILABLE", "MATCHED", "PARTIALLY_CLAIMED", "REQUESTED"]),
        Donation.available_quantity > 0,
    )
    donations = (await db.execute(donations_stmt)).scalars().all()

    vol_claims_stmt = select(DonationClaim.donation_id).where(
        DonationClaim.volunteer_user_id == current_user.id,
        DonationClaim.claim_status != "CANCELLED",
    )
    claimed_donation_ids = set((await db.execute(vol_claims_stmt)).scalars().all())

    offers: List[VolunteerRankedOfferResponse] = []
    for d in donations:
        cand = RescuePriorityEngine.evaluate_volunteer_candidate(
            donation=d,
            volunteer_user=current_user,
            volunteer_profile=vol_profile,
        )
        if cand.hard_filter_passed:
            offers.append(
                VolunteerRankedOfferResponse(
                    donation=_to_donation_response(
                        d,
                        has_active_claim=(d.id in claimed_donation_ids),
                        is_owner_or_admin=(current_user.role == "ADMIN"),
                    ),
                    score=cand.score,
                    distance_km=cand.distance_km,
                    estimated_transit_minutes=cand.transit_minutes,
                    recommended_max_portions=cand.recommended_max_portions,
                    explanation_text=cand.explanation,
                    factor_breakdown=cand.factors,
                    effective_weights=cand.weights,
                    method_label=cand.method_label,
                    is_ai=cand.is_ai,
                    reasons=cand.reasons,
                )
            )

    offers.sort(key=lambda x: x.score, reverse=True)
    return offers
