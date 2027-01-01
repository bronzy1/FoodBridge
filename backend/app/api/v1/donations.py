from datetime import datetime, timezone
from typing import List, Optional, Tuple
import uuid
from fastapi import APIRouter, Depends, File, HTTPException, Request, UploadFile, status
from sqlalchemy import or_, select
from sqlalchemy.ext.asyncio import AsyncSession
from backend.app.core.config import settings
from backend.app.core.database import get_db
from backend.app.models.entities import (
    User,
    Organization,
    Donation,
    DonationClaim,
    DonationPhoto,
    DonationTraceability,
    SafetyFlag,
)
from backend.app.schemas.dtos import (
    AIDraftAnalysisRequest,
    AIDraftItemExtraction,
    AllocationWithBatchesResponse,
    DistributionBatchResponse,
    DonationCancelRequest,
    DonationCreateDraftRequest,
    DonationConfirmPublishRequest,
    DonationSafetyReportRequest,
    DonationUpdateRequest,
    DonationResponse,
    PhotoUploadResponse,
    SafetyFlagResponse,
)
from backend.app.api.deps import get_current_user, require_roles
from backend.app.services.ai_vision import (
    AIVisionService,
    detect_image_mime,
    resolve_local_upload_path,
)
from backend.app.services.state_machine import DonationStateMachine
from backend.app.services.audit_logger import AuditLogger
from backend.app.services.notifications import NotificationHub
from backend.app.core.rate_limit import RATE_LIMITER, client_ip

router = APIRouter(prefix="/donations", tags=["Donations"])
PUBLIC_LISTING_STATES = {"AVAILABLE", "MATCHED", "PARTIALLY_CLAIMED", "REQUESTED"}
MAX_PHOTO_URLS = 10
MAX_PHOTO_URL_LENGTH = 500

ALLOWED_FOOD_SOURCE_TYPES = {"HOMEMADE", "PACKAGED_UNOPENED", "COMMERCIAL_PREPARED"}
ALLOWED_STORAGE_CONDITIONS = {"HEATED_WARMER", "REFRIGERATED", "FROZEN", "AMBIENT"}
ALLOWED_SAFETY_SEVERITIES = {"LOW", "MEDIUM", "HIGH", "CRITICAL"}
ALLOWED_PATHWAYS = {"ORGANIZATION", "INDIVIDUAL", "BOTH"}
ALLOWED_UPLOAD_CONTENT_TYPES = {"image/jpeg", "image/jpg", "image/png", "image/webp"}
MIME_TO_EXTENSION = {
    "image/jpeg": ".jpg",
    "image/png": ".png",
    "image/webp": ".webp",
}


def _validate_image_upload(data: bytes, content_type: Optional[str]) -> Tuple[str, str]:
    if not data:
        raise HTTPException(status_code=400, detail="Uploaded image file is empty.")
    if len(data) > settings.MAX_PHOTO_UPLOAD_BYTES:
        max_mb = settings.MAX_PHOTO_UPLOAD_BYTES // (1024 * 1024)
        raise HTTPException(
            status_code=413,
            detail=f"Image file exceeds maximum allowed size of {max_mb} MB.",
        )

    normalized_ct = (content_type or "").split(";")[0].strip().lower()
    if normalized_ct and normalized_ct != "application/octet-stream" and normalized_ct not in ALLOWED_UPLOAD_CONTENT_TYPES:
        raise HTTPException(
            status_code=400,
            detail="Unsupported image content type. Allowed formats: JPEG, PNG, WebP.",
        )

    detected_mime = detect_image_mime(data)
    if not detected_mime:
        raise HTTPException(
            status_code=400,
            detail="Invalid or unsupported image file. Allowed formats: JPEG, PNG, WebP.",
        )

    return detected_mime, MIME_TO_EXTENSION[detected_mime]


def _ensure_utc(dt: datetime) -> datetime:
    return dt if dt.tzinfo is not None else dt.replace(tzinfo=timezone.utc)


def _derive_household_label(pickup_address: str) -> str:
    parts = [p.strip() for p in (pickup_address or "").split(",") if p.strip()]
    area = ", ".join(parts[-2:]) if len(parts) >= 2 else (parts[-1] if parts else "Local Neighborhood")
    return f"Household Donor • {area}"[:140]


def _mask_address_if_needed(
    donation: Donation,
    has_active_claim: bool,
    is_owner_or_admin: bool,
) -> str:
    if donation.donor_type == "INDIVIDUAL" and not is_owner_or_admin and not has_active_claim:
        parts = [p.strip() for p in (donation.pickup_address or "").split(",") if p.strip()]
        area = ", ".join(parts[-2:]) if len(parts) >= 2 else (parts[-1] if parts else "Local Pickup Area")
        return f"{area} (Exact street address shared after claim)"
    return donation.pickup_address


def _validate_food_source_and_safety(req: DonationCreateDraftRequest, is_individual: bool) -> str:
    source_type = (req.food_source_type or "COMMERCIAL_PREPARED").strip().upper()
    if source_type not in ALLOWED_FOOD_SOURCE_TYPES:
        raise HTTPException(
            status_code=400,
            detail=f"Invalid food_source_type '{req.food_source_type}'. Allowed: {sorted(ALLOWED_FOOD_SOURCE_TYPES)}.",
        )

    storage = (req.storage_condition_declared or "").strip().upper()
    if storage not in ALLOWED_STORAGE_CONDITIONS:
        raise HTTPException(
            status_code=400,
            detail=f"Invalid storage condition '{req.storage_condition_declared}'. Allowed: {sorted(ALLOWED_STORAGE_CONDITIONS)}.",
        )

    now = datetime.now(timezone.utc)
    prep_ts = _ensure_utc(req.preparation_timestamp)
    consume_ts = _ensure_utc(req.consume_by_timestamp)
    pickup_start = _ensure_utc(req.pickup_start_timestamp)
    pickup_end = _ensure_utc(req.pickup_end_timestamp)

    if consume_ts <= now:
        raise HTTPException(status_code=400, detail="Consume-by deadline must be in the future.")
    if consume_ts <= prep_ts:
        raise HTTPException(status_code=400, detail="Consume-by deadline must be after preparation time.")
    if pickup_end <= pickup_start:
        raise HTTPException(status_code=400, detail="Pickup window end time must be after pickup start time.")
    if is_individual and not req.pickup_address.strip():
        raise HTTPException(status_code=400, detail="Pickup area or address is required.")

    if source_type == "PACKAGED_UNOPENED":
        if req.is_unopened_packaged is not True:
            raise HTTPException(
                status_code=400,
                detail="Unopened original sealed packaging confirmation is required for packaged food donations.",
            )
        if req.package_expiry_date is None:
            raise HTTPException(
                status_code=400,
                detail="Packaged food donations must include a package expiry / best-before date.",
            )
        if _ensure_utc(req.package_expiry_date) <= now:
            raise HTTPException(
                status_code=400,
                detail="Expired packaged food cannot be donated. Package expiry date must be in the future.",
            )

    return source_type


async def _assert_donation_owner(
    donation: Donation,
    current_user: User,
    db: AsyncSession,
) -> bool:
    if current_user.role == "ADMIN":
        return True
    if donation.donor_type == "INDIVIDUAL" or current_user.role == "INDIVIDUAL":
        if donation.created_by_user_id != current_user.id:
            raise HTTPException(
                status_code=403,
                detail="Not authorized to manage another household donor's donation.",
            )
        return True
    org_stmt = select(Organization).where(Organization.owner_user_id == current_user.id)
    org_res = await db.execute(org_stmt)
    org = org_res.scalar_one_or_none()
    if not org or donation.donor_org_id != org.id:
        raise HTTPException(status_code=403, detail="Not authorized to manage another organization's donation.")
    return True


@router.post("/upload-photo", response_model=PhotoUploadResponse, status_code=status.HTTP_201_CREATED)
async def upload_donation_photo(
    request: Request,
    file: UploadFile = File(...),
    current_user: User = Depends(require_roles(["DONOR", "INDIVIDUAL", "ADMIN"])),
):
    """
    Accepts a JPEG, PNG, or WebP food photo upload, validates its size and magic bytes,
    persists it under uploads/donations/, and returns the static /uploads/... path.
    """
    RATE_LIMITER.check(f"upload-photo:{current_user.id}", limit=20, window_seconds=300)
    contents = await file.read(settings.MAX_PHOTO_UPLOAD_BYTES + 1)
    mime_type, ext = _validate_image_upload(contents, file.content_type)

    donations_upload_dir = settings.uploads_path / "donations"
    donations_upload_dir.mkdir(parents=True, exist_ok=True)

    filename = f"{uuid.uuid4().hex}{ext}"
    target_path = donations_upload_dir / filename
    target_path.write_bytes(contents)

    return PhotoUploadResponse(
        photo_url=f"/uploads/donations/{filename}",
        file_name=filename,
        mime_type=mime_type,
        file_size_bytes=len(contents),
    )


@router.post("/ai-draft", response_model=AIDraftItemExtraction)
async def analyze_photo_draft(
    req: AIDraftAnalysisRequest,
    current_user: User = Depends(require_roles(["DONOR", "INDIVIDUAL", "ADMIN"])),
):
    """
    Analyzes food photo to draft food items, estimated portions, and advisory notes.
    SAFETY RULE: Output is strictly advisory. Human donor confirmation is mandatory.
    """
    RATE_LIMITER.check(f"ai-draft:{current_user.id}", limit=30, window_seconds=300)
    result = await AIVisionService.analyze_food_photo(req.photo_url, req.notes_hint)
    return AIDraftItemExtraction(**result)


@router.post("/draft", response_model=DonationResponse, status_code=status.HTTP_201_CREATED)
async def create_donation_draft(
    req: DonationCreateDraftRequest,
    current_user: User = Depends(require_roles(["DONOR", "INDIVIDUAL", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    is_individual = current_user.role == "INDIVIDUAL"
    if req.photo_urls:
        if len(req.photo_urls) > MAX_PHOTO_URLS:
            raise HTTPException(status_code=400, detail=f"At most {MAX_PHOTO_URLS} photo URLs are allowed.")
        for p_url in req.photo_urls:
            if (
                not isinstance(p_url, str)
                or len(p_url) > MAX_PHOTO_URL_LENGTH
                or not (p_url.startswith("/uploads/") or p_url.startswith("https://"))
            ):
                raise HTTPException(
                    status_code=400,
                    detail="Photo URLs must be /uploads/ paths or https:// URLs.",
                )
    normalized_source = _validate_food_source_and_safety(req, is_individual=is_individual)
    normalized_pathway = (req.allowed_pathways or "BOTH").strip().upper()
    if normalized_pathway not in ALLOWED_PATHWAYS:
        raise HTTPException(
            status_code=400,
            detail=f"Invalid allowed_pathways '{req.allowed_pathways}'. Allowed: {sorted(ALLOWED_PATHWAYS)}.",
        )

    org = None
    if not is_individual:
        stmt = select(Organization).where(Organization.owner_user_id == current_user.id)
        result = await db.execute(stmt)
        org = result.scalar_one_or_none()
        if not org:
            raise HTTPException(
                status_code=400,
                detail="Business donors must register an organization before creating donations.",
            )

    donor_type = "INDIVIDUAL" if is_individual else "DONOR"
    donor_category = "INDIVIDUAL" if is_individual else (org.donor_category or current_user.donor_category or "BUSINESS")
    display_label = (
        (req.donor_display_label.strip() if req.donor_display_label else None)
        or (_derive_household_label(req.pickup_address) if is_individual else org.name)
    )

    new_donation = Donation(
        donor_org_id=None if is_individual else org.id,
        created_by_user_id=current_user.id,
        donor_type=donor_type,
        donor_category=donor_category,
        food_source_type=normalized_source,
        is_unopened_packaged=req.is_unopened_packaged if normalized_source == "PACKAGED_UNOPENED" else None,
        package_expiry_date=req.package_expiry_date if normalized_source == "PACKAGED_UNOPENED" else None,
        donor_display_label=display_label,
        title=req.title,
        food_category=req.food_category,
        veg_non_veg=req.veg_non_veg,
        total_quantity=req.total_quantity,
        available_quantity=req.total_quantity,
        claimed_quantity=0.0,
        unit=req.unit,
        estimated_portions=req.estimated_portions,
        preparation_timestamp=req.preparation_timestamp,
        consume_by_timestamp=req.consume_by_timestamp,
        pickup_start_timestamp=req.pickup_start_timestamp,
        pickup_end_timestamp=req.pickup_end_timestamp,
        storage_condition_declared=req.storage_condition_declared.strip().upper(),
        allergens_declared=req.allergens_declared or [],
        pickup_address=req.pickup_address,
        latitude=req.latitude,
        longitude=req.longitude,
        donor_dropoff_possible=req.donor_dropoff_possible,
        allowed_pathways=normalized_pathway,
        is_simulated=False,
        state="DRAFT",
        human_listing_confirmed=False,
        additional_notes=req.additional_notes,
    )
    db.add(new_donation)
    await db.flush()

    # Add photos
    if req.photo_urls:
        for p_url in req.photo_urls:
            mime_type = "image/jpeg"
            file_size = 2048
            local_photo = resolve_local_upload_path(p_url)
            if local_photo is not None and local_photo.is_file():
                try:
                    raw = local_photo.read_bytes()
                    file_size = len(raw)
                    mime_type = detect_image_mime(raw) or mime_type
                except OSError:
                    pass
            photo = DonationPhoto(
                donation_id=new_donation.id,
                photo_url=p_url,
                mime_type=mime_type,
                file_size_bytes=file_size,
            )
            db.add(photo)

    # Initialize Traceability Record
    trace = DonationTraceability(
        donation_id=new_donation.id,
        full_trace_log=[
            {
                "timestamp": datetime.now(timezone.utc).isoformat(),
                "event": "DRAFT_CREATED",
                "actor_id": current_user.id,
                "donor_type": donor_type,
                "donor_label": display_label,
                "food_source_type": normalized_source,
                "notes": "Donation draft initialized.",
            }
        ],
    )
    db.add(trace)

    await db.commit()
    await db.refresh(new_donation)

    return _to_donation_response(
        new_donation,
        org_name=display_label,
        photo_urls=req.photo_urls or [],
        is_owner_or_admin=True,
    )


@router.post("/{donation_id}/publish", response_model=DonationResponse)
async def confirm_and_publish_donation(
    donation_id: str,
    req: DonationConfirmPublishRequest,
    current_user: User = Depends(require_roles(["DONOR", "INDIVIDUAL", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    if not req.human_confirmed or not req.safety_checklist_passed:
        raise HTTPException(
            status_code=400,
            detail="Human donor verification and safety checklist confirmation are strictly mandatory to publish.",
        )

    stmt = select(Donation).where(Donation.id == donation_id)
    res = await db.execute(stmt)
    donation = res.scalar_one_or_none()
    if not donation:
        raise HTTPException(status_code=404, detail="Donation not found.")

    await _assert_donation_owner(donation, current_user, db)

    DonationStateMachine.validate_transition(
        from_state=donation.state,
        to_state="AVAILABLE",
        role=current_user.role,
    )

    prev_state = donation.state
    donation.state = "AVAILABLE"
    donation.human_listing_confirmed = True

    await AuditLogger.log_state_transition(
        db=db,
        donation_id=donation.id,
        from_state=prev_state,
        to_state="AVAILABLE",
        actor_user_id=current_user.id,
        actor_role=current_user.role,
        trigger_event="CONFIRM_AND_PUBLISH",
        reason="Human donor confirmed accuracy and safety parameters.",
    )

    # Append to traceability
    trace_stmt = select(DonationTraceability).where(DonationTraceability.donation_id == donation.id)
    t_res = await db.execute(trace_stmt)
    trace = t_res.scalar_one_or_none()
    if trace:
        log = list(trace.full_trace_log or [])
        log.append({
            "timestamp": datetime.now(timezone.utc).isoformat(),
            "event": "DONATION_PUBLISHED",
            "actor_id": current_user.id,
            "human_confirmed": True,
            "safety_checklist_passed": True,
        })
        trace.full_trace_log = log

    await db.commit()
    await db.refresh(donation)

    NotificationHub.send_notification(
        recipient_phone="ALL_RELEVANT_RECIPIENTS",
        title="New Rescue Offer Available",
        message=f"{donation.title} ({int(donation.total_quantity)} portions) published for rescue.",
        category="DONATION_PUBLISHED",
        metadata={"donation_id": donation.id},
    )

    return _to_donation_response(donation, is_owner_or_admin=True)


async def _notify_affected_claim_participants(
    db: AsyncSession,
    donation: Donation,
    title: str,
    message: str,
    category: str,
) -> int:
    """FR-09: Notify active claimers, individual recipients, and volunteers affected by donor edits/cancellation."""
    claims_res = await db.execute(
        select(DonationClaim).where(
            DonationClaim.donation_id == donation.id,
            DonationClaim.claim_status.notin_(["CANCELLED", "DELIVERED", "DISTRIBUTED", "REJECTED"]),
        )
    )
    affected_claims = claims_res.scalars().all()
    user_ids = set()
    for c in affected_claims:
        if c.claimed_by_user_id:
            user_ids.add(c.claimed_by_user_id)
        if c.individual_recipient_user_id:
            user_ids.add(c.individual_recipient_user_id)
        if c.volunteer_user_id:
            user_ids.add(c.volunteer_user_id)
    if not user_ids:
        return 0
    users_res = await db.execute(select(User).where(User.id.in_(list(user_ids))))
    users = users_res.scalars().all()
    notified = 0
    for u in users:
        if u.phone_number:
            NotificationHub.send_notification(
                recipient_phone=u.phone_number,
                title=title,
                message=message,
                category=category,
                metadata={"donation_id": donation.id},
                user_id=u.id,
            )
            await NotificationHub.persist_notification(
                db=db,
                recipient_phone=u.phone_number,
                title=title,
                message=message,
                category=category,
                metadata={"donation_id": donation.id},
                user_id=u.id,
            )
            notified += 1
    return notified


@router.patch("/{donation_id}", response_model=DonationResponse)
async def update_donation_listing(
    donation_id: str,
    req: DonationUpdateRequest,
    current_user: User = Depends(require_roles(["DONOR", "INDIVIDUAL", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    """
    FR-06 / FR-09: Donor edits allowed on draft or active listings.
    Validates timestamps/storage/pathway and notifies affected participants.
    """
    res = await db.execute(select(Donation).where(Donation.id == donation_id))
    donation = res.scalar_one_or_none()
    if not donation:
        raise HTTPException(status_code=404, detail="Donation not found.")

    await _assert_donation_owner(donation, current_user, db)

    if donation.state in ("DELIVERED", "EXPIRED", "CANCELLED"):
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail=f"Cannot edit a donation in terminal state '{donation.state}'.",
        )

    changed_fields: List[str] = []
    if req.title is not None:
        donation.title = req.title.strip()
        changed_fields.append("title")
    if req.storage_condition_declared is not None:
        sc = req.storage_condition_declared.strip().upper()
        if sc not in ALLOWED_STORAGE_CONDITIONS:
            raise HTTPException(status_code=400, detail=f"Invalid storage condition '{sc}'.")
        donation.storage_condition_declared = sc
        changed_fields.append("storage_condition_declared")
    if req.allowed_pathways is not None:
        pw = req.allowed_pathways.strip().upper()
        if pw not in ALLOWED_PATHWAYS:
            raise HTTPException(status_code=400, detail=f"Invalid allowed_pathways '{pw}'. Allowed: {sorted(ALLOWED_PATHWAYS)}.")
        donation.allowed_pathways = pw
        changed_fields.append("allowed_pathways")
    if req.pickup_address is not None:
        donation.pickup_address = req.pickup_address.strip()
        changed_fields.append("pickup_address")
    if req.donor_dropoff_possible is not None:
        donation.donor_dropoff_possible = req.donor_dropoff_possible
        changed_fields.append("donor_dropoff_possible")
    if req.additional_notes is not None:
        donation.additional_notes = req.additional_notes.strip()
        changed_fields.append("additional_notes")
    if req.pickup_start_timestamp is not None:
        donation.pickup_start_timestamp = req.pickup_start_timestamp
        changed_fields.append("pickup_start_timestamp")
    if req.pickup_end_timestamp is not None:
        donation.pickup_end_timestamp = req.pickup_end_timestamp
        changed_fields.append("pickup_end_timestamp")
    if req.consume_by_timestamp is not None:
        donation.consume_by_timestamp = req.consume_by_timestamp
        changed_fields.append("consume_by_timestamp")

    # Validate updated window ordering
    p_start = donation.pickup_start_timestamp
    p_end = donation.pickup_end_timestamp
    c_by = donation.consume_by_timestamp
    if p_start and p_end and c_by:
        ps = p_start if p_start.tzinfo else p_start.replace(tzinfo=timezone.utc)
        pe = p_end if p_end.tzinfo else p_end.replace(tzinfo=timezone.utc)
        cb = c_by if c_by.tzinfo else c_by.replace(tzinfo=timezone.utc)
        if pe <= ps:
            raise HTTPException(status_code=400, detail="pickup_end_timestamp must be after pickup_start_timestamp.")
        if cb <= ps:
            raise HTTPException(status_code=400, detail="consume_by_timestamp must be after pickup_start_timestamp.")

    if not changed_fields:
        raise HTTPException(status_code=400, detail="No editable fields provided.")

    await AuditLogger.log_status_event(
        db=db,
        entity_type="DONATION",
        entity_id=donation.id,
        from_status=donation.state,
        to_status=donation.state,
        actor_user_id=current_user.id,
        actor_role=current_user.role,
        reason=f"Edited {', '.join(changed_fields)}: {req.edit_reason.strip()}",
        metadata_json={"changed_fields": changed_fields},
        is_simulated=bool(getattr(donation, "is_simulated", False)),
    )

    trace_res = await db.execute(select(DonationTraceability).where(DonationTraceability.donation_id == donation.id))
    trace = trace_res.scalar_one_or_none()
    if trace:
        log = list(trace.full_trace_log or [])
        log.append({
            "timestamp": datetime.now(timezone.utc).isoformat(),
            "event": "DONATION_UPDATED",
            "actor_id": current_user.id,
            "changed_fields": changed_fields,
            "reason": req.edit_reason.strip(),
        })
        trace.full_trace_log = log

    await _notify_affected_claim_participants(
        db=db,
        donation=donation,
        title="Donation Updated",
        message=f"Listing '{donation.title}' was updated ({', '.join(changed_fields)}): {req.edit_reason.strip()}",
        category="DONATION_UPDATED",
    )

    await db.commit()
    await db.refresh(donation)
    return _to_donation_response(donation, is_owner_or_admin=True)


@router.post("/{donation_id}/cancel", response_model=DonationResponse)
async def cancel_donation(
    donation_id: str,
    req: DonationCancelRequest,
    current_user: User = Depends(require_roles(["DONOR", "INDIVIDUAL", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    stmt = select(Donation).where(Donation.id == donation_id)
    res = await db.execute(stmt)
    donation = res.scalar_one_or_none()
    if not donation:
        raise HTTPException(status_code=404, detail="Donation not found.")

    await _assert_donation_owner(donation, current_user, db)

    DonationStateMachine.validate_transition(
        from_state=donation.state,
        to_state="CANCELLED",
        role=current_user.role,
    )

    prev_state = donation.state
    donation.state = "CANCELLED"

    await AuditLogger.log_state_transition(
        db=db,
        donation_id=donation.id,
        from_state=prev_state,
        to_state="CANCELLED",
        actor_user_id=current_user.id,
        actor_role=current_user.role,
        trigger_event="DONOR_CANCELLED",
        reason=req.reason.strip(),
    )

    trace_stmt = select(DonationTraceability).where(DonationTraceability.donation_id == donation.id)
    t_res = await db.execute(trace_stmt)
    trace = t_res.scalar_one_or_none()
    if trace:
        log = list(trace.full_trace_log or [])
        log.append({
            "timestamp": datetime.now(timezone.utc).isoformat(),
            "event": "DONATION_CANCELLED",
            "actor_id": current_user.id,
            "reason": req.reason.strip(),
        })
        trace.full_trace_log = log

    await _notify_affected_claim_participants(
        db=db,
        donation=donation,
        title="Donation Cancelled",
        message=f"Listing '{donation.title}' was cancelled: {req.reason.strip()}",
        category="DONATION_CANCELLED",
    )

    await db.commit()
    await db.refresh(donation)

    NotificationHub.send_notification(
        recipient_phone=current_user.phone_number,
        title="Donation Cancelled",
        message=f"Listing '{donation.title}' was cancelled: {req.reason.strip()}",
        category="DONATION_CANCELLED",
        metadata={"donation_id": donation.id},
    )

    return _to_donation_response(donation, is_owner_or_admin=True)


@router.post("/{donation_id}/report", response_model=SafetyFlagResponse, status_code=status.HTTP_201_CREATED)
async def report_donation_safety_concern(
    donation_id: str,
    req: DonationSafetyReportRequest,
    current_user: User = Depends(require_roles(["RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "ADMIN"])),
    db: AsyncSession = Depends(get_db),
):
    """
    Reports a food safety, labeling, or trust concern against a published donation.
    Increments `safety_flag_count` so RescuePriorityEngine excludes the listing pending Admin review.
    """
    RATE_LIMITER.check(f"safety-report:{current_user.id}", limit=20, window_seconds=600)
    stmt = select(Donation).where(Donation.id == donation_id)
    res = await db.execute(stmt)
    donation = res.scalar_one_or_none()
    if not donation:
        raise HTTPException(status_code=404, detail="Donation not found.")

    if donation.state not in PUBLIC_LISTING_STATES:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="Only live, published donations can be reported for safety review.",
        )

    existing_flag = await db.execute(
        select(SafetyFlag.id).where(
            SafetyFlag.donation_id == donation.id,
            SafetyFlag.reported_by_user_id == current_user.id,
            SafetyFlag.is_resolved == False,  # noqa: E712
        )
    )
    if existing_flag.scalar_one_or_none() is not None:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="You already have an open safety report on this donation.",
        )

    severity = req.severity.strip().upper()
    if severity not in ALLOWED_SAFETY_SEVERITIES:
        raise HTTPException(
            status_code=400,
            detail=f"Invalid severity '{req.severity}'. Allowed: {sorted(ALLOWED_SAFETY_SEVERITIES)}.",
        )

    flag = SafetyFlag(
        donation_id=donation.id,
        flag_type=req.flag_type.strip().upper(),
        severity=severity,
        reported_by_user_id=current_user.id,
        description=req.description.strip(),
        is_resolved=False,
    )
    db.add(flag)
    donation.safety_flag_count = (donation.safety_flag_count or 0) + 1
    await AuditLogger.log_status_event(
        db=db,
        entity_type="DONATION",
        entity_id=donation.id,
        from_status=donation.state,
        to_status="FLAGGED",
        actor_user_id=current_user.id,
        actor_role=current_user.role,
        reason=req.description.strip(),
        metadata_json={"flag_type": flag.flag_type, "severity": severity},
        is_simulated=donation.is_simulated,
    )

    trace_stmt = select(DonationTraceability).where(DonationTraceability.donation_id == donation.id)
    t_res = await db.execute(trace_stmt)
    trace = t_res.scalar_one_or_none()
    if trace:
        log = list(trace.full_trace_log or [])
        log.append({
            "timestamp": datetime.now(timezone.utc).isoformat(),
            "event": "SAFETY_FLAG_REPORTED",
            "actor_id": current_user.id,
            "actor_role": current_user.role,
            "flag_type": flag.flag_type,
            "severity": severity,
            "description": flag.description,
        })
        trace.full_trace_log = log

    await AuditLogger.log_admin_action(
        db=db,
        user_id=current_user.id,
        action="REPORT_DONATION_SAFETY",
        resource_type="DONATION",
        resource_id=donation.id,
        details={
            "flag_type": flag.flag_type,
            "severity": severity,
            "safety_flag_count": donation.safety_flag_count,
        },
    )

    await db.commit()
    await db.refresh(flag)

    return SafetyFlagResponse(
        id=flag.id,
        donation_id=flag.donation_id,
        flag_type=flag.flag_type,
        severity=flag.severity,
        description=flag.description,
        is_resolved=flag.is_resolved,
        safety_flag_count=donation.safety_flag_count,
        created_at=flag.created_at,
    )


@router.get("/", response_model=List[DonationResponse])
async def list_donations(
    state: Optional[str] = None,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    stmt = select(Donation)
    owned_org_id: Optional[str] = None
    claimed_donation_ids = set()

    if current_user.role == "INDIVIDUAL":
        stmt = stmt.where(Donation.created_by_user_id == current_user.id)
        if state:
            stmt = stmt.where(Donation.state == state.upper())
    elif current_user.role == "DONOR":
        org_stmt = select(Organization).where(Organization.owner_user_id == current_user.id)
        org_res = await db.execute(org_stmt)
        org = org_res.scalar_one_or_none()
        if org:
            owned_org_id = org.id
            stmt = stmt.where(Donation.donor_org_id == org.id)
        else:
            stmt = stmt.where(Donation.created_by_user_id == current_user.id)
        if state:
            stmt = stmt.where(Donation.state == state.upper())
    else:
        if state:
            requested_state = state.strip().upper()
            if current_user.role != "ADMIN" and requested_state not in PUBLIC_LISTING_STATES:
                raise HTTPException(
                    status_code=status.HTTP_403_FORBIDDEN,
                    detail="You are not authorized to list non-public donation states.",
                )
            stmt = stmt.where(Donation.state == requested_state)
        else:
            if current_user.role == "ADMIN":
                stmt = stmt.where(Donation.state.in_(["AVAILABLE", "MATCHED", "PARTIALLY_CLAIMED"]))
            else:
                stmt = stmt.where(Donation.state.in_(["AVAILABLE", "MATCHED", "PARTIALLY_CLAIMED", "REQUESTED"]))

        if current_user.role == "RECIPIENT":
            stmt = stmt.where(Donation.allowed_pathways.in_(["ORGANIZATION", "BOTH"]))
            org_stmt = select(Organization).where(Organization.owner_user_id == current_user.id)
            org_res = await db.execute(org_stmt)
            rec_org = org_res.scalar_one_or_none()
            if rec_org:
                c_res = await db.execute(
                    select(DonationClaim.donation_id).where(
                        DonationClaim.recipient_org_id == rec_org.id,
                        DonationClaim.claim_status != "CANCELLED",
                    )
                )
                claimed_donation_ids = set(c_res.scalars().all())
        elif current_user.role == "INDIVIDUAL_RECIPIENT":
            stmt = stmt.where(Donation.allowed_pathways.in_(["INDIVIDUAL", "BOTH"]))
            c_res = await db.execute(
                select(DonationClaim.donation_id).where(
                    DonationClaim.individual_recipient_user_id == current_user.id,
                    DonationClaim.claim_status != "CANCELLED",
                )
            )
            claimed_donation_ids = set(c_res.scalars().all())

    stmt = stmt.order_by(Donation.created_at.desc())
    result = await db.execute(stmt)
    donations = result.scalars().all()

    responses: List[DonationResponse] = []
    for d in donations:
        is_owner = (
            current_user.role == "ADMIN"
            or d.created_by_user_id == current_user.id
            or (owned_org_id is not None and d.donor_org_id == owned_org_id)
        )
        responses.append(
            _to_donation_response(
                d,
                has_active_claim=(d.id in claimed_donation_ids),
                is_owner_or_admin=is_owner,
            )
        )
    return responses


@router.get("/{donation_id}", response_model=DonationResponse)
async def get_donation_detail(
    donation_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    stmt = select(Donation).where(Donation.id == donation_id)
    res = await db.execute(stmt)
    donation = res.scalar_one_or_none()
    if not donation:
        raise HTTPException(status_code=404, detail="Donation not found.")

    org_res = await db.execute(select(Organization).where(Organization.owner_user_id == current_user.id))
    caller_org = org_res.scalar_one_or_none()
    is_owner = (
        current_user.role == "ADMIN"
        or donation.created_by_user_id == current_user.id
        or (caller_org is not None and caller_org.id == donation.donor_org_id)
    )
    has_active_claim = False
    if not is_owner:
        claim_participant_filters = [
            DonationClaim.claimed_by_user_id == current_user.id,
            DonationClaim.individual_recipient_user_id == current_user.id,
            DonationClaim.volunteer_user_id == current_user.id,
        ]
        if caller_org is not None:
            claim_participant_filters.append(DonationClaim.recipient_org_id == caller_org.id)
        claim_res = await db.execute(
            select(DonationClaim.id).where(
                DonationClaim.donation_id == donation.id,
                DonationClaim.claim_status != "CANCELLED",
                or_(*claim_participant_filters),
            )
        )
        has_active_claim = claim_res.first() is not None

        # Unrelated users may view live, published listings only. Drafts and closed
        # listings stay private to their owner, admin, and claim participants.
        can_view_published = donation.state in {"AVAILABLE", "MATCHED", "PARTIALLY_CLAIMED", "REQUESTED"}
        if not has_active_claim and not can_view_published:
            raise HTTPException(status_code=403, detail="Not authorized to view this donation.")

    return _to_donation_response(
        donation,
        has_active_claim=has_active_claim,
        is_owner_or_admin=is_owner,
    )


@router.get("/{donation_id}/traceability")
async def get_donation_traceability(
    donation_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    don_res = await db.execute(select(Donation).where(Donation.id == donation_id))
    donation = don_res.scalar_one_or_none()
    if not donation:
        raise HTTPException(status_code=404, detail="Donation not found.")

    org_res = await db.execute(select(Organization).where(Organization.owner_user_id == current_user.id))
    caller_org = org_res.scalar_one_or_none()
    is_authorized = (
        current_user.role == "ADMIN"
        or donation.created_by_user_id == current_user.id
        or (caller_org is not None and donation.donor_org_id == caller_org.id)
    )
    if not is_authorized:
        participant_filters = [
            DonationClaim.claimed_by_user_id == current_user.id,
            DonationClaim.individual_recipient_user_id == current_user.id,
            DonationClaim.volunteer_user_id == current_user.id,
        ]
        if caller_org is not None:
            participant_filters.append(DonationClaim.recipient_org_id == caller_org.id)
        claim_res = await db.execute(
            select(DonationClaim.id).where(
                DonationClaim.donation_id == donation.id,
                DonationClaim.claim_status != "CANCELLED",
                or_(*participant_filters),
            )
        )
        is_authorized = claim_res.first() is not None
    if not is_authorized:
        raise HTTPException(status_code=403, detail="Not authorized to view this traceability log.")

    stmt = select(DonationTraceability).where(DonationTraceability.donation_id == donation_id)
    res = await db.execute(stmt)
    trace = res.scalar_one_or_none()
    if not trace:
        raise HTTPException(status_code=404, detail="Traceability log not found.")
    return {
        "donation_id": donation_id,
        "trace_log": trace.full_trace_log,
        "last_updated": trace.updated_at,
    }


@router.get("/{donation_id}/allocations", response_model=List[AllocationWithBatchesResponse])
async def get_donation_allocations(
    donation_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    """
    Allows the owning donor (business, organization, or individual) or an admin
    to inspect every allocation and downstream community distribution batch across both channels.
    """
    don_res = await db.execute(select(Donation).where(Donation.id == donation_id))
    donation = don_res.scalar_one_or_none()
    if not donation:
        raise HTTPException(status_code=404, detail="Donation not found.")

    is_authorized = current_user.role == "ADMIN" or donation.created_by_user_id == current_user.id
    if not is_authorized and donation.donor_org_id:
        org_res = await db.execute(select(Organization).where(Organization.id == donation.donor_org_id))
        donor_org = org_res.scalar_one_or_none()
        if donor_org and donor_org.owner_user_id == current_user.id:
            is_authorized = True

    if not is_authorized:
        raise HTTPException(status_code=403, detail="Only the owning donor or admin can monitor allocation details.")

    claims_res = await db.execute(
        select(DonationClaim)
        .where(DonationClaim.donation_id == donation.id)
        .order_by(DonationClaim.created_at.desc())
    )
    claims = claims_res.scalars().all()

    out: List[AllocationWithBatchesResponse] = []
    for c in claims:
        vol_name = None
        if c.volunteer_user_id:
            u_res = await db.execute(select(User.full_name).where(User.id == c.volunteer_user_id))
            vol_name = u_res.scalar_one_or_none()

        batches_resp = [
            DistributionBatchResponse(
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
            for b in (c.batches or [])
        ]

        out.append(
            AllocationWithBatchesResponse(
                id=c.id,
                donation_id=c.donation_id,
                channel_type=c.channel_type,
                claim_status=c.claim_status,
                recipient_org_id=c.recipient_org_id,
                recipient_org_name=c.recipient_org.name if c.recipient_org else None,
                volunteer_user_id=c.volunteer_user_id,
                volunteer_name=vol_name,
                claimed_quantity=c.claimed_quantity,
                collected_quantity=c.collected_quantity,
                delivered_quantity=c.delivered_quantity,
                confirmed_quantity=c.confirmed_quantity,
                claimed_portions=c.claimed_portions,
                transport_mode=c.transport_mode,
                handover_accepted=c.handover_accepted,
                handover_verified_at=c.handover_verified_at,
                created_at=c.created_at,
                batches=batches_resp,
            )
        )
    return out


def _to_donation_response(
    d: Donation,
    org_name: Optional[str] = None,
    photo_urls: List[str] = None,
    has_active_claim: bool = False,
    is_owner_or_admin: bool = False,
) -> DonationResponse:
    if d.donor_type == "INDIVIDUAL":
        safe_label = org_name or d.donor_display_label or _derive_household_label(d.pickup_address)
        resolved_category = "INDIVIDUAL"
        notice = (
            "FoodBridge onboarding: no FSSAI licence number is required for personal household accounts. "
            "This platform rule does not constitute a statutory exemption under the Indian Food Safety and Standards Act."
        )
    else:
        safe_label = org_name or (d.donor_org.name if d.donor_org else d.donor_display_label or "Donor Organization")
        resolved_category = d.donor_category or (d.donor_org.donor_category if d.donor_org else "BUSINESS") or "BUSINESS"
        notice = (
            "Business and Organization donors on FoodBridge must maintain a valid 14-digit FSSAI Licence/Registration "
            "and follow FSSAI Surplus Food Distribution regulations."
        )

    should_mask_location = d.donor_type == "INDIVIDUAL" and not is_owner_or_admin and not has_active_claim
    out_lat = round(d.latitude, 2) if should_mask_location else d.latitude
    out_lon = round(d.longitude, 2) if should_mask_location else d.longitude

    return DonationResponse(
        id=d.id,
        donor_org_id=d.donor_org_id,
        donor_org_name=safe_label,
        donor_type=d.donor_type or "DONOR",
        donor_category=resolved_category,
        food_source_type=d.food_source_type or "COMMERCIAL_PREPARED",
        is_unopened_packaged=d.is_unopened_packaged,
        package_expiry_date=d.package_expiry_date,
        donor_display_label=safe_label,
        is_location_masked=should_mask_location,
        compliance_notice=notice,
        title=d.title,
        food_category=d.food_category,
        veg_non_veg=d.veg_non_veg,
        total_quantity=d.total_quantity,
        available_quantity=d.available_quantity,
        claimed_quantity=d.claimed_quantity,
        unit=d.unit,
        estimated_portions=d.estimated_portions,
        preparation_timestamp=d.preparation_timestamp,
        consume_by_timestamp=d.consume_by_timestamp,
        pickup_start_timestamp=d.pickup_start_timestamp,
        pickup_end_timestamp=d.pickup_end_timestamp,
        storage_condition_declared=d.storage_condition_declared,
        allergens_declared=d.allergens_declared or [],
        pickup_address=_mask_address_if_needed(d, has_active_claim=has_active_claim, is_owner_or_admin=is_owner_or_admin),
        latitude=out_lat,
        longitude=out_lon,
        donor_dropoff_possible=d.donor_dropoff_possible,
        allowed_pathways=getattr(d, "allowed_pathways", None) or "BOTH",
        is_simulated=bool(getattr(d, "is_simulated", False)),
        state=d.state,
        prd_status=DonationStateMachine.to_prd_status(d.state),
        rescue_round=d.rescue_round,
        safety_flag_count=d.safety_flag_count,
        human_listing_confirmed=d.human_listing_confirmed,
        additional_notes=d.additional_notes,
        photo_urls=photo_urls or [p.photo_url for p in (d.photos or [])],
        created_at=d.created_at,
    )
