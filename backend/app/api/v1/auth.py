from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import select, or_
from sqlalchemy.ext.asyncio import AsyncSession
from backend.app.core.database import get_db
from backend.app.core.security import hash_password, verify_password, create_access_token
from backend.app.models.entities import User, Organization
from backend.app.schemas.dtos import (
    UserRegisterRequest,
    UserLoginRequest,
    TokenResponse,
    UserProfileResponse,
)
from backend.app.api.deps import get_current_user

router = APIRouter(prefix="/auth", tags=["Authentication"])
ALLOWED_ROLES = {"DONOR", "INDIVIDUAL", "INDIVIDUAL_RECIPIENT", "BUSINESS", "ORGANIZATION", "RECIPIENT", "VOLUNTEER", "ADMIN"}
ALLOWED_DONOR_CATEGORIES = {"INDIVIDUAL", "BUSINESS", "ORGANIZATION"}


@router.post("/register", response_model=TokenResponse, status_code=status.HTTP_201_CREATED)
async def register_user(req: UserRegisterRequest, db: AsyncSession = Depends(get_db)):
    raw_role = req.role.strip().upper()
    if raw_role not in ALLOWED_ROLES:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Unsupported role '{req.role}'. Allowed roles: {sorted(ALLOWED_ROLES)}.",
        )

    if raw_role in {"BUSINESS", "ORGANIZATION"}:
        effective_role = "DONOR"
        resolved_category = raw_role
    elif raw_role == "INDIVIDUAL":
        effective_role = "INDIVIDUAL"
        resolved_category = "INDIVIDUAL"
    elif raw_role == "DONOR":
        effective_role = "DONOR"
        cat = (req.donor_category or "BUSINESS").strip().upper()
        if cat not in {"BUSINESS", "ORGANIZATION"}:
            cat = "BUSINESS"
        resolved_category = cat
    else:
        effective_role = raw_role
        resolved_category = None

    # Check if user already exists
    stmt = select(User).where(
        or_(
            User.phone_number == req.phone_number,
            User.email == req.email if req.email else False,
        )
    )
    result = await db.execute(stmt)
    existing = result.scalar_one_or_none()
    if existing:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="User with this phone number or email already exists.",
        )

    new_user = User(
        phone_number=req.phone_number,
        email=req.email,
        password_hash=hash_password(req.password),
        full_name=req.full_name,
        role=effective_role,
        donor_category=resolved_category,
    )
    db.add(new_user)
    await db.commit()
    await db.refresh(new_user)

    token = create_access_token(subject=new_user.id, role=new_user.role)
    return TokenResponse(
        access_token=token,
        role=new_user.role,
        user_id=new_user.id,
        full_name=new_user.full_name,
        donor_category=new_user.donor_category,
    )


@router.post("/login", response_model=TokenResponse)
async def login_user(req: UserLoginRequest, db: AsyncSession = Depends(get_db)):
    stmt = select(User).where(
        or_(
            User.phone_number == req.phone_or_email,
            User.email == req.phone_or_email,
        )
    )
    result = await db.execute(stmt)
    user = result.scalar_one_or_none()
    if not user or not verify_password(req.password, user.password_hash):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Incorrect phone/email or password.",
        )

    # Fetch associated organization if exists
    org_stmt = select(Organization).where(Organization.owner_user_id == user.id)
    org_res = await db.execute(org_stmt)
    org = org_res.scalar_one_or_none()

    token = create_access_token(subject=user.id, role=user.role)
    resolved_cat = user.donor_category or (org.donor_category if org else ("INDIVIDUAL" if user.role == "INDIVIDUAL" else None))
    return TokenResponse(
        access_token=token,
        role=user.role,
        user_id=user.id,
        full_name=user.full_name,
        donor_category=resolved_cat,
        organization_id=org.id if org else None,
        organization_name=org.name if org else None,
        verification_status=org.verification_status if org else None,
    )


@router.get("/me", response_model=UserProfileResponse)
async def get_my_profile(current_user: User = Depends(get_current_user)):
    return UserProfileResponse(
        id=current_user.id,
        phone_number=current_user.phone_number,
        email=current_user.email,
        full_name=current_user.full_name,
        role=current_user.role,
        donor_category=current_user.donor_category,
        is_active=current_user.is_active,
        created_at=current_user.created_at,
    )
