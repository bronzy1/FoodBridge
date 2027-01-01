from datetime import datetime, timezone
from typing import List
from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from backend.app.core.config import settings
from backend.app.core.database import get_db, haversine_distance_km
from backend.app.models.entities import (
    User,
    Organization,
    VolunteerProfile,
    Donation,
    DonationClaim,
    DonationTraceability,
    RecipientGroup,
    DistributionTask,
    DistributionBatch,
)
from backend.app.schemas.dtos import (
    ClaimResponse,
    DirectVolunteerClaimRequest,
    RecipientGroupCreateRequest,
    RecipientGroupResponse,
    DistributionBatchCreateRequest,
    DistributionBatchResponse,
)
from backend.app.api.deps import get_current_user, require_roles
from backend.app.api.v1.claims import _claim_mutex
from backend.app.services.state_machine import DonationStateMachine
from backend.app.services.audit_logger import AuditLogger
from backend.app.services.notifications import NotificationHub

router = APIRouter(prefix="/distributions", tags=["Dual-Channel Distributions"])


def _to_batch_response(b: DistributionBatch) -> DistributionBatchResponse:
    return DistributionBatchResponse(
        id=b.id,
        allocation_id=b.allocation_id,
        task_id=b.task_id,
        recipient_group_id=b.recipient_group_id,
        recipient_group_name=b.recipient_group.name if b.recipient_group else None,
        recipient_group_area=b.recipient_group.area_label if b.recipient_group else None,
        quantity_distributed=b.quantity_distributed,
        estimated_portions=b.estimated_portions,
        status=b.status,
        notes=b.notes,
        confirmed_at=b.confirmed_at,
        created_at=b.created_at,
    )


@router.get("/groups", response_model=List[RecipientGroupResponse])
async def list_recipient_groups(
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    stmt = select(RecipientGroup).where(RecipientGroup.is_active == True).order_by(RecipientGroup.created_at.desc())
    res = await db.execute(stmt)
    groups = res.scalars().all()
    return [
        RecipientGroupResponse(
            id=g.id,
            name=g.name,
            area_label=g.area_label,
            community_type=g.community_type,
            managed_by_org_id=g.managed_by_org_id,
            approximate_headcount=g.approximate_headcount,
            dietary_notes=g.dietary_notes,
            latitude=g.latitude,
            longitude=g.longitude,
            is_active=g.is_active,
            created_at=g.created_at,
        )
        for g in groups
    ]


@router.post("/groups", response_model=RecipientGroupResponse, status_code=status.HTTP_201_CREATED)
async def create_recipient_group(
    req: RecipientGroupCreateRequest,
    current_user: User = Depends(require_roles(["RECIPIENT", "VOLUNTEER", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    managed_org_id = None
    if current_user.role == "RECIPIENT":
        org_res = await db.execute(select(Organization).where(Organization.owner_user_id == current_user.id))
        org = org_res.scalar_one_or_none()
        if org:
            managed_org_id = org.id
    elif current_user.role == "VOLUNTEER":
        prof_res = await db.execute(select(VolunteerProfile).where(VolunteerProfile.user_id == current_user.id))
        prof = prof_res.scalar_one_or_none()
        if not prof or prof.verification_status != "VERIFIED":
            raise HTTPException(status_code=403, detail="Verified volunteer status required to register community points.")

    group = RecipientGroup(
        name=req.name.strip(),
        area_label=req.area_label.strip(),
        community_type=req.community_type.strip().upper(),
        managed_by_org_id=managed_org_id,
        approximate_headcount=req.approximate_headcount,
        dietary_notes=req.dietary_notes,
        latitude=req.latitude,
        longitude=req.longitude,
        is_active=True,
    )
    db.add(group)
    await AuditLogger.log_admin_action(
        db=db,
        user_id=current_user.id,
        action="RECIPIENT_GROUP_CREATED",
        resource_type="RECIPIENT_GROUP",
        resource_id=group.id,
        details={"name": group.name, "area_label": group.area_label},
    )
    await db.commit()
    await db.refresh(group)
    return RecipientGroupResponse(
        id=group.id,
        name=group.name,
        area_label=group.area_label,
        community_type=group.community_type,
        managed_by_org_id=group.managed_by_org_id,
        approximate_headcount=group.approximate_headcount,
        dietary_notes=group.dietary_notes,
        latitude=group.latitude,
        longitude=group.longitude,
        is_active=group.is_active,
        created_at=group.created_at,
    )


@router.post("/volunteer-claim/{donation_id}", response_model=ClaimResponse, status_code=status.HTTP_201_CREATED)
async def create_direct_volunteer_claim(
    donation_id: str,
    req: DirectVolunteerClaimRequest,
    current_user: User = Depends(require_roles(["VOLUNTEER", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    """
    Atomically allocates portions from a business, organization, or household donation
    directly to a verified volunteer for direct community distribution.
    """
    if req.claimed_quantity <= 0:
        raise HTTPException(status_code=400, detail="Claimed quantity must be greater than zero.")

    prof_res = await db.execute(select(VolunteerProfile).where(VolunteerProfile.user_id == current_user.id))
    vol_profile = prof_res.scalar_one_or_none()

    if current_user.role != "ADMIN":
        if not vol_profile or vol_profile.verification_status != "VERIFIED":
            raise HTTPException(
                status_code=403,
                detail="Only verified volunteers may claim food for direct community distribution.",
            )
        if not vol_profile.is_available:
            raise HTTPException(status_code=400, detail="Switch your availability status to Active before claiming.")
        requested_kg = req.claimed_quantity * settings.KG_PER_MEAL
        if requested_kg > vol_profile.max_carrying_capacity_kg:
            raise HTTPException(
                status_code=400,
                detail=(
                    f"Requested weight ({requested_kg:.1f} kg) exceeds your registered carrying capacity "
                    f"({vol_profile.max_carrying_capacity_kg:.1f} kg)."
                ),
            )

    dropoff_lat = 8.5241
    dropoff_lon = 76.9366
    dropoff_label = "Community Distribution Point (Thiruvananthapuram)"
    if req.recipient_group_id:
        grp_res = await db.execute(select(RecipientGroup).where(RecipientGroup.id == req.recipient_group_id))
        group = grp_res.scalar_one_or_none()
        if not group:
            raise HTTPException(status_code=404, detail="Selected recipient community group not found.")
        dropoff_lat = group.latitude
        dropoff_lon = group.longitude
        dropoff_label = f"{group.name} ({group.area_label})"

    async with _claim_mutex:
        stmt = select(Donation).where(Donation.id == donation_id).with_for_update()
        res = await db.execute(stmt)
        donation = res.scalar_one_or_none()

        if not donation:
            raise HTTPException(status_code=404, detail="Donation not found.")
        if not DonationStateMachine.is_requestable(donation.state):
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail=f"Donation is in state '{donation.state}' and cannot be claimed.",
            )
        consume_by = donation.consume_by_timestamp
        if consume_by.tzinfo is None:
            consume_by = consume_by.replace(tzinfo=timezone.utc)
        if datetime.now(timezone.utc) >= consume_by:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail="Donation has expired past its consume-by deadline and cannot be claimed.",
            )
        if (donation.safety_flag_count or 0) > 0:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail="Donation has unresolved safety flags and cannot be claimed.",
            )
        if (getattr(donation, "allowed_pathways", None) or "BOTH").upper() == "ORGANIZATION":
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="Donor restricted this listing to recipient organizations only.",
            )
        if req.claimed_quantity > donation.available_quantity:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail=(
                    f"Requested quantity ({req.claimed_quantity}) exceeds remaining available "
                    f"quantity ({donation.available_quantity}). Claim refused."
                ),
            )

        prev_state = donation.state
        donation.available_quantity -= req.claimed_quantity
        donation.claimed_quantity += req.claimed_quantity
        target_state = "CLAIMED" if donation.available_quantity == 0 else "PARTIALLY_CLAIMED"

        DonationStateMachine.validate_transition(
            from_state=prev_state,
            to_state=target_state,
            role=current_user.role,
        )
        donation.state = target_state

        claim = DonationClaim(
            donation_id=donation.id,
            recipient_org_id=None,
            claimed_by_user_id=current_user.id,
            channel_type="DIRECT_VOLUNTEER",
            volunteer_user_id=current_user.id,
            claimed_quantity=req.claimed_quantity,
            claimed_portions=req.claimed_portions,
            collected_quantity=0.0,
            delivered_quantity=0.0,
            confirmed_quantity=0.0,
            claim_status="PICKUP_SCHEDULED",
            transport_mode="DIRECT_VOLUNTEER",
        )
        db.add(claim)
        await db.flush()

        distance_km = round(haversine_distance_km(donation.latitude, donation.longitude, dropoff_lat, dropoff_lon), 1)
        task = DistributionTask(
            claim_id=claim.id,
            channel_type="DIRECT_VOLUNTEER",
            volunteer_user_id=current_user.id,
            status="PICKUP_SCHEDULED",
            pickup_lat=donation.latitude,
            pickup_lon=donation.longitude,
            dropoff_lat=dropoff_lat,
            dropoff_lon=dropoff_lon,
            pickup_address=donation.pickup_address,
            dropoff_label=dropoff_label,
            distance_km=distance_km,
            accepted_at=datetime.now(timezone.utc),
        )
        db.add(task)

        if vol_profile:
            vol_profile.active_task_count += 1

        await AuditLogger.log_state_transition(
            db=db,
            donation_id=donation.id,
            from_state=prev_state,
            to_state=target_state,
            actor_user_id=current_user.id,
            actor_role=current_user.role,
            trigger_event="DIRECT_VOLUNTEER_CLAIM",
            reason=f"Volunteer {current_user.full_name} allocated {req.claimed_quantity} portions for direct distribution.",
        )

        trace_res = await db.execute(select(DonationTraceability).where(DonationTraceability.donation_id == donation.id))
        trace = trace_res.scalar_one_or_none()
        if trace:
            log = list(trace.full_trace_log or [])
            log.append({
                "timestamp": datetime.now(timezone.utc).isoformat(),
                "event": "DIRECT_VOLUNTEER_ALLOCATION",
                "claim_id": claim.id,
                "volunteer_user_id": current_user.id,
                "volunteer_name": current_user.full_name,
                "claimed_quantity": req.claimed_quantity,
                "remaining_quantity": donation.available_quantity,
            })
            trace.full_trace_log = log

        await db.commit()
        await db.refresh(claim)

    NotificationHub.send_notification(
        recipient_phone=current_user.phone_number,
        title="Direct Distribution Claimed",
        message=f"Allocated {req.claimed_portions} portions of {donation.title}. Proceed to pickup location.",
        category="DIRECT_VOLUNTEER_CLAIM",
        metadata={"claim_id": claim.id, "donation_id": donation.id},
    )

    return ClaimResponse(
        id=claim.id,
        donation_id=donation.id,
        donation_title=donation.title,
        recipient_org_id=None,
        recipient_org_name=dropoff_label,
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


@router.post("/batches", response_model=DistributionBatchResponse, status_code=status.HTTP_201_CREATED)
async def create_distribution_batch(
    req: DistributionBatchCreateRequest,
    current_user: User = Depends(require_roles(["RECIPIENT", "VOLUNTEER", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    """
    Logs a distribution batch to an anonymized RecipientGroup while strictly enforcing
    that total batched quantity cannot exceed collected (volunteer) or delivered (NGO) quantity.
    """
    async with _claim_mutex:
        return await _create_distribution_batch_locked(req, current_user, db)


async def _create_distribution_batch_locked(
    req: DistributionBatchCreateRequest,
    current_user: User,
    db: AsyncSession,
) -> DistributionBatchResponse:
    alloc_res = await db.execute(select(DonationClaim).where(DonationClaim.id == req.allocation_id))
    allocation = alloc_res.scalar_one_or_none()
    if not allocation:
        raise HTTPException(status_code=404, detail="Allocation record not found.")

    # Authorization check
    if current_user.role == "VOLUNTEER":
        if allocation.volunteer_user_id != current_user.id:
            raise HTTPException(status_code=403, detail="You are not assigned to this allocation.")
    elif current_user.role == "RECIPIENT":
        org_res = await db.execute(select(Organization).where(Organization.owner_user_id == current_user.id))
        org = org_res.scalar_one_or_none()
        if not org or org.id != allocation.recipient_org_id:
            raise HTTPException(status_code=403, detail="Your organization does not own this allocation.")

    grp_res = await db.execute(select(RecipientGroup).where(RecipientGroup.id == req.recipient_group_id))
    group = grp_res.scalar_one_or_none()
    if not group:
        raise HTTPException(status_code=404, detail="Recipient group not found.")

    eligible_ceiling = (
        allocation.delivered_quantity
        if allocation.channel_type == "NGO_DISTRIBUTION"
        else allocation.collected_quantity
    )
    if eligible_ceiling <= 0:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail=(
                "Food must be marked Collected (for volunteers) or Handover Verified/Delivered (for NGOs) "
                "before recording community distribution batches."
            ),
        )

    existing_batches_res = await db.execute(
        select(DistributionBatch).where(
            DistributionBatch.allocation_id == allocation.id,
            DistributionBatch.status != "CANCELLED",
        )
    )
    existing_batches = existing_batches_res.scalars().all()
    existing_sum = sum(b.quantity_distributed for b in existing_batches)

    if existing_sum + req.quantity_distributed > eligible_ceiling + 1e-6:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail=(
                f"Batch quantity ({req.quantity_distributed}) plus existing batches ({existing_sum}) "
                f"exceeds eligible collected/delivered ceiling ({eligible_ceiling})."
            ),
        )

    task_res = await db.execute(select(DistributionTask).where(DistributionTask.claim_id == allocation.id))
    task = task_res.scalar_one_or_none()

    batch = DistributionBatch(
        allocation_id=allocation.id,
        task_id=task.id if task else None,
        recipient_group_id=group.id,
        quantity_distributed=req.quantity_distributed,
        estimated_portions=req.estimated_portions,
        status="DISTRIBUTED",
        notes=req.notes,
    )
    db.add(batch)

    await AuditLogger.log_admin_action(
        db=db,
        user_id=current_user.id,
        action="DISTRIBUTION_BATCH_RECORDED",
        resource_type="DISTRIBUTION_BATCH",
        resource_id=batch.id,
        details={
            "allocation_id": allocation.id,
            "recipient_group_id": group.id,
            "quantity_distributed": req.quantity_distributed,
        },
    )
    await db.commit()
    await db.refresh(batch)
    return _to_batch_response(batch)


@router.get("/batches/my", response_model=List[DistributionBatchResponse])
async def list_my_distribution_batches(
    current_user: User = Depends(require_roles(["RECIPIENT", "VOLUNTEER", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    if current_user.role == "ADMIN":
        stmt = select(DistributionBatch).order_by(DistributionBatch.created_at.desc())
        res = await db.execute(stmt)
        return [_to_batch_response(b) for b in res.scalars().all()]

    if current_user.role == "VOLUNTEER":
        alloc_stmt = select(DonationClaim.id).where(DonationClaim.volunteer_user_id == current_user.id)
    else:
        org_res = await db.execute(select(Organization).where(Organization.owner_user_id == current_user.id))
        org = org_res.scalar_one_or_none()
        if not org:
            return []
        alloc_stmt = select(DonationClaim.id).where(DonationClaim.recipient_org_id == org.id)

    alloc_ids = list((await db.execute(alloc_stmt)).scalars().all())
    if not alloc_ids:
        return []

    stmt = (
        select(DistributionBatch)
        .where(DistributionBatch.allocation_id.in_(alloc_ids))
        .order_by(DistributionBatch.created_at.desc())
    )
    res = await db.execute(stmt)
    return [_to_batch_response(b) for b in res.scalars().all()]


@router.post("/batches/{batch_id}/confirm", response_model=DistributionBatchResponse)
async def confirm_distribution_batch(
    batch_id: str,
    current_user: User = Depends(require_roles(["RECIPIENT", "VOLUNTEER", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    batch_res = await db.execute(select(DistributionBatch).where(DistributionBatch.id == batch_id))
    batch = batch_res.scalar_one_or_none()
    if not batch:
        raise HTTPException(status_code=404, detail="Distribution batch not found.")

    alloc_res = await db.execute(select(DonationClaim).where(DonationClaim.id == batch.allocation_id))
    allocation = alloc_res.scalar_one_or_none()
    if not allocation:
        raise HTTPException(status_code=404, detail="Parent allocation not found.")

    if current_user.role == "VOLUNTEER" and allocation.volunteer_user_id != current_user.id:
        raise HTTPException(status_code=403, detail="Unauthorized to confirm another volunteer's batch.")
    elif current_user.role == "RECIPIENT":
        org_res = await db.execute(select(Organization).where(Organization.owner_user_id == current_user.id))
        org = org_res.scalar_one_or_none()
        if not org or org.id != allocation.recipient_org_id:
            raise HTTPException(status_code=403, detail="Unauthorized to confirm another organization's batch.")

    if batch.status == "CONFIRMED":
        return _to_batch_response(batch)

    now = datetime.now(timezone.utc)
    batch.status = "CONFIRMED"
    batch.confirmed_at = now
    batch.confirmed_by_user_id = current_user.id

    all_batches_res = await db.execute(
        select(DistributionBatch).where(DistributionBatch.allocation_id == allocation.id)
    )
    all_batches = all_batches_res.scalars().all()
    confirmed_sum = sum(b.quantity_distributed for b in all_batches if b.status == "CONFIRMED")

    # Maintain invariant: 0 <= confirmed <= delivered <= collected <= claimed
    allocation.collected_quantity = min(
        allocation.claimed_quantity,
        max(allocation.collected_quantity, confirmed_sum),
    )
    allocation.delivered_quantity = min(
        allocation.collected_quantity,
        max(allocation.delivered_quantity, confirmed_sum),
    )
    allocation.confirmed_quantity = min(
        allocation.delivered_quantity,
        max(allocation.confirmed_quantity, confirmed_sum),
    )
    if allocation.confirmed_quantity >= allocation.claimed_quantity - 1e-6:
        allocation.claim_status = "DISTRIBUTED" if allocation.channel_type == "DIRECT_VOLUNTEER" else "DELIVERED"
        allocation.handover_accepted = True
        allocation.handover_verified_at = allocation.handover_verified_at or now

    if batch.task_id:
        t_res = await db.execute(select(DistributionTask).where(DistributionTask.id == batch.task_id))
        task = t_res.scalar_one_or_none()
        if task and allocation.confirmed_quantity >= allocation.claimed_quantity - 1e-6:
            task.status = "DISTRIBUTED" if task.channel_type == "DIRECT_VOLUNTEER" else "DELIVERED"
            task.completed_at = task.completed_at or now

    trace_res = await db.execute(
        select(DonationTraceability).where(DonationTraceability.donation_id == allocation.donation_id)
    )
    trace = trace_res.scalar_one_or_none()
    if trace:
        log = list(trace.full_trace_log or [])
        log.append({
            "timestamp": now.isoformat(),
            "event": "DISTRIBUTION_BATCH_CONFIRMED",
            "allocation_id": allocation.id,
            "batch_id": batch.id,
            "quantity_confirmed": batch.quantity_distributed,
            "confirmed_by_user_id": current_user.id,
        })
        trace.full_trace_log = log

    await AuditLogger.log_admin_action(
        db=db,
        user_id=current_user.id,
        action="DISTRIBUTION_BATCH_CONFIRMED",
        resource_type="DISTRIBUTION_BATCH",
        resource_id=batch.id,
        details={"allocation_id": allocation.id, "quantity": batch.quantity_distributed},
    )
    await db.commit()
    await db.refresh(batch)

    NotificationHub.send_notification(
        recipient_phone=current_user.phone_number,
        title="Distribution Batch Confirmed",
        message=f"Confirmed distribution of {batch.estimated_portions} portions.",
        category="DISTRIBUTION_CONFIRMED",
        metadata={"batch_id": batch.id, "allocation_id": allocation.id},
    )
    return _to_batch_response(batch)
