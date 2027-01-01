from datetime import datetime, timezone
from typing import List
from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import select, or_
from sqlalchemy.ext.asyncio import AsyncSession

from backend.app.core.database import get_db, haversine_distance_km
from backend.app.models.entities import (
    User,
    VolunteerProfile,
    DonationClaim,
    Donation,
    Organization,
    DistributionTask,
    DonationTraceability,
)
from backend.app.schemas.dtos import (
    VolunteerProfileCreateRequest,
    VolunteerProfileResponse,
    DistributionTaskResponse,
    TaskStatusUpdateRequest,
    TaskFailureReportRequest,
)
from backend.app.services.state_machine import DonationStateMachine
from backend.app.api.deps import require_roles
from backend.app.api.v1.claims import _claim_mutex
from backend.app.services.audit_logger import AuditLogger
from backend.app.services.notifications import NotificationHub

router = APIRouter(prefix="/volunteers", tags=["Volunteer Coordination"])

ALLOWED_TASK_PROGRESSIONS = {
    "PICKUP_SCHEDULED": {"COLLECTED", "FAILED", "CANCELLED"},
    "COLLECTED": {"IN_TRANSIT", "DELIVERED", "DISTRIBUTED", "FAILED"},
    "IN_TRANSIT": {"DELIVERED", "DISTRIBUTED", "FAILED"},
    "FAILED": {"AVAILABLE", "CANCELLED"},
}


def _to_profile_response(profile: VolunteerProfile, user: User) -> VolunteerProfileResponse:
    return VolunteerProfileResponse(
        id=profile.id,
        user_id=profile.user_id,
        full_name=user.full_name,
        phone_number=user.phone_number,
        vehicle_type=profile.vehicle_type,
        max_carrying_capacity_kg=profile.max_carrying_capacity_kg,
        is_available=profile.is_available,
        current_lat=profile.current_lat,
        current_lon=profile.current_lon,
        verification_status=profile.verification_status,
        id_document_type=profile.id_document_type,
        id_document_url=profile.id_document_url,
        service_radius_km=profile.service_radius_km,
        active_task_count=profile.active_task_count,
        completed_distributions_count=profile.completed_distributions_count,
        reliability_score=profile.reliability_score,
        reviewer_notes=profile.reviewer_notes,
        reviewed_at=profile.reviewed_at,
        created_at=profile.created_at,
    )


def _format_task_row(
    task_id: str,
    claim: DonationClaim,
    donation: Donation,
    channel_type: str,
    task_status: str,
    volunteer_user_id: str | None,
    volunteer_name: str | None,
    pickup_lat: float,
    pickup_lon: float,
    dropoff_lat: float,
    dropoff_lon: float,
    dropoff_label: str,
    distance_km: float,
    accepted_at: datetime | None,
    collected_at: datetime | None,
    completed_at: datetime | None,
    created_at: datetime | None,
) -> DistributionTaskResponse:
    donor_label = (
        donation.donor_display_label
        or (donation.donor_org.name if donation.donor_org else None)
        or "Verified Donor"
    )
    masked_unassigned = (
        (donation.donor_type == "INDIVIDUAL" or claim.recipient_pathway == "INDIVIDUAL")
        and volunteer_user_id is None
    )
    address = (
        "Approximate pickup zone (exact address unlocked upon task assignment)"
        if masked_unassigned
        else donation.pickup_address
    )
    safe_dropoff_label = (
        "Approximate dropoff area (individual recipient details masked until assigned)"
        if (claim.recipient_pathway == "INDIVIDUAL" and volunteer_user_id is None)
        else dropoff_label
    )
    out_pickup_lat = round(pickup_lat, 2) if masked_unassigned else pickup_lat
    out_pickup_lon = round(pickup_lon, 2) if masked_unassigned else pickup_lon

    return DistributionTaskResponse(
        task_id=task_id,
        claim_id=claim.id,
        channel_type=channel_type,
        status=task_status,
        volunteer_user_id=volunteer_user_id,
        volunteer_name=volunteer_name,
        donation_id=donation.id,
        donation_title=donation.title,
        donor_label=donor_label,
        food_source_type=donation.food_source_type or "COMMERCIAL_PREPARED",
        portions=claim.claimed_portions,
        claimed_quantity=claim.claimed_quantity,
        collected_quantity=claim.collected_quantity,
        delivered_quantity=claim.delivered_quantity,
        confirmed_quantity=claim.confirmed_quantity,
        pickup_address=address,
        pickup_lat=out_pickup_lat,
        pickup_lon=out_pickup_lon,
        dropoff_label=safe_dropoff_label,
        dropoff_lat=dropoff_lat,
        dropoff_lon=dropoff_lon,
        distance_km=round(distance_km, 1),
        estimated_minutes=int(distance_km * 2.5 + 15),
        consume_by=donation.consume_by_timestamp,
        accepted_at=accepted_at,
        collected_at=collected_at,
        completed_at=completed_at,
        created_at=created_at,
    )


@router.post("/profile", response_model=VolunteerProfileResponse, status_code=status.HTTP_201_CREATED)
async def register_or_update_volunteer_profile(
    req: VolunteerProfileCreateRequest,
    current_user: User = Depends(require_roles(["VOLUNTEER", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    document_url = (req.id_document_url or "").strip()
    if not (
        document_url.startswith("/uploads/")
        or document_url.startswith("https://")
        or document_url.startswith("http://")
    ):
        raise HTTPException(
            status_code=400,
            detail="ID document URL must be an /uploads/ path or an http(s) URL.",
        )

    stmt = select(VolunteerProfile).where(VolunteerProfile.user_id == current_user.id)
    res = await db.execute(stmt)
    profile = res.scalar_one_or_none()

    if profile is None:
        profile = VolunteerProfile(
            user_id=current_user.id,
            vehicle_type=req.vehicle_type.strip().upper(),
            max_carrying_capacity_kg=req.max_carrying_capacity_kg,
            service_radius_km=req.service_radius_km,
            current_lat=req.current_lat,
            current_lon=req.current_lon,
            id_document_type=req.id_document_type.strip().upper(),
            id_document_url=req.id_document_url.strip(),
            is_available=req.is_available,
            verification_status="PENDING",
        )
        db.add(profile)
    else:
        profile.vehicle_type = req.vehicle_type.strip().upper()
        profile.max_carrying_capacity_kg = req.max_carrying_capacity_kg
        profile.service_radius_km = req.service_radius_km
        profile.current_lat = req.current_lat
        profile.current_lon = req.current_lon
        profile.id_document_type = req.id_document_type.strip().upper()
        profile.id_document_url = req.id_document_url.strip()
        profile.is_available = req.is_available

    await AuditLogger.log_admin_action(
        db=db,
        user_id=current_user.id,
        action="VOLUNTEER_PROFILE_SUBMITTED",
        resource_type="VOLUNTEER_PROFILE",
        resource_id=current_user.id,
        details={"vehicle_type": profile.vehicle_type, "capacity_kg": profile.max_carrying_capacity_kg},
    )
    await db.commit()
    await db.refresh(profile)
    return _to_profile_response(profile, current_user)


@router.get("/profile/my", response_model=VolunteerProfileResponse)
async def get_my_volunteer_profile(
    current_user: User = Depends(require_roles(["VOLUNTEER", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    res = await db.execute(select(VolunteerProfile).where(VolunteerProfile.user_id == current_user.id))
    profile = res.scalar_one_or_none()
    if not profile:
        raise HTTPException(status_code=404, detail="Volunteer profile not registered yet.")
    return _to_profile_response(profile, current_user)


@router.patch("/profile/availability", response_model=VolunteerProfileResponse)
async def toggle_volunteer_availability(
    is_available: bool,
    current_user: User = Depends(require_roles(["VOLUNTEER", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    res = await db.execute(select(VolunteerProfile).where(VolunteerProfile.user_id == current_user.id))
    profile = res.scalar_one_or_none()
    if not profile:
        raise HTTPException(status_code=404, detail="Volunteer profile not registered yet.")
    profile.is_available = is_available
    await db.commit()
    await db.refresh(profile)
    return _to_profile_response(profile, current_user)


@router.get("/tasks", response_model=List[DistributionTaskResponse])
async def list_volunteer_tasks(
    current_user: User = Depends(require_roles(["VOLUNTEER", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    """
    Lists available NGO-assisted transport tasks plus active/completed tasks assigned to the
    logged-in verified volunteer across both DIRECT_VOLUNTEER and VOLUNTEER_ASSISTED_NGO channels.
    """
    if current_user.role != "ADMIN":
        prof_res = await db.execute(select(VolunteerProfile).where(VolunteerProfile.user_id == current_user.id))
        profile = prof_res.scalar_one_or_none()
        if not profile or profile.verification_status != "VERIFIED":
            raise HTTPException(
                status_code=403,
                detail="Volunteer verification required before viewing or accepting delivery tasks.",
            )

    tasks_out: List[DistributionTaskResponse] = []
    seen_claim_ids = set()

    # 1. Explicit DistributionTask rows
    task_stmt = select(DistributionTask, DonationClaim, Donation).join(
        DonationClaim, DistributionTask.claim_id == DonationClaim.id
    ).join(
        Donation, DonationClaim.donation_id == Donation.id
    )
    if current_user.role != "ADMIN":
        task_stmt = task_stmt.where(
            or_(
                DistributionTask.status == "AVAILABLE",
                DistributionTask.volunteer_user_id == current_user.id,
            )
        )
    task_stmt = task_stmt.order_by(DistributionTask.created_at.desc())
    task_rows = (await db.execute(task_stmt)).all()

    for task, claim, donation in task_rows:
        seen_claim_ids.add(claim.id)
        vol_name = None
        if task.volunteer_user_id:
            u_res = await db.execute(select(User.full_name).where(User.id == task.volunteer_user_id))
            vol_name = u_res.scalar_one_or_none()
        tasks_out.append(
            _format_task_row(
                task_id=task.id,
                claim=claim,
                donation=donation,
                channel_type=task.channel_type,
                task_status=task.status,
                volunteer_user_id=task.volunteer_user_id,
                volunteer_name=vol_name,
                pickup_lat=task.pickup_lat,
                pickup_lon=task.pickup_lon,
                dropoff_lat=task.dropoff_lat,
                dropoff_lon=task.dropoff_lon,
                dropoff_label=task.dropoff_label or "Community Point",
                distance_km=task.distance_km,
                accepted_at=task.accepted_at,
                collected_at=task.collected_at,
                completed_at=task.completed_at,
                created_at=task.created_at,
            )
        )

    # 2. Backward-compatible NGO VOLUNTEER_ASSISTED claims without a pre-created DistributionTask row
    claim_stmt = (
        select(DonationClaim, Donation, Organization)
        .join(Donation, DonationClaim.donation_id == Donation.id)
        .join(Organization, DonationClaim.recipient_org_id == Organization.id)
        .where(
            DonationClaim.transport_mode == "VOLUNTEER_ASSISTED",
            DonationClaim.claim_status != "CANCELLED",
        )
    )
    if current_user.role != "ADMIN":
        claim_stmt = claim_stmt.where(
            or_(
                DonationClaim.claim_status == "CLAIMED",
                DonationClaim.volunteer_user_id == current_user.id,
            )
        )
    claim_rows = (await db.execute(claim_stmt)).all()

    for claim, donation, recipient in claim_rows:
        if claim.id in seen_claim_ids:
            continue
        distance = haversine_distance_km(
            donation.latitude, donation.longitude,
            recipient.latitude, recipient.longitude,
        )
        task_status = "AVAILABLE" if claim.claim_status == "CLAIMED" and claim.volunteer_user_id is None else claim.claim_status
        tasks_out.append(
            _format_task_row(
                task_id=claim.id,
                claim=claim,
                donation=donation,
                channel_type="VOLUNTEER_ASSISTED_NGO",
                task_status=task_status,
                volunteer_user_id=claim.volunteer_user_id,
                volunteer_name=None,
                pickup_lat=donation.latitude,
                pickup_lon=donation.longitude,
                dropoff_lat=recipient.latitude,
                dropoff_lon=recipient.longitude,
                dropoff_label=f"{recipient.name}, {recipient.city}",
                distance_km=distance,
                accepted_at=None,
                collected_at=claim.pickup_verified_at,
                completed_at=claim.handover_verified_at,
                created_at=claim.created_at,
            )
        )

    return tasks_out


@router.post("/tasks/{task_id}/accept")
async def accept_volunteer_task(
    task_id: str,
    current_user: User = Depends(require_roles(["VOLUNTEER", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    prof_res = await db.execute(select(VolunteerProfile).where(VolunteerProfile.user_id == current_user.id))
    profile = prof_res.scalar_one_or_none()
    if current_user.role != "ADMIN":
        if not profile or profile.verification_status != "VERIFIED":
            raise HTTPException(status_code=403, detail="Only verified volunteers may accept delivery tasks.")

    async with _claim_mutex:
        task_res = await db.execute(
            select(DistributionTask).where(
                or_(DistributionTask.id == task_id, DistributionTask.claim_id == task_id)
            ).with_for_update()
        )
        task = task_res.scalar_one_or_none()

        if task is not None:
            if task.status != "AVAILABLE" or task.volunteer_user_id is not None:
                raise HTTPException(
                    status_code=status.HTTP_409_CONFLICT,
                    detail="This task has already been claimed by another volunteer.",
                )
            claim_res = await db.execute(
                select(DonationClaim).where(DonationClaim.id == task.claim_id).with_for_update()
            )
            claim = claim_res.scalar_one_or_none()
        else:
            claim_res = await db.execute(
                select(DonationClaim).where(DonationClaim.id == task_id).with_for_update()
            )
            claim = claim_res.scalar_one_or_none()
            if not claim:
                raise HTTPException(status_code=404, detail="Transport task not found.")
            if claim.claim_status != "CLAIMED" or claim.volunteer_user_id is not None:
                raise HTTPException(
                    status_code=status.HTTP_409_CONFLICT,
                    detail="This delivery task has already been claimed by another volunteer.",
                )

            don_res = await db.execute(select(Donation).where(Donation.id == claim.donation_id))
            donation = don_res.scalar_one_or_none()
            rec_res = await db.execute(select(Organization).where(Organization.id == claim.recipient_org_id))
            recipient = rec_res.scalar_one_or_none()
            p_lat = donation.latitude if donation else 8.5060
            p_lon = donation.longitude if donation else 76.9569
            d_lat = recipient.latitude if recipient else 8.5241
            d_lon = recipient.longitude if recipient else 76.9366
            d_label = f"{recipient.name}, {recipient.city}" if recipient else "Verified Shelter"
            dist = haversine_distance_km(p_lat, p_lon, d_lat, d_lon)

            task = DistributionTask(
                claim_id=claim.id,
                channel_type="VOLUNTEER_ASSISTED_NGO",
                volunteer_user_id=None,
                status="AVAILABLE",
                pickup_lat=p_lat,
                pickup_lon=p_lon,
                dropoff_lat=d_lat,
                dropoff_lon=d_lon,
                pickup_address=donation.pickup_address if donation else None,
                dropoff_label=d_label,
                distance_km=round(dist, 1),
            )
            db.add(task)
            await db.flush()

        now = datetime.now(timezone.utc)
        task.volunteer_user_id = current_user.id
        task.status = "PICKUP_SCHEDULED"
        task.accepted_at = now

        if claim:
            claim.volunteer_user_id = current_user.id
            claim.claim_status = "PICKUP_SCHEDULED"

            trace_res = await db.execute(
                select(DonationTraceability).where(DonationTraceability.donation_id == claim.donation_id)
            )
            trace = trace_res.scalar_one_or_none()
            if trace:
                log = list(trace.full_trace_log or [])
                log.append({
                    "timestamp": now.isoformat(),
                    "event": "VOLUNTEER_TASK_ACCEPTED",
                    "task_id": task.id,
                    "claim_id": claim.id,
                    "volunteer_user_id": current_user.id,
                    "volunteer_name": current_user.full_name,
                })
                trace.full_trace_log = log

        if profile:
            profile.active_task_count += 1

        await AuditLogger.log_admin_action(
            db=db,
            user_id=current_user.id,
            action="VOLUNTEER_TASK_ACCEPTED",
            resource_type="DISTRIBUTION_TASK",
            resource_id=task.id,
            details={"claim_id": claim.id if claim else task_id, "channel": task.channel_type},
        )
        await db.commit()

    NotificationHub.send_notification(
        recipient_phone=current_user.phone_number,
        title="Volunteer Task Confirmed",
        message=f"You accepted delivery task #{task.id[:8]}. Proceed to donor pickup location.",
        category="VOLUNTEER_ASSIGNED",
        metadata={"task_id": task.id, "claim_id": task.claim_id},
    )

    return {
        "message": "Task accepted successfully.",
        "task_id": task.id,
        "claim_id": task.claim_id,
        "status": "PICKUP_SCHEDULED",
    }


@router.post("/tasks/{task_id}/decline")
async def decline_volunteer_task(
    task_id: str,
    current_user: User = Depends(require_roles(["VOLUNTEER", "ADMIN"])),
):
    return {"message": "Task declined. Remaining available for other route matches.", "task_id": task_id}


@router.post("/tasks/{task_id}/status")
async def update_volunteer_task_status(
    task_id: str,
    req: TaskStatusUpdateRequest,
    current_user: User = Depends(require_roles(["VOLUNTEER", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    target_status = req.status.strip().upper()
    task_res = await db.execute(
        select(DistributionTask).where(
            or_(DistributionTask.id == task_id, DistributionTask.claim_id == task_id)
        )
    )
    task = task_res.scalar_one_or_none()
    if not task:
        raise HTTPException(status_code=404, detail="Distribution task not found.")

    if current_user.role != "ADMIN" and task.volunteer_user_id != current_user.id:
        raise HTTPException(status_code=403, detail="Only the assigned volunteer may update this task.")

    allowed_next = ALLOWED_TASK_PROGRESSIONS.get(task.status, set())
    if target_status not in allowed_next:
        raise HTTPException(
            status_code=400,
            detail=f"Cannot transition task from '{task.status}' to '{target_status}'. Allowed: {sorted(allowed_next)}.",
        )

    claim_res = await db.execute(select(DonationClaim).where(DonationClaim.id == task.claim_id))
    claim = claim_res.scalar_one_or_none()
    if not claim:
        raise HTTPException(status_code=404, detail="Allocation claim missing.")

    now = datetime.now(timezone.utc)
    task.status = target_status
    claim.claim_status = target_status

    if target_status == "COLLECTED":
        task.collected_at = now
        claim.pickup_verified_at = now
        claim.collected_quantity = claim.claimed_quantity
    elif target_status in ("DELIVERED", "DISTRIBUTED"):
        task.completed_at = now
        claim.collected_quantity = max(claim.collected_quantity, claim.claimed_quantity)
        claim.delivered_quantity = claim.claimed_quantity
        if task.volunteer_user_id:
            prof_res = await db.execute(
                select(VolunteerProfile).where(VolunteerProfile.user_id == task.volunteer_user_id)
            )
            vol_prof = prof_res.scalar_one_or_none()
            if vol_prof:
                vol_prof.active_task_count = max(0, vol_prof.active_task_count - 1)
                vol_prof.completed_distributions_count += 1

    trace_res = await db.execute(
        select(DonationTraceability).where(DonationTraceability.donation_id == claim.donation_id)
    )
    trace = trace_res.scalar_one_or_none()
    if trace:
        log = list(trace.full_trace_log or [])
        log.append({
            "timestamp": now.isoformat(),
            "event": f"VOLUNTEER_STATUS_{target_status}",
            "task_id": task.id,
            "claim_id": claim.id,
            "volunteer_user_id": current_user.id,
            "notes": req.notes,
        })
        trace.full_trace_log = log

    await AuditLogger.log_admin_action(
        db=db,
        user_id=current_user.id,
        action=f"TASK_STATUS_{target_status}",
        resource_type="DISTRIBUTION_TASK",
        resource_id=task.id,
        details={"claim_id": claim.id, "notes": req.notes},
    )
    await db.commit()

    NotificationHub.send_notification(
        recipient_phone=current_user.phone_number,
        title="Delivery Status Updated",
        message=f"Task #{task.id[:8]} marked as {target_status.replace('_', ' ')}.",
        category="VOLUNTEER_STATUS_UPDATE",
        metadata={"task_id": task.id, "status": target_status},
    )

    return {
        "message": f"Task updated to {target_status}.",
        "task_id": task.id,
        "claim_id": claim.id,
        "status": task.status,
        "prd_status": DonationStateMachine.to_prd_status(task.status),
        "collected_quantity": claim.collected_quantity,
        "delivered_quantity": claim.delivered_quantity,
        "confirmed_quantity": claim.confirmed_quantity,
    }


@router.post("/tasks/{task_id}/report-failed")
async def report_failed_delivery_and_escalate(
    task_id: str,
    req: TaskFailureReportRequest,
    current_user: User = Depends(require_roles(["VOLUNTEER", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    """
    FR-20: Reports a failed pickup/delivery with mandatory logged reason.
    Supports escalating to Admin review and optionally releasing the task back to
    the AVAILABLE pool for reassignment.
    """
    task_res = await db.execute(
        select(DistributionTask).where(
            or_(DistributionTask.id == task_id, DistributionTask.claim_id == task_id)
        )
    )
    task = task_res.scalar_one_or_none()
    if not task:
        raise HTTPException(status_code=404, detail="Distribution task not found.")

    if current_user.role != "ADMIN" and task.volunteer_user_id != current_user.id:
        raise HTTPException(status_code=403, detail="Only the assigned volunteer or admin may report a failed delivery.")

    claim_res = await db.execute(select(DonationClaim).where(DonationClaim.id == task.claim_id))
    claim = claim_res.scalar_one_or_none()
    if not claim:
        raise HTTPException(status_code=404, detail="Allocation claim missing.")

    prev_task_status = task.status
    prev_vol_id = task.volunteer_user_id
    reason_text = req.reason.strip()
    now = datetime.now(timezone.utc)

    task.failure_reason = reason_text
    task.escalation_status = "ESCALATED" if req.escalate_to_admin else "NONE"

    if prev_vol_id:
        prof_res = await db.execute(select(VolunteerProfile).where(VolunteerProfile.user_id == prev_vol_id))
        vol_prof = prof_res.scalar_one_or_none()
        if vol_prof:
            vol_prof.active_task_count = max(0, vol_prof.active_task_count - 1)

    if req.reassign_to_pool:
        task.status = "AVAILABLE"
        task.volunteer_user_id = None
        task.reassigned_count = (task.reassigned_count or 0) + 1
        task.escalation_status = "REASSIGNED" if not req.escalate_to_admin else "ESCALATED"
        claim.volunteer_user_id = None
        claim.claim_status = "CLAIMED"
    else:
        task.status = "FAILED"
        claim.claim_status = "FAILED"
        claim.rejection_reason = reason_text

    await AuditLogger.log_status_event(
        db=db,
        entity_type="TASK",
        entity_id=task.id,
        from_status=prev_task_status,
        to_status=task.status,
        actor_user_id=current_user.id,
        actor_role=current_user.role,
        reason=reason_text,
        metadata_json={
            "claim_id": claim.id,
            "previous_volunteer_id": prev_vol_id,
            "reassign_to_pool": req.reassign_to_pool,
            "escalate_to_admin": req.escalate_to_admin,
        },
        is_simulated=bool(getattr(claim, "is_simulated", False)),
    )
    await AuditLogger.log_admin_action(
        db=db,
        user_id=current_user.id,
        action="DELIVERY_FAILURE_ESCALATED",
        resource_type="DISTRIBUTION_TASK",
        resource_id=task.id,
        reason=reason_text,
        details={
            "claim_id": claim.id,
            "reassign_to_pool": req.reassign_to_pool,
            "escalate_to_admin": req.escalate_to_admin,
            "new_status": task.status,
        },
    )

    trace_res = await db.execute(
        select(DonationTraceability).where(DonationTraceability.donation_id == claim.donation_id)
    )
    trace = trace_res.scalar_one_or_none()
    if trace:
        log = list(trace.full_trace_log or [])
        log.append({
            "timestamp": now.isoformat(),
            "event": "DELIVERY_FAILED_ESCALATED",
            "task_id": task.id,
            "claim_id": claim.id,
            "reason": reason_text,
            "reassigned_to_pool": req.reassign_to_pool,
            "escalated_to_admin": req.escalate_to_admin,
        })
        trace.full_trace_log = log

    await db.commit()

    NotificationHub.send_notification(
        recipient_phone=current_user.phone_number,
        title="Delivery Failure Logged",
        message=(
            f"Task #{task.id[:8]} marked {task.status} and logged for escalation/reassignment."
        ),
        category="DELIVERY_ESCALATION",
        metadata={"task_id": task.id, "claim_id": claim.id, "reason": reason_text},
    )

    return {
        "message": "Failed delivery logged and escalated.",
        "task_id": task.id,
        "claim_id": claim.id,
        "status": task.status,
        "escalation_status": task.escalation_status,
        "reassigned_count": task.reassigned_count,
        "failure_reason": task.failure_reason,
    }
