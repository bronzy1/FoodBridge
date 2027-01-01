from typing import List, Optional
from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession
from backend.app.core.database import get_db
from backend.app.models.entities import (
    User,
    Organization,
    OrganizationVerification,
    RecipientProfile,
)
from backend.app.schemas.dtos import (
    OrganizationCreateRequest,
    OrganizationResponse,
    VerificationSubmitRequest,
    VerificationReviewRequest,
)
from backend.app.api.deps import get_current_user, require_roles
from backend.app.services.notifications import NotificationHub

router = APIRouter(prefix="/organizations", tags=["Organizations"])


ORG_DONOR_TYPES = {"TRUST", "INSTITUTION", "CHARITY", "NGO", "EVENT_HOST", "EDUCATION", "COMMUNITY_KITCHEN"}
ALLOWED_ORG_ROLE_TYPES = {"DONOR", "BUSINESS", "ORGANIZATION", "RECIPIENT"}
STATUTORY_ORG_COMPLIANCE_NOTICE = (
    "Verified Business and Organization food donors must maintain an active 14-digit FSSAI "
    "Licence/Registration and comply with Food Safety and Standards (Recovery and Distribution "
    "of Surplus Food) Regulations."
)


def _normalize_fssai(raw: Optional[str]) -> str:
    return "".join(ch for ch in (raw or "") if ch.isdigit())


@router.post("/", response_model=OrganizationResponse, status_code=status.HTTP_201_CREATED)
async def register_organization(
    req: OrganizationCreateRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    if current_user.role == "INDIVIDUAL":
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Individual household accounts donate directly without registering an organization or FSSAI licence.",
        )

    # Check if user already owns an organization
    stmt = select(Organization).where(Organization.owner_user_id == current_user.id)
    result = await db.execute(stmt)
    if result.scalar_one_or_none():
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="User already registered an organization.",
        )

    raw_role_type = req.role_type.strip().upper()
    if raw_role_type not in ALLOWED_ORG_ROLE_TYPES:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Unsupported role_type '{req.role_type}'. Allowed: {sorted(ALLOWED_ORG_ROLE_TYPES)}.",
        )
    is_donor_org = raw_role_type in {"DONOR", "BUSINESS", "ORGANIZATION"}
    resolved_role_type = "DONOR" if is_donor_org else raw_role_type

    resolved_donor_category: Optional[str] = None
    cleaned_fssai = _normalize_fssai(req.fssai_license_number)
    if is_donor_org:
        explicit_cat = (req.donor_category or "").strip().upper()
        if explicit_cat in {"BUSINESS", "ORGANIZATION"}:
            resolved_donor_category = explicit_cat
        elif raw_role_type == "ORGANIZATION" or req.org_type.strip().upper() in ORG_DONOR_TYPES:
            resolved_donor_category = "ORGANIZATION"
        else:
            resolved_donor_category = "BUSINESS"

        if len(cleaned_fssai) != 14:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail=(
                    "A valid 14-digit FSSAI Licence / Registration Number is required for Business "
                    "and Organization food donors on FoodBridge."
                ),
            )

    new_org = Organization(
        owner_user_id=current_user.id,
        name=req.name,
        org_type=req.org_type.upper(),
        role_type=resolved_role_type,
        donor_category=resolved_donor_category,
        fssai_license_number=cleaned_fssai if cleaned_fssai else req.fssai_license_number,
        darpan_registration_id=req.darpan_registration_id,
        address_line1=req.address_line1,
        address_line2=req.address_line2,
        city=req.city,
        state=req.state,
        pincode=req.pincode,
        latitude=req.latitude,
        longitude=req.longitude,
        contact_phone=req.contact_phone,
        contact_email=req.contact_email,
        operating_hours_start=req.operating_hours_start,
        operating_hours_end=req.operating_hours_end,
        verification_status="PENDING",
    )
    db.add(new_org)
    if resolved_donor_category and not current_user.donor_category:
        current_user.donor_category = resolved_donor_category
    await db.flush()

    # If recipient, create recipient profile with storage & demand details
    if resolved_role_type == "RECIPIENT":
        rec_profile = RecipientProfile(
            organization_id=new_org.id,
            daily_expected_demand_meals=req.daily_expected_demand_meals or 100,
            max_storage_capacity_kg=req.max_storage_capacity_kg or 150.0,
            has_cold_storage=req.has_cold_storage or False,
            has_deep_freeze=req.has_deep_freeze or False,
            has_hot_holding_equipment=req.has_hot_holding_equipment or False,
            accepts_non_veg=req.accepts_non_veg if req.accepts_non_veg is not None else True,
            service_radius_km=req.service_radius_km or 15.0,
            forbidden_allergens=req.forbidden_allergens or [],
        )
        db.add(rec_profile)

    await db.commit()
    await db.refresh(new_org)

    NotificationHub.send_notification(
        recipient_phone=new_org.contact_phone,
        title="Organization Registration Received",
        message=f"Welcome {new_org.name}! Please upload verification documents for approval.",
        category="ONBOARDING",
    )

    return OrganizationResponse(
        id=new_org.id,
        name=new_org.name,
        org_type=new_org.org_type,
        role_type=new_org.role_type,
        donor_category=new_org.donor_category,
        city=new_org.city,
        state=new_org.state,
        latitude=new_org.latitude,
        longitude=new_org.longitude,
        contact_phone=new_org.contact_phone,
        operating_hours_start=new_org.operating_hours_start,
        operating_hours_end=new_org.operating_hours_end,
        verification_status=new_org.verification_status,
        fssai_license_number=new_org.fssai_license_number,
        compliance_notice=STATUTORY_ORG_COMPLIANCE_NOTICE if is_donor_org else None,
        created_at=new_org.created_at,
    )


@router.get("/my", response_model=OrganizationResponse)
async def get_my_organization(
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    stmt = select(Organization).where(Organization.owner_user_id == current_user.id)
    result = await db.execute(stmt)
    org = result.scalar_one_or_none()
    if not org:
        raise HTTPException(status_code=404, detail="No organization profile found for user.")
    return OrganizationResponse(
        id=org.id,
        name=org.name,
        org_type=org.org_type,
        role_type=org.role_type,
        donor_category=org.donor_category,
        city=org.city,
        state=org.state,
        latitude=org.latitude,
        longitude=org.longitude,
        contact_phone=org.contact_phone,
        operating_hours_start=org.operating_hours_start,
        operating_hours_end=org.operating_hours_end,
        verification_status=org.verification_status,
        fssai_license_number=org.fssai_license_number,
        compliance_notice=STATUTORY_ORG_COMPLIANCE_NOTICE if org.role_type == "DONOR" else None,
        created_at=org.created_at,
    )


@router.post("/verification", status_code=status.HTTP_201_CREATED)
async def submit_verification_document(
    req: VerificationSubmitRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    stmt = select(Organization).where(Organization.owner_user_id == current_user.id)
    result = await db.execute(stmt)
    org = result.scalar_one_or_none()
    if not org:
        raise HTTPException(status_code=404, detail="Organization not found.")

    document_url = req.document_url.strip()
    if len(document_url) > 1000 or not (
        document_url.startswith("/uploads/")
        or document_url.startswith("https://")
        or document_url.startswith("http://")
    ):
        raise HTTPException(
            status_code=400,
            detail="Verification document URL must be an /uploads/ path or an http(s) URL.",
        )

    verif = OrganizationVerification(
        organization_id=org.id,
        document_type=req.document_type,
        document_url=document_url,
        status="SUBMITTED",
    )
    db.add(verif)
    await db.commit()
    return {"message": "Verification document uploaded successfully.", "verification_id": verif.id}
