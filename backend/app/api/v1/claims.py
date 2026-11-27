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

        # Check state validity for claims
        if donation.state not in ["AVAILABLE", "MATCHED", "PARTIALLY_CLAIMED"]:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail=f"Donation is in state '{donation.state}' and is not available for claiming.",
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
            claimed_quantity=req.claimed_quantity,
            claimed_portions=req.claimed_portions,
            collected_quantity=0.0,
            delivered_quantity=0.0,
            confirmed_quantity=0.0,
            claim_status="CLAIMED",
            transport_mode=req.transport_mode,
            estimated_pickup_time=req.estimated_pickup_time,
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

    return ClaimResponse(
        id=claim.id,
        donation_id=donation.id,
        donation_title=donation.title,
        recipient_org_id=recipient_org.id,
        recipient_org_name=recipient_org.name,
        channel_type=claim.channel_type,
        volunteer_user_id=claim.volunteer_user_id,
        claimed_quantity=claim.claimed_quantity,
        claimed_portions=claim.claimed_portions,
        collected_quantity=claim.collected_quantity,
        delivered_quantity=claim.delivered_quantity,
        confirmed_quantity=claim.confirmed_quantity,
        claim_status=claim.claim_status,
        transport_mode=claim.transport_mode,
        estimated_pickup_time=claim.estimated_pickup_time,
        pickup_verified_at=claim.pickup_verified_at,
        handover_verified_at=claim.handover_verified_at,
        handover_accepted=claim.handover_accepted,
        rejection_reason=claim.rejection_reason,
        created_at=claim.created_at,
    )


@router.get("/my", response_model=List[ClaimResponse])
async def list_my_claims(
    current_user: User = Depends(require_roles(["RECIPIENT", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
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

    return [
        ClaimResponse(
            id=c.id,
            donation_id=c.donation_id,
            donation_title=c.donation.title if c.donation else None,
            recipient_org_id=c.recipient_org_id,
            recipient_org_name=c.recipient_org.name if c.recipient_org else None,
            channel_type=c.channel_type,
            volunteer_user_id=c.volunteer_user_id,
            claimed_quantity=c.claimed_quantity,
            claimed_portions=c.claimed_portions,
            collected_quantity=c.collected_quantity,
            delivered_quantity=c.delivered_quantity,
            confirmed_quantity=c.confirmed_quantity,
            claim_status=c.claim_status,
            transport_mode=c.transport_mode,
            estimated_pickup_time=c.estimated_pickup_time,
            pickup_verified_at=c.pickup_verified_at,
            handover_verified_at=c.handover_verified_at,
            handover_accepted=c.handover_accepted,
            rejection_reason=c.rejection_reason,
            created_at=c.created_at,
        )
        for c in claims
    ]


@router.post("/{claim_id}/verify-handover", response_model=ClaimResponse)
async def verify_claim_handover(
    claim_id: str,
    req: HandoverVerificationRequest,
    current_user: User = Depends(require_roles(["RECIPIENT", "DONOR", "INDIVIDUAL", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    """
    Human verification at physical handover. Recipient can accept or reject.
    Rejection requires a documented reason.
    """
    stmt = select(DonationClaim).where(DonationClaim.id == claim_id)
    res = await db.execute(stmt)
    claim = res.scalar_one_or_none()
    if not claim:
        raise HTTPException(status_code=404, detail="Claim not found.")

    if not req.accepted and not req.rejection_reason:
        raise HTTPException(status_code=400, detail="A detailed reason is mandatory when rejecting food at handover.")

    claim.handover_verified_at = datetime.now(timezone.utc)
    claim.handover_accepted = req.accepted

    if req.accepted:
        claim.claim_status = "DELIVERED"
        claim.collected_quantity = max(claim.collected_quantity, claim.claimed_quantity)
        claim.delivered_quantity = max(claim.delivered_quantity, claim.claimed_quantity)
        claim.confirmed_quantity = max(claim.confirmed_quantity, claim.claimed_quantity)
    else:
        claim.claim_status = "REJECTED"
        claim.rejection_reason = req.rejection_reason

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
            "rejection_reason": req.rejection_reason,
            "temperature_celsius": req.temperature_reading_celsius,
            "inspector_name": req.recipient_signature_name,
        })
        trace.full_trace_log = log

    await db.commit()
    await db.refresh(claim)

    return ClaimResponse(
        id=claim.id,
        donation_id=claim.donation_id,
        donation_title=claim.donation.title if claim.donation else None,
        recipient_org_id=claim.recipient_org_id,
        recipient_org_name=claim.recipient_org.name if claim.recipient_org else None,
        channel_type=claim.channel_type,
        volunteer_user_id=claim.volunteer_user_id,
        claimed_quantity=claim.claimed_quantity,
        claimed_portions=claim.claimed_portions,
        collected_quantity=claim.collected_quantity,
        delivered_quantity=claim.delivered_quantity,
        confirmed_quantity=claim.confirmed_quantity,
        claim_status=claim.claim_status,
        transport_mode=claim.transport_mode,
        estimated_pickup_time=claim.estimated_pickup_time,
        pickup_verified_at=claim.pickup_verified_at,
        handover_verified_at=claim.handover_verified_at,
        handover_accepted=claim.handover_accepted,
        rejection_reason=claim.rejection_reason,
        created_at=claim.created_at,
    )
