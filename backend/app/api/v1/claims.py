import asyncio
import weakref
from datetime import datetime, timezone
from typing import List, Optional
from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession
from backend.app.core.database import get_db
from backend.app.models.entities import (
    User,
    Organization,
    RecipientProfile,
    Donation,
    DonationClaim,
    DonationTraceability,
)
from backend.app.schemas.dtos import (
    ClaimCreateRequest,
    ClaimResponse,
    HandoverVerificationRequest,
)
from backend.app.api.deps import get_current_user, require_roles
from backend.app.services.state_machine import DonationStateMachine
from backend.app.services.audit_logger import AuditLogger
from backend.app.services.notifications import NotificationHub

router = APIRouter(prefix="/claims", tags=["Claims"])

class _LoopSafeClaimMutex:
    """Provides a shared asyncio.Lock per running event loop for safe async/pytest concurrency."""
    def __init__(self):
        self._locks: "weakref.WeakKeyDictionary[asyncio.AbstractEventLoop, asyncio.Lock]" = weakref.WeakKeyDictionary()

    def _get_lock(self) -> asyncio.Lock:
        loop = asyncio.get_running_loop()
        lock = self._locks.get(loop)
        if lock is None:
            lock = asyncio.Lock()
            self._locks[loop] = lock
        return lock

    async def __aenter__(self):
        lock = self._get_lock()
        await lock.acquire()
        return lock

    async def __aexit__(self, exc_type, exc, tb):
        self._get_lock().release()


ALLOWED_VERIFIER_ROLES = {"RECIPIENT", "TRUSTED_VERIFIER", "INDIVIDUAL_RECIPIENT", "VOLUNTEER_WITNESS"}


def _ensure_utc(dt: datetime) -> datetime:
    return dt if dt.tzinfo is not None else dt.replace(tzinfo=timezone.utc)


def _claim_to_response(claim: DonationClaim, donation_title: Optional[str] = None, recipient_org_name: Optional[str] = None) -> ClaimResponse:
    return ClaimResponse(
        id=claim.id,
        donation_id=claim.donation_id,
        donation_title=donation_title or (claim.donation.title if claim.donation else None),
        recipient_org_id=claim.recipient_org_id,
        recipient_org_name=recipient_org_name or (claim.recipient_org.name if claim.recipient_org else None),
        individual_recipient_user_id=claim.individual_recipient_user_id,
        channel_type=claim.channel_type,
        recipient_pathway=getattr(claim, "recipient_pathway", None) or "ORGANIZATION",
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
        is_simulated=bool(getattr(claim, "is_simulated", False)),
        created_at=claim.created_at,
    )


# Process/loop-level allocation lock (works synchronously alongside Postgres FOR UPDATE)
_claim_mutex = _LoopSafeClaimMutex()


@router.post("/donations/{donation_id}/claim", response_model=ClaimResponse, status_code=status.HTTP_201_CREATED)
async def claim_donation_quantity(
    donation_id: str,
    req: ClaimCreateRequest,
    current_user: User = Depends(require_roles(["RECIPIENT", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    """
    Atomically claims full or partial quantity of a donation.
    Uses row-level locking (SELECT ... FOR UPDATE) and transaction serialization
    to guarantee that concurrent claims cannot violate the database invariant:
    total_claimed_quantity <= total_donation_quantity.
    """
    if req.claimed_quantity <= 0:
        raise HTTPException(status_code=400, detail="Claim quantity must be greater than zero.")

    # 1. Fetch claiming recipient organization
    org_stmt = select(Organization).where(Organization.owner_user_id == current_user.id)
    org_res = await db.execute(org_stmt)
    recipient_org = org_res.scalar_one_or_none()
    if not recipient_org:
        raise HTTPException(status_code=400, detail="User must register a recipient organization before claiming.")
    
    if recipient_org.verification_status != "VERIFIED" and current_user.role != "ADMIN":
        raise HTTPException(status_code=403, detail="Only verified recipient organizations can claim donations.")

    async with _claim_mutex:
        # 2. Acquire transaction lock on donation row
        stmt = (
            select(Donation)
            .where(Donation.id == donation_id)
            .with_for_update()
        )
        result = await db.execute(stmt)
        donation = result.scalar_one_or_none()

        if not donation:
            raise HTTPException(status_code=404, detail="Donation not found.")

        # Check state validity for claims (FR-08)
        if not DonationStateMachine.is_requestable(donation.state):
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail=f"Donation is in state '{donation.state}' and is not available for claiming.",
            )

        # FR-08: block expired listings even if state sweeper hasn't updated the row yet
        if datetime.now(timezone.utc) >= _ensure_utc(donation.consume_by_timestamp):
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail="Donation has expired past its consume-by deadline and cannot be claimed.",
            )

        # FR-08: block flagged listings
        if (donation.safety_flag_count or 0) > 0:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail="Donation has unresolved safety flags and is blocked from claims pending review.",
            )

        # FR-10: enforce donor pathway restriction
        if (getattr(donation, "allowed_pathways", None) or "BOTH").upper() == "INDIVIDUAL":
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="Donor restricted this listing to direct individual recipients only.",
            )

        # 3. Invariant check: requested quantity must not exceed available quantity
        if req.claimed_quantity > donation.available_quantity:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail=(
                    f"Requested quantity ({req.claimed_quantity}) exceeds remaining available "
                    f"quantity ({donation.available_quantity}). Claim refused."
                ),
            )

        # 4. Mutate quantities atomically
        donation.available_quantity -= req.claimed_quantity
        donation.claimed_quantity += req.claimed_quantity

        # Determine target state
        prev_state = donation.state
        if donation.available_quantity == 0:
            target_state = "CLAIMED"
        else:
            target_state = "PARTIALLY_CLAIMED"

        DonationStateMachine.validate_transition(
            from_state=prev_state,
            to_state=target_state,
            role=current_user.role,
        )
        donation.state = target_state

        # 5. Insert claim record inside same transaction
        claim = DonationClaim(
            donation_id=donation.id,
            recipient_org_id=recipient_org.id,
            claimed_by_user_id=current_user.id,
            channel_type="NGO_DISTRIBUTION",
            recipient_pathway="ORGANIZATION",
            claimed_quantity=req.claimed_quantity,
            claimed_portions=req.claimed_portions,
            collected_quantity=0.0,
            delivered_quantity=0.0,
            confirmed_quantity=0.0,
            claim_status="CLAIMED",
            transport_mode=req.transport_mode,
            estimated_pickup_time=req.estimated_pickup_time,
            is_simulated=bool(getattr(donation, "is_simulated", False)),
        )
        db.add(claim)
        await db.flush()

        # 6. Update recipient meals received
        prof_stmt = select(RecipientProfile).where(RecipientProfile.organization_id == recipient_org.id)
        prof_res = await db.execute(prof_stmt)
        rec_profile = prof_res.scalar_one_or_none()
        if rec_profile:
            rec_profile.daily_meals_received_today += req.claimed_portions
            rec_profile.meals_received_past_7_days += req.claimed_portions

        # 7. Audit log transition and traceability
        await AuditLogger.log_state_transition(
            db=db,
            donation_id=donation.id,
            from_state=prev_state,
            to_state=target_state,
            actor_user_id=current_user.id,
            actor_role=current_user.role,
            trigger_event="CLAIM_SUBMITTED",
            reason=f"Claimed {req.claimed_quantity} by {recipient_org.name}. Remaining: {donation.available_quantity}",
        )

        trace_stmt = select(DonationTraceability).where(DonationTraceability.donation_id == donation.id)
        t_res = await db.execute(trace_stmt)
        trace = t_res.scalar_one_or_none()
        if trace:
            log = list(trace.full_trace_log or [])
            log.append({
                "timestamp": datetime.now(timezone.utc).isoformat(),
                "event": "QUANTITY_CLAIMED",
                "claim_id": claim.id,
                "recipient_id": recipient_org.id,
                "recipient_name": recipient_org.name,
                "claimed_quantity": req.claimed_quantity,
                "remaining_quantity": donation.available_quantity,
            })
            trace.full_trace_log = log

        await db.commit()
        await db.refresh(claim)

    NotificationHub.send_notification(
        recipient_phone=recipient_org.contact_phone,
        title="Claim Confirmed",
        message=f"Successfully claimed {req.claimed_portions} portions of {donation.title}.",
        category="CLAIM_CONFIRMED",
        metadata={"claim_id": claim.id, "remaining": donation.available_quantity},
    )

    return _claim_to_response(claim, donation_title=donation.title, recipient_org_name=recipient_org.name)


@router.get("/my", response_model=List[ClaimResponse])
async def list_my_claims(
    current_user: User = Depends(require_roles(["RECIPIENT", "INDIVIDUAL_RECIPIENT", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    if current_user.role == "INDIVIDUAL_RECIPIENT":
        stmt = (
            select(DonationClaim)
            .where(DonationClaim.individual_recipient_user_id == current_user.id)
            .order_by(DonationClaim.created_at.desc())
        )
        claims = (await db.execute(stmt)).scalars().all()
        return [_claim_to_response(c) for c in claims]

    org_stmt = select(Organization).where(Organization.owner_user_id == current_user.id)
    org_res = await db.execute(org_stmt)
    org = org_res.scalar_one_or_none()
    if not org and current_user.role != "ADMIN":
        return []

    stmt = select(DonationClaim)
    if current_user.role != "ADMIN":
        stmt = stmt.where(DonationClaim.recipient_org_id == org.id)
    stmt = stmt.order_by(DonationClaim.created_at.desc())
    res = await db.execute(stmt)
    claims = res.scalars().all()

    return [_claim_to_response(c) for c in claims]


@router.post("/{claim_id}/confirm", response_model=ClaimResponse)
async def confirm_claim_request(
    claim_id: str,
    current_user: User = Depends(require_roles(["DONOR", "INDIVIDUAL", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    """
    PRD v2.0 §5/§7: Donor confirms a pending REQUESTED claim so pickup/volunteer
    handoff can proceed cleanly to CONFIRMED.
    """
    res = await db.execute(select(DonationClaim).where(DonationClaim.id == claim_id))
    claim = res.scalar_one_or_none()
    if not claim:
        raise HTTPException(status_code=404, detail="Claim not found.")

    don_res = await db.execute(select(Donation).where(Donation.id == claim.donation_id))
    donation = don_res.scalar_one_or_none()
    if not donation:
        raise HTTPException(status_code=404, detail="Parent donation not found.")

    if current_user.role != "ADMIN":
        org_res = await db.execute(select(Organization).where(Organization.owner_user_id == current_user.id))
        owner_org = org_res.scalar_one_or_none()
        owns_donation = (
            donation.created_by_user_id == current_user.id
            or (owner_org is not None and donation.donor_org_id == owner_org.id)
        )
        if not owns_donation:
            raise HTTPException(status_code=403, detail="Only the donation owner or an admin may confirm this request.")

    if claim.claim_status not in ("REQUESTED", "PENDING"):
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail=f"Claim in status '{claim.claim_status}' cannot be confirmed.",
        )

    prev_claim_status = claim.claim_status
    claim.claim_status = "CONFIRMED"

    await AuditLogger.log_status_event(
        db=db,
        entity_type="CLAIM",
        entity_id=claim.id,
        from_status=prev_claim_status,
        to_status="CONFIRMED",
        actor_user_id=current_user.id,
        actor_role=current_user.role,
        reason="Donor confirmed recipient request.",
        is_simulated=bool(getattr(claim, "is_simulated", False)),
    )

    notify_user_id = claim.individual_recipient_user_id or claim.claimed_by_user_id
    if notify_user_id:
        u_res = await db.execute(select(User).where(User.id == notify_user_id))
        u = u_res.scalar_one_or_none()
        if u and u.phone_number:
            NotificationHub.send_notification(
                recipient_phone=u.phone_number,
                title="Request Confirmed by Donor",
                message=f"Your request for {claim.claimed_portions} portions of '{donation.title}' has been confirmed.",
                category="CLAIM_CONFIRMED",
                metadata={"claim_id": claim.id, "donation_id": donation.id},
                user_id=u.id,
            )
            await NotificationHub.persist_notification(
                db=db,
                recipient_phone=u.phone_number,
                title="Request Confirmed by Donor",
                message=f"Your request for {claim.claimed_portions} portions of '{donation.title}' has been confirmed.",
                category="CLAIM_CONFIRMED",
                metadata={"claim_id": claim.id, "donation_id": donation.id},
                user_id=u.id,
            )

    await db.commit()
    await db.refresh(claim)
    return _claim_to_response(claim, donation_title=donation.title)


@router.post("/{claim_id}/verify-handover", response_model=ClaimResponse)
async def verify_claim_handover(
    claim_id: str,
    req: HandoverVerificationRequest,
    current_user: User = Depends(require_roles(["RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "DONOR", "INDIVIDUAL", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    """
    FR-19: Human verification at physical handover. Supports confirmation by either
    the recipient or a trusted verifier. Rejection requires a documented reason.
    """
    stmt = select(DonationClaim).where(DonationClaim.id == claim_id)
    res = await db.execute(stmt)
    claim = res.scalar_one_or_none()
    if not claim:
        raise HTTPException(status_code=404, detail="Claim not found.")

    donation_res = await db.execute(select(Donation).where(Donation.id == claim.donation_id))
    donation = donation_res.scalar_one_or_none()
    if not donation:
        raise HTTPException(status_code=404, detail="Parent donation not found.")

    org_res = await db.execute(select(Organization).where(Organization.owner_user_id == current_user.id))
    caller_org = org_res.scalar_one_or_none()
    is_authorized = (
        current_user.role == "ADMIN"
        or donation.created_by_user_id == current_user.id
        or (caller_org is not None and donation.donor_org_id == caller_org.id)
        or (caller_org is not None and claim.recipient_org_id == caller_org.id)
        or claim.individual_recipient_user_id == current_user.id
        or claim.claimed_by_user_id == current_user.id
        or claim.volunteer_user_id == current_user.id
    )
    if not is_authorized:
        raise HTTPException(status_code=403, detail="Not authorized to verify handover for this claim.")

    if claim.claim_status in {"CANCELLED", "REJECTED", "DELIVERED", "DISTRIBUTED"}:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail=f"Claim in status '{claim.claim_status}' cannot be verified again.",
        )

    if not req.accepted and not req.rejection_reason:
        raise HTTPException(status_code=400, detail="A detailed reason is mandatory when rejecting food at handover.")

    verifier_role = (req.verifier_role or "RECIPIENT").strip().upper()
    if verifier_role not in ALLOWED_VERIFIER_ROLES:
        raise HTTPException(
            status_code=400,
            detail=f"Invalid verifier_role '{req.verifier_role}'. Allowed: {sorted(ALLOWED_VERIFIER_ROLES)}.",
        )

    prev_status = claim.claim_status
    claim.handover_verified_at = datetime.now(timezone.utc)
    claim.handover_accepted = req.accepted
    claim.verifier_role = verifier_role
    claim.verified_by_name = req.recipient_signature_name.strip()

    if req.accepted:
        claim.claim_status = "DELIVERED"
        claim.collected_quantity = max(claim.collected_quantity, claim.claimed_quantity)
        claim.delivered_quantity = max(claim.delivered_quantity, claim.claimed_quantity)
        claim.confirmed_quantity = max(claim.confirmed_quantity, claim.claimed_quantity)
    else:
        claim.claim_status = "REJECTED"
        claim.rejection_reason = req.rejection_reason

    await AuditLogger.log_status_event(
        db=db,
        entity_type="CLAIM",
        entity_id=claim.id,
        from_status=prev_status,
        to_status=claim.claim_status,
        actor_user_id=current_user.id,
        actor_role=current_user.role,
        reason=(
            f"Handover accepted by {verifier_role} ({claim.verified_by_name})."
            if req.accepted
            else req.rejection_reason
        ),
        metadata_json={
            "verifier_role": verifier_role,
            "verified_by_name": claim.verified_by_name,
            "temperature_celsius": req.temperature_reading_celsius,
            "sanitary_condition_verified": req.sanitary_condition_verified,
        },
        is_simulated=bool(getattr(claim, "is_simulated", False)),
    )

    # Append to traceability
    trace_stmt = select(DonationTraceability).where(DonationTraceability.donation_id == claim.donation_id)
    t_res = await db.execute(trace_stmt)
    trace = t_res.scalar_one_or_none()
    if trace:
        log = list(trace.full_trace_log or [])
        log.append({
            "timestamp": datetime.now(timezone.utc).isoformat(),
            "event": "HANDOVER_INSPECTION",
            "claim_id": claim.id,
            "accepted": req.accepted,
            "verifier_role": verifier_role,
            "rejection_reason": req.rejection_reason,
            "temperature_celsius": req.temperature_reading_celsius,
            "inspector_name": req.recipient_signature_name,
        })
        trace.full_trace_log = log

    await db.commit()
    await db.refresh(claim)

    return _claim_to_response(claim)
