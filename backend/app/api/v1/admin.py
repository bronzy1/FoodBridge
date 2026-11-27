from typing import List, Optional
from datetime import datetime, timezone
from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession
from backend.app.core.database import get_db
from backend.app.models.entities import (
    User,
    Organization,
    OrganizationVerification,
    SafetyFlag,
    AuditLog,
    Donation,
    DonationClaim,
    VolunteerProfile,
)
from backend.app.schemas.dtos import (
    VerificationReviewRequest,
    VolunteerReviewRequest,
    AdminRankingOverrideRequest,
    ChannelMetricsBreakdown,
    ChannelSummaryResponse,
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
    resolution_notes: str,
    current_user: User = Depends(require_roles(["ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    stmt = select(SafetyFlag).where(SafetyFlag.id == flag_id)
    res = await db.execute(stmt)
    flag = res.scalar_one_or_none()
    if not flag:
        raise HTTPException(status_code=404, detail="Safety flag not found.")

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
    limit: int = 50,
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
