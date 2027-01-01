import time
from collections import deque
from fastapi import APIRouter, Depends, HTTPException, Request, status
from sqlalchemy import select, or_
from sqlalchemy.exc import IntegrityError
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
from backend.app.core.rate_limit import RATE_LIMITER, client_ip

router = APIRouter(prefix="/auth", tags=["Authentication"])
ALLOWED_ROLES = {"DONOR", "INDIVIDUAL", "INDIVIDUAL_RECIPIENT", "BUSINESS", "ORGANIZATION", "RECIPIENT", "VOLUNTEER"}
ALLOWED_DONOR_CATEGORIES = {"INDIVIDUAL", "BUSINESS", "ORGANIZATION"}

# Lightweight in-process brute-force guard for login attempts.
_LOGIN_MAX_FAILURES = 10
_LOGIN_WINDOW_SECONDS = 300
_FAILED_LOGINS: dict[str, deque] = {}


def _login_key(request: Request, identifier: str) -> str:
    host = request.client.host if request.client else "unknown"
    return f"{host}:{identifier.strip().lower()}"


def _ensure_login_not_throttled(key: str) -> None:
    attempts = _FAILED_LOGINS.get(key)
    if not attempts:
        return
    cutoff = time.monotonic() - _LOGIN_WINDOW_SECONDS
    while attempts and attempts[0] < cutoff:
        attempts.popleft()
    if len(attempts) >= _LOGIN_MAX_FAILURES:
        raise HTTPException(
            status_code=status.HTTP_429_TOO_MANY_REQUESTS,
            detail="Too many failed login attempts. Try again in a few minutes.",
            headers={"Retry-After": str(_LOGIN_WINDOW_SECONDS)},
        )


def _record_login_failure(key: str) -> None:
    _FAILED_LOGINS.setdefault(key, deque()).append(time.monotonic())
    if len(_FAILED_LOGINS) > 2000:
        # Drop the oldest tracked key to keep memory bounded.
        _FAILED_LOGINS.pop(next(iter(_FAILED_LOGINS)))


@router.post("/register", response_model=TokenResponse, status_code=status.HTTP_201_CREATED)
async def register_user(req: UserRegisterRequest, request: Request, db: AsyncSession = Depends(get_db)):
    RATE_LIMITER.check(f"register:{client_ip(request)}", limit=30, window_seconds=600)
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

    phone_number = req.phone_number.strip()
    full_name = req.full_name.strip()
    if not phone_number or not full_name:
        raise HTTPException(status_code=400, detail="Phone number and full name are required.")

    # Check if user already exists
    stmt = select(User).where(
        or_(
            User.phone_number == phone_number,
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
        phone_number=phone_number,
        email=req.email,
        password_hash=hash_password(req.password),
        full_name=full_name,
        role=effective_role,
        donor_category=resolved_category,
    )
    db.add(new_user)
    try:
        await db.commit()
    except IntegrityError:
        await db.rollback()
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="User with this phone number or email already exists.",
        )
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
async def login_user(req: UserLoginRequest, request: Request, db: AsyncSession = Depends(get_db)):
    identifier = req.phone_or_email.strip()
    login_key = _login_key(request, identifier)
    _ensure_login_not_throttled(login_key)
    stmt = select(User).where(
        or_(
            User.phone_number == identifier,
            User.email == identifier,
        )
    )
    result = await db.execute(stmt)
    user = result.scalar_one_or_none()
    if not user or not user.is_active or not verify_password(req.password, user.password_hash):
        _record_login_failure(login_key)
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Incorrect phone/email or password.",
        )
    _FAILED_LOGINS.pop(login_key, None)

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
