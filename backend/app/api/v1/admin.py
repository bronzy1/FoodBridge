from typing import List, Optional
from datetime import datetime, timezone
from fastapi import APIRouter, Depends, HTTPException, Query
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession
from backend.app.core.database import get_db
from backend.app.models.entities import (
    User,
    Organization,
    OrganizationVerification,
    IndividualRecipientProfile,
    SafetyFlag,
    AuditLog,
    AdminAction,
    StatusEvent,
    Donation,
    DonationClaim,
    DistributionTask,
    VolunteerProfile,
)
from backend.app.schemas.dtos import (
    VerificationReviewRequest,
    VolunteerReviewRequest,
    IndividualRecipientReviewRequest,
    AdminRankingOverrideRequest,
    AdminTaskReassignRequest,
    AdminFlagDonationRequest,
    ChannelMetricsBreakdown,
    ChannelSummaryResponse,
    StatusEventResponse,
    AdminActionResponse,
)
from backend.app.api.deps import require_roles
from backend.app.services.audit_logger import AuditLogger
from backend.app.services.notifications import NotificationHub

router = APIRouter(prefix="/admin", tags=["Admin Portal"])


@router.get("/verifications/queue")
async def list_pending_verifications(
    current_user: User = Depends(require_roles(["ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    stmt = (
        select(OrganizationVerification, Organization)
        .join(Organization, OrganizationVerification.organization_id == Organization.id)
        .where(OrganizationVerification.status == "SUBMITTED")
    )
    res = await db.execute(stmt)
    rows = res.all()
    return [
        {
            "verification_id": v.id,
            "organization_id": o.id,
            "organization_name": o.name,
            "org_type": o.org_type,
            "role_type": o.role_type,
            "fssai_license": o.fssai_license_number,
            "darpan_id": o.darpan_registration_id,
            "document_type": v.document_type,
            "document_url": v.document_url,
            "submitted_at": v.created_at,
        }
        for v, o in rows
    ]


@router.post("/verifications/{verification_id}/review")
async def review_organization_verification(
    verification_id: str,
    req: VerificationReviewRequest,
    current_user: User = Depends(require_roles(["ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    stmt = select(OrganizationVerification).where(OrganizationVerification.id == verification_id)
    res = await db.execute(stmt)
    v = res.scalar_one_or_none()
    if not v:
        raise HTTPException(status_code=404, detail="Verification submission not found.")

    v.status = "APPROVED" if req.approved else "REJECTED"
    v.reviewed_by_admin_id = current_user.id
    v.reviewer_notes = req.reviewer_notes
    v.reviewed_at = datetime.now(timezone.utc)

    org_stmt = select(Organization).where(Organization.id == v.organization_id)
    org_res = await db.execute(org_stmt)
    org = org_res.scalar_one_or_none()
    if org:
        org.verification_status = "VERIFIED" if req.approved else "REJECTED"

    await AuditLogger.log_admin_action(
        db=db,
        user_id=current_user.id,
        action="REVIEW_ORGANIZATION_VERIFICATION",
        resource_type="ORGANIZATION",
        resource_id=v.organization_id,
        details={"approved": req.approved, "notes": req.reviewer_notes},
    )

    await db.commit()

    if org:
        NotificationHub.send_notification(
            recipient_phone=org.contact_phone,
            title="Verification Update",
            message=f"Your organization {org.name} verification status is now: {org.verification_status}.",
            category="VERIFICATION_STATUS",
        )

    return {"message": "Verification reviewed successfully.", "status": v.status}


@router.get("/safety-flags")
async def list_safety_flags(
    current_user: User = Depends(require_roles(["ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    stmt = select(SafetyFlag).order_by(SafetyFlag.created_at.desc())
    res = await db.execute(stmt)
    flags = res.scalars().all()
    return flags


@router.post("/safety-flags/{flag_id}/resolve")
async def resolve_safety_flag(
    flag_id: str,
    resolution_notes: str = Query(..., min_length=2, max_length=1000),
    current_user: User = Depends(require_roles(["ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    stmt = select(SafetyFlag).where(SafetyFlag.id == flag_id)
    res = await db.execute(stmt)
    flag = res.scalar_one_or_none()
    if not flag:
        raise HTTPException(status_code=404, detail="Safety flag not found.")
    if flag.is_resolved:
        raise HTTPException(status_code=409, detail="Safety flag is already resolved.")

    flag.is_resolved = True
    flag.resolved_by_admin_id = current_user.id
    flag.resolution_notes = resolution_notes

    # Decrement flag count on donation
    don_stmt = select(Donation).where(Donation.id == flag.donation_id)
    don_res = await db.execute(don_stmt)
    don = don_res.scalar_one_or_none()
    if don and don.safety_flag_count > 0:
        don.safety_flag_count -= 1

    await AuditLogger.log_admin_action(
        db=db,
        user_id=current_user.id,
        action="RESOLVE_SAFETY_FLAG",
        resource_type="SAFETY_FLAG",
        resource_id=flag.id,
        details={"resolution_notes": resolution_notes},
    )

    await db.commit()
    return {"message": "Safety flag resolved successfully."}


@router.post("/donations/{donation_id}/override-ranking")
async def override_ranking_with_reason(
    donation_id: str,
    req: AdminRankingOverrideRequest,
    current_user: User = Depends(require_roles(["ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    """
    Allows admin to assign emergency priority with a mandatory logged reason code.
    """
    await AuditLogger.log_admin_action(
        db=db,
        user_id=current_user.id,
        action="ADMIN_RANKING_OVERRIDE",
        resource_type="DONATION",
        resource_id=donation_id,
        details={
            "recipient_org_id": req.recipient_org_id,
            "reason_code": req.reason_code,
            "notes": req.notes,
        },
    )
    await db.commit()
    return {
        "message": f"Ranking overridden for recipient {req.recipient_org_id} under reason code {req.reason_code}.",
        "reason_code": req.reason_code,
    }


@router.get("/audit-logs")
async def get_audit_logs(
    limit: int = Query(50, ge=1, le=200),
    current_user: User = Depends(require_roles(["ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    stmt = select(AuditLog).order_by(AuditLog.timestamp.desc()).limit(limit)
    res = await db.execute(stmt)
    logs = res.scalars().all()
    return logs


@router.get("/volunteers/queue")
async def list_volunteer_verification_queue(
    status_filter: Optional[str] = None,
    current_user: User = Depends(require_roles(["ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    stmt = select(VolunteerProfile, User).join(User, VolunteerProfile.user_id == User.id)
    if status_filter:
        stmt = stmt.where(VolunteerProfile.verification_status == status_filter.strip().upper())
    else:
        stmt = stmt.where(VolunteerProfile.verification_status == "PENDING")
    stmt = stmt.order_by(VolunteerProfile.created_at.desc())

    rows = (await db.execute(stmt)).all()
    return [
        {
            "profile_id": prof.id,
            "user_id": u.id,
            "full_name": u.full_name,
            "phone_number": u.phone_number,
            "vehicle_type": prof.vehicle_type,
            "max_carrying_capacity_kg": prof.max_carrying_capacity_kg,
            "service_radius_km": prof.service_radius_km,
            "verification_status": prof.verification_status,
            "id_document_type": prof.id_document_type,
            "id_document_url": prof.id_document_url,
            "completed_distributions_count": prof.completed_distributions_count,
            "submitted_at": prof.created_at,
        }
        for prof, u in rows
    ]


@router.post("/volunteers/{profile_id}/review")
async def review_volunteer_verification(
    profile_id: str,
    req: VolunteerReviewRequest,
    current_user: User = Depends(require_roles(["ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    stmt = select(VolunteerProfile, User).join(User, VolunteerProfile.user_id == User.id).where(
        VolunteerProfile.id == profile_id
    )
    row = (await db.execute(stmt)).first()
    if not row:
        raise HTTPException(status_code=404, detail="Volunteer profile not found.")
    prof, vol_user = row

    prof.verification_status = "VERIFIED" if req.approved else "REJECTED"
    prof.reviewed_by_admin_id = current_user.id
    prof.reviewer_notes = req.reviewer_notes
    prof.reviewed_at = datetime.now(timezone.utc)

    await AuditLogger.log_admin_action(
        db=db,
        user_id=current_user.id,
        action="REVIEW_VOLUNTEER_VERIFICATION",
        resource_type="VOLUNTEER_PROFILE",
        resource_id=prof.id,
        details={"approved": req.approved, "notes": req.reviewer_notes, "volunteer_user_id": vol_user.id},
    )
    await db.commit()

    NotificationHub.send_notification(
        recipient_phone=vol_user.phone_number,
        title="Volunteer Verification Updated",
        message=f"Your volunteer account verification is now: {prof.verification_status}.",
        category="VERIFICATION_STATUS",
    )
    return {
        "message": "Volunteer verification reviewed successfully.",
        "profile_id": prof.id,
        "verification_status": prof.verification_status,
    }


@router.get("/channels/summary", response_model=ChannelSummaryResponse)
async def get_dual_channel_summary(
    current_user: User = Depends(require_roles(["ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    claims = (await db.execute(select(DonationClaim).where(DonationClaim.claim_status != "CANCELLED"))).scalars().all()
    direct_claims = [c for c in claims if c.channel_type == "DIRECT_VOLUNTEER"]
    ngo_claims = [c for c in claims if c.channel_type != "DIRECT_VOLUNTEER"]

    def _summarize(items):
        return ChannelMetricsBreakdown(
            allocations_count=len(items),
            allocated_quantity=round(sum(c.claimed_quantity for c in items), 2),
            collected_quantity=round(sum(c.collected_quantity for c in items), 2),
            delivered_quantity=round(sum(c.delivered_quantity for c in items), 2),
            confirmed_quantity=round(sum(c.confirmed_quantity for c in items), 2),
        )

    vols = (await db.execute(select(VolunteerProfile))).scalars().all()
    ngos = (await db.execute(select(Organization).where(Organization.role_type == "RECIPIENT"))).scalars().all()

    return ChannelSummaryResponse(
        direct_volunteer=_summarize(direct_claims),
        ngo_distribution=_summarize(ngo_claims),
        verified_volunteers_count=sum(1 for v in vols if v.verification_status == "VERIFIED"),
        pending_volunteers_count=sum(1 for v in vols if v.verification_status == "PENDING"),
        verified_ngos_count=sum(1 for o in ngos if o.verification_status == "VERIFIED"),
        pending_ngos_count=sum(1 for o in ngos if o.verification_status == "PENDING"),
    )


@router.get("/individual-recipients/queue")
async def list_individual_recipient_review_queue(
    status_filter: Optional[str] = None,
    current_user: User = Depends(require_roles(["ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    """
    Admin-only restricted review queue for individual recipients (FR-13, FR-24).
    """
    stmt = select(IndividualRecipientProfile, User).join(
        User, IndividualRecipientProfile.user_id == User.id
    )
    if status_filter:
        stmt = stmt.where(IndividualRecipientProfile.eligibility_status == status_filter.strip().upper())
    else:
        stmt = stmt.where(IndividualRecipientProfile.eligibility_status == "PENDING")
    stmt = stmt.order_by(IndividualRecipientProfile.created_at.desc())

    rows = (await db.execute(stmt)).all()
    return [
        {
            "profile_id": prof.id,
            "user_id": u.id,
            "full_name": u.full_name,
            "approximate_area": prof.approximate_area,
            "eligibility_status": prof.eligibility_status,
            "consent_accepted": prof.consent_accepted,
            "delivery_preferences": prof.delivery_preferences or {},
            "is_simulated": prof.is_simulated,
            "submitted_at": prof.created_at,
        }
        for prof, u in rows
    ]


@router.post("/individual-recipients/{profile_id}/review")
async def review_individual_recipient_eligibility(
    profile_id: str,
    req: IndividualRecipientReviewRequest,
    current_user: User = Depends(require_roles(["ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    res = await db.execute(
        select(IndividualRecipientProfile).where(IndividualRecipientProfile.id == profile_id)
    )
    profile = res.scalar_one_or_none()
    if not profile:
        raise HTTPException(status_code=404, detail="Individual recipient profile not found.")

    prev_status = profile.eligibility_status
    new_status = "VERIFIED" if req.approved else "REJECTED"
    profile.eligibility_status = new_status
    profile.verification_notes = req.reason.strip()
    profile.reviewed_by_admin_id = current_user.id
    profile.reviewed_at = datetime.now(timezone.utc)

    await AuditLogger.log_status_event(
        db=db,
        entity_type="INDIVIDUAL_RECIPIENT",
        entity_id=profile.id,
        from_status=prev_status,
        to_status=new_status,
        actor_user_id=current_user.id,
        actor_role=current_user.role,
        reason=req.reason.strip(),
        is_simulated=profile.is_simulated,
    )
    await AuditLogger.log_admin_action(
        db=db,
        user_id=current_user.id,
        action="REVIEW_INDIVIDUAL_RECIPIENT",
        resource_type="INDIVIDUAL_RECIPIENT",
        resource_id=profile.id,
        reason=req.reason.strip(),
        details={"approved": req.approved, "new_status": new_status},
    )
    await db.commit()
    return {
        "message": "Individual recipient eligibility reviewed.",
        "profile_id": profile.id,
        "eligibility_status": profile.eligibility_status,
        "reason": req.reason.strip(),
    }


@router.post("/donations/{donation_id}/flag")
async def admin_flag_donation(
    donation_id: str,
    req: AdminFlagDonationRequest,
    current_user: User = Depends(require_roles(["ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    res = await db.execute(select(Donation).where(Donation.id == donation_id))
    donation = res.scalar_one_or_none()
    if not donation:
        raise HTTPException(status_code=404, detail="Donation not found.")

    severity = req.severity.strip().upper()
    if severity not in {"LOW", "MEDIUM", "HIGH", "CRITICAL"}:
        raise HTTPException(status_code=400, detail="Invalid severity. Allowed: LOW, MEDIUM, HIGH, CRITICAL.")

    prev_state = donation.state
    donation.state = "FLAGGED"
    donation.safety_flag_count = (donation.safety_flag_count or 0) + 1

    flag = SafetyFlag(
        donation_id=donation.id,
        flag_type=req.flag_type.strip().upper(),
        severity=severity,
        reported_by_user_id=current_user.id,
        description=req.reason.strip(),
        is_resolved=False,
    )
    db.add(flag)
    await AuditLogger.log_state_transition(
        db=db,
        donation_id=donation.id,
        from_state=prev_state,
        to_state="FLAGGED",
        actor_user_id=current_user.id,
        actor_role=current_user.role,
        trigger_event="ADMIN_FLAGGED_DONATION",
        reason=req.reason.strip(),
        is_simulated=bool(getattr(donation, "is_simulated", False)),
    )
    await AuditLogger.log_admin_action(
        db=db,
        user_id=current_user.id,
        action="FLAG_DONATION",
        resource_type="DONATION",
        resource_id=donation.id,
        reason=req.reason.strip(),
        details={"flag_type": flag.flag_type, "severity": flag.severity},
    )
    await db.commit()
    return {
        "message": "Donation flagged for moderation review.",
        "donation_id": donation.id,
        "state": donation.state,
        "reason": req.reason.strip(),
    }


@router.post("/tasks/{task_id}/reassign")
async def admin_reassign_task(
    task_id: str,
    req: AdminTaskReassignRequest,
    current_user: User = Depends(require_roles(["ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    res = await db.execute(select(DistributionTask).where(DistributionTask.id == task_id))
    task = res.scalar_one_or_none()
    if not task:
        raise HTTPException(status_code=404, detail="Distribution task not found.")

    prev_status = task.status
    prev_vol_id = task.volunteer_user_id
    reason_text = req.reason.strip()

    if req.assign_volunteer_user_id:
        task.volunteer_user_id = req.assign_volunteer_user_id
        task.status = "PICKUP_SCHEDULED"
        task.escalation_status = "REASSIGNED"
    else:
        task.volunteer_user_id = None
        task.status = "AVAILABLE"
        task.escalation_status = "REASSIGNED"
    task.reassigned_count = (task.reassigned_count or 0) + 1
    task.failure_reason = reason_text

    await AuditLogger.log_status_event(
        db=db,
        entity_type="TASK",
        entity_id=task.id,
        from_status=prev_status,
        to_status=task.status,
        actor_user_id=current_user.id,
        actor_role=current_user.role,
        reason=reason_text,
        metadata_json={"previous_volunteer_id": prev_vol_id, "new_volunteer_id": task.volunteer_user_id},
    )
    await AuditLogger.log_admin_action(
        db=db,
        user_id=current_user.id,
        action="ADMIN_REASSIGN_TASK",
        resource_type="DISTRIBUTION_TASK",
        resource_id=task.id,
        reason=reason_text,
        details={"previous_volunteer_id": prev_vol_id, "new_volunteer_id": task.volunteer_user_id},
    )
    await db.commit()
    return {
        "message": "Task reassigned successfully.",
        "task_id": task.id,
        "status": task.status,
        "volunteer_user_id": task.volunteer_user_id,
        "reassigned_count": task.reassigned_count,
    }


@router.get("/status-events", response_model=List[StatusEventResponse])
async def list_status_events(
    entity_type: Optional[str] = None,
    entity_id: Optional[str] = None,
    limit: int = Query(100, ge=1, le=200),
    current_user: User = Depends(require_roles(["ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    stmt = select(StatusEvent)
    if entity_type:
        stmt = stmt.where(StatusEvent.entity_type == entity_type.strip().upper())
    if entity_id:
        stmt = stmt.where(StatusEvent.entity_id == entity_id)
    stmt = stmt.order_by(StatusEvent.created_at.desc()).limit(limit)
    rows = (await db.execute(stmt)).scalars().all()
    return rows


@router.get("/actions", response_model=List[AdminActionResponse])
async def list_admin_actions(
    limit: int = Query(100, ge=1, le=200),
    current_user: User = Depends(require_roles(["ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    stmt = select(AdminAction).order_by(AdminAction.created_at.desc()).limit(limit)
    rows = (await db.execute(stmt)).scalars().all()
    return rows
