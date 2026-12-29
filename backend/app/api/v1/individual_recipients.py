from datetime import datetime, timezone
from typing import List
from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from backend.app.core.database import get_db
from backend.app.models.entities import (
    User,
    IndividualRecipientProfile,
    Donation,
    DonationClaim,
    DonationTraceability,
)
from backend.app.schemas.dtos import (
    IndividualRecipientProfileRequest,
    IndividualRecipientProfileResponse,
    IndividualRecipientClaimRequest,
    IndividualRankedOfferResponse,
    ClaimResponse,
)
from backend.app.api.deps import get_current_user, require_roles
from backend.app.api.v1.claims import _claim_mutex
from backend.app.api.v1.donations import _to_donation_response
from backend.app.services.rescue_engine import RescuePriorityEngine
from backend.app.services.state_machine import DonationStateMachine
from backend.app.services.audit_logger import AuditLogger
from backend.app.services.notifications import NotificationHub

router = APIRouter(prefix="/individual-recipients", tags=["Individual Recipients (Private)"])


def _ensure_utc(dt: datetime) -> datetime:
    return dt if dt.tzinfo is not None else dt.replace(tzinfo=timezone.utc)


def _mask_individual_profile(
    profile: IndividualRecipientProfile,
    reveal_private: bool,
) -> IndividualRecipientProfileResponse:
    return IndividualRecipientProfileResponse(
        id=profile.id,
        user_id=profile.user_id,
        eligibility_status=profile.eligibility_status,
        approximate_area=profile.approximate_area,
        exact_address_private=profile.exact_address_private if reveal_private else None,
        contact_phone_private=profile.contact_phone_private if reveal_private else None,
        is_contact_masked=not reveal_private,
        service_radius_km=profile.service_radius_km,
        delivery_preferences=profile.delivery_preferences or {},
        consent_accepted=profile.consent_accepted,
        consent_accepted_at=profile.consent_accepted_at,
        verification_notes=profile.verification_notes,
        is_simulated=profile.is_simulated,
        created_at=profile.created_at,
    )


@router.get("/")
@router.get("/directory")
async def block_public_individual_directory(
    current_user: User = Depends(get_current_user),
):
    """
    FR-13: There is strictly NO public individual recipient directory.
    """
    raise HTTPException(
        status_code=status.HTTP_403_FORBIDDEN,
        detail=(
            "Privacy guardrail (FR-13): Individual recipients are never listed in a public directory. "
            "Authorized admins review pending eligibility via /api/v1/admin/individual-recipients/queue."
        ),
    )


@router.post("/profile", response_model=IndividualRecipientProfileResponse, status_code=status.HTTP_201_CREATED)
async def upsert_individual_recipient_profile(
    req: IndividualRecipientProfileRequest,
    current_user: User = Depends(require_roles(["INDIVIDUAL_RECIPIENT", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    if not req.consent_accepted:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Privacy and dignity consent must be accepted before creating an individual recipient profile.",
        )

    res = await db.execute(
        select(IndividualRecipientProfile).where(IndividualRecipientProfile.user_id == current_user.id)
    )
    profile = res.scalar_one_or_none()
    now = datetime.now(timezone.utc)

    if profile is None:
        profile = IndividualRecipientProfile(
            user_id=current_user.id,
            eligibility_status="PENDING",
            approximate_area=req.approximate_area.strip(),
            exact_address_private=req.exact_address_private.strip() if req.exact_address_private else None,
            contact_phone_private=req.contact_phone_private.strip() if req.contact_phone_private else current_user.phone_number,
            preferred_latitude=req.preferred_latitude,
            preferred_longitude=req.preferred_longitude,
            service_radius_km=req.service_radius_km,
            delivery_preferences=req.delivery_preferences or {},
            consent_accepted=True,
            consent_accepted_at=now,
        )
        db.add(profile)
        await db.flush()
        await AuditLogger.log_status_event(
            db=db,
            entity_type="INDIVIDUAL_RECIPIENT",
            entity_id=profile.id,
            from_status="NEW",
            to_status="PENDING",
            actor_user_id=current_user.id,
            actor_role=current_user.role,
            reason="Private individual recipient profile submitted with consent.",
        )
    else:
        profile.approximate_area = req.approximate_area.strip()
        if req.exact_address_private is not None:
            profile.exact_address_private = req.exact_address_private.strip()
        if req.contact_phone_private is not None:
            profile.contact_phone_private = req.contact_phone_private.strip()
        profile.preferred_latitude = req.preferred_latitude
        profile.preferred_longitude = req.preferred_longitude
        profile.service_radius_km = req.service_radius_km
        profile.delivery_preferences = req.delivery_preferences or {}
        profile.consent_accepted = True
        profile.consent_accepted_at = profile.consent_accepted_at or now

    await db.commit()
    await db.refresh(profile)
    return _mask_individual_profile(profile, reveal_private=True)


@router.get("/profile/my", response_model=IndividualRecipientProfileResponse)
async def get_my_individual_recipient_profile(
    current_user: User = Depends(require_roles(["INDIVIDUAL_RECIPIENT", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    res = await db.execute(
        select(IndividualRecipientProfile).where(IndividualRecipientProfile.user_id == current_user.id)
    )
    profile = res.scalar_one_or_none()
    if not profile:
        raise HTTPException(status_code=404, detail="Individual recipient profile not found.")
    return _mask_individual_profile(profile, reveal_private=True)


@router.get("/profile/{profile_id}", response_model=IndividualRecipientProfileResponse)
async def get_individual_recipient_profile_restricted(
    profile_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    """
    FR-13 access control: only the profile owner, an ADMIN, or a volunteer/donor
    actively assigned to a task for this recipient may inspect the profile;
    exact address/phone are hidden unless authorized task participant or owner/admin.
    """
    res = await db.execute(
        select(IndividualRecipientProfile).where(IndividualRecipientProfile.id == profile_id)
    )
    profile = res.scalar_one_or_none()
    if not profile:
        raise HTTPException(status_code=404, detail="Individual recipient profile not found.")

    is_owner_or_admin = current_user.role == "ADMIN" or profile.user_id == current_user.id
    if is_owner_or_admin:
        return _mask_individual_profile(profile, reveal_private=True)

    # Check if caller is an authorized active task participant for this individual recipient
    active_task_claim = await db.execute(
        select(DonationClaim).where(
            DonationClaim.individual_recipient_user_id == profile.user_id,
            DonationClaim.volunteer_user_id == current_user.id,
            DonationClaim.claim_status.in_(["CONFIRMED", "PICKUP_SCHEDULED", "PICKUP_IN_PROGRESS", "COLLECTED", "IN_TRANSIT"]),
        )
    )
    if active_task_claim.scalar_one_or_none() is not None:
        return _mask_individual_profile(profile, reveal_private=True)

    raise HTTPException(
        status_code=status.HTTP_403_FORBIDDEN,
        detail="Restricted access (FR-13): Individual recipient profiles are private.",
    )


@router.get("/offers", response_model=List[IndividualRankedOfferResponse])
async def get_individual_recipient_offers(
    current_user: User = Depends(require_roles(["INDIVIDUAL_RECIPIENT", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    res = await db.execute(
        select(IndividualRecipientProfile).where(IndividualRecipientProfile.user_id == current_user.id)
    )
    profile = res.scalar_one_or_none()
    if not profile or not profile.consent_accepted:
        raise HTTPException(
            status_code=403,
            detail="Completed individual recipient profile with privacy consent required.",
        )
    if profile.eligibility_status != "VERIFIED" and current_user.role != "ADMIN":
        raise HTTPException(
            status_code=403,
            detail="Individual recipient eligibility review must be approved before viewing offers.",
        )

    donations_res = await db.execute(
        select(Donation).where(
            Donation.state.in_(["AVAILABLE", "MATCHED", "PARTIALLY_CLAIMED", "REQUESTED"]),
            Donation.available_quantity > 0,
            Donation.allowed_pathways.in_(["INDIVIDUAL", "BOTH"]),
        )
    )
    donations = donations_res.scalars().all()

    my_claims_res = await db.execute(
        select(DonationClaim.donation_id).where(
            DonationClaim.individual_recipient_user_id == current_user.id,
            DonationClaim.claim_status != "CANCELLED",
        )
    )
    claimed_ids = set(my_claims_res.scalars().all())

    offers: List[IndividualRankedOfferResponse] = []
    for d in donations:
        cand = RescuePriorityEngine.evaluate_individual_candidate(
            donation=d,
            recipient_user=current_user,
            profile=profile,
        )
        if cand.hard_filter_passed:
            offers.append(
                IndividualRankedOfferResponse(
                    donation=_to_donation_response(
                        d,
                        has_active_claim=(d.id in claimed_ids),
                        is_owner_or_admin=(current_user.role == "ADMIN"),
                    ),
                    score=cand.score,
                    distance_km=cand.distance_km,
                    estimated_transit_minutes=cand.transit_minutes,
                    explanation_text=cand.explanation,
                    factor_breakdown=cand.factors,
                    effective_weights=cand.weights,
                    method_label=cand.method_label,
                    is_ai=cand.is_ai,
                    reasons=cand.reasons,
                )
            )

    offers.sort(key=lambda x: (-x.score, x.distance_km, x.donation.id))
    return offers


@router.post("/donations/{donation_id}/request", response_model=ClaimResponse, status_code=status.HTTP_201_CREATED)
async def request_donation_as_individual(
    donation_id: str,
    req: IndividualRecipientClaimRequest,
    current_user: User = Depends(require_roles(["INDIVIDUAL_RECIPIENT", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    prof_res = await db.execute(
        select(IndividualRecipientProfile).where(IndividualRecipientProfile.user_id == current_user.id)
    )
    profile = prof_res.scalar_one_or_none()
    if current_user.role != "ADMIN":
        if not profile or not profile.consent_accepted:
            raise HTTPException(status_code=403, detail="Consent-accepted individual recipient profile required.")
        if profile.eligibility_status != "VERIFIED":
            raise HTTPException(status_code=403, detail="Only verified individual recipients may request donations.")

    now = datetime.now(timezone.utc)
    async with _claim_mutex:
        res = await db.execute(
            select(Donation).where(Donation.id == donation_id).with_for_update()
        )
        donation = res.scalar_one_or_none()
        if not donation:
            raise HTTPException(status_code=404, detail="Donation not found.")

        # FR-08: block expired/cancelled/flagged/full listings
        if not DonationStateMachine.is_requestable(donation.state):
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail=f"Donation is in status '{donation.state}' and cannot be requested.",
            )
        if now >= _ensure_utc(donation.consume_by_timestamp):
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail="Donation has expired past its consume-by deadline and cannot be requested.",
            )
        if (donation.safety_flag_count or 0) > 0:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail="Donation is flagged for safety review and cannot be requested.",
            )

        # FR-10: pathway enforcement
        if (donation.allowed_pathways or "BOTH").upper() == "ORGANIZATION":
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="Donor restricted this listing to recipient organizations only.",
            )

        # FR-12: prevent over-allocation
        if req.claimed_quantity > donation.available_quantity:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail=(
                    f"Requested quantity ({req.claimed_quantity}) exceeds remaining available "
                    f"quantity ({donation.available_quantity}). Request refused."
                ),
            )

        prev_state = donation.state
        donation.available_quantity -= req.claimed_quantity
        donation.claimed_quantity += req.claimed_quantity
        target_state = "CLAIMED" if donation.available_quantity == 0 else "PARTIALLY_CLAIMED"
        DonationStateMachine.validate_transition(prev_state, target_state, current_user.role)
        donation.state = target_state

        claim = DonationClaim(
            donation_id=donation.id,
            recipient_org_id=None,
            individual_recipient_user_id=current_user.id,
            claimed_by_user_id=current_user.id,
            channel_type="INDIVIDUAL_DIRECT",
            recipient_pathway="INDIVIDUAL",
            claimed_quantity=req.claimed_quantity,
            claimed_portions=req.claimed_portions,
            collected_quantity=0.0,
            delivered_quantity=0.0,
            confirmed_quantity=0.0,
            claim_status="REQUESTED",
            transport_mode=req.transport_mode,
            is_simulated=donation.is_simulated,
        )
        db.add(claim)
        await db.flush()

        await AuditLogger.log_state_transition(
            db=db,
            donation_id=donation.id,
            from_state=prev_state,
            to_state=target_state,
            actor_user_id=current_user.id,
            actor_role=current_user.role,
            trigger_event="INDIVIDUAL_REQUEST_SUBMITTED",
            reason=f"Private individual request for {req.claimed_portions} portions (area: {profile.approximate_area if profile else 'restricted'}).",
            is_simulated=donation.is_simulated,
        )
        await AuditLogger.log_status_event(
            db=db,
            entity_type="CLAIM",
            entity_id=claim.id,
            from_status="NEW",
            to_status="REQUESTED",
            actor_user_id=current_user.id,
            actor_role=current_user.role,
            reason=req.notes or "Individual recipient requested surplus portions.",
            is_simulated=donation.is_simulated,
        )

        trace_res = await db.execute(select(DonationTraceability).where(DonationTraceability.donation_id == donation.id))
        trace = trace_res.scalar_one_or_none()
        if trace:
            log = list(trace.full_trace_log or [])
            log.append({
                "timestamp": now.isoformat(),
                "event": "INDIVIDUAL_REQUEST_CREATED",
                "claim_id": claim.id,
                "pathway": "INDIVIDUAL",
                "approximate_area": profile.approximate_area if profile else "Restricted",
                "claimed_quantity": req.claimed_quantity,
                "remaining_quantity": donation.available_quantity,
            })
            trace.full_trace_log = log

        await db.commit()
        await db.refresh(claim)

    NotificationHub.send_notification(
        recipient_phone=current_user.phone_number,
        title="Request Submitted",
        message=f"Your private request for {req.claimed_portions} portions of {donation.title} has been logged.",
        category="INDIVIDUAL_REQUEST",
        metadata={"claim_id": claim.id, "donation_id": donation.id},
    )

    return ClaimResponse(
        id=claim.id,
        donation_id=donation.id,
        donation_title=donation.title,
        recipient_org_id=None,
        recipient_org_name=f"Individual Recipient • {profile.approximate_area if profile else 'Private Area'}",
        individual_recipient_user_id=claim.individual_recipient_user_id,
        channel_type=claim.channel_type,
        recipient_pathway=claim.recipient_pathway,
        volunteer_user_id=claim.volunteer_user_id,
        claimed_quantity=claim.claimed_quantity,
        claimed_portions=claim.claimed_portions,
        collected_quantity=claim.collected_quantity,
        delivered_quantity=claim.delivered_quantity,
        confirmed_quantity=claim.confirmed_quantity,
        claim_status=claim.claim_status,
        prd_status=DonationStateMachine.to_prd_status(claim.claim_status),
        transport_mode=claim.transport_mode,
        estimated_pickup_time=claim.estimated_pickup_time,
        pickup_verified_at=claim.pickup_verified_at,
        handover_verified_at=claim.handover_verified_at,
        handover_accepted=claim.handover_accepted,
        verifier_role=claim.verifier_role,
        verified_by_name=claim.verified_by_name,
        rejection_reason=claim.rejection_reason,
        is_simulated=claim.is_simulated,
        created_at=claim.created_at,
    )
