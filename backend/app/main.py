import math
from contextlib import asynccontextmanager
from fastapi import FastAPI, Request
from fastapi.encoders import jsonable_encoder
from fastapi.exceptions import RequestValidationError
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse
from fastapi.staticfiles import StaticFiles
from sqlalchemy import func, select
from backend.app.core.config import settings
from backend.app.core.database import AsyncSessionLocal, engine, Base, migrate_schema_if_needed
import backend.app.models.entities  # Ensure all models are registered
from backend.app.models.entities import User

# Import routers
from backend.app.api.v1.auth import router as auth_router
from backend.app.api.v1.organizations import router as org_router
from backend.app.api.v1.donations import router as donation_router
from backend.app.api.v1.claims import router as claim_router
from backend.app.api.v1.rescue import router as rescue_router
from backend.app.api.v1.admin import router as admin_router
from backend.app.api.v1.impact import router as impact_router
from backend.app.api.v1.notifications import router as notification_router
from backend.app.api.v1.volunteer import router as volunteer_router
from backend.app.api.v1.distributions import router as distributions_router
from backend.app.api.v1.individual_recipients import router as individual_recipient_router


DEV_JWT_SECRET = "foodbridge-super-secret-jwt-key-for-development-2026-kerala"


@asynccontextmanager
async def lifespan(app: FastAPI):
    if settings.ENVIRONMENT.lower() == "production" and settings.JWT_SECRET == DEV_JWT_SECRET:
        raise RuntimeError("JWT_SECRET must be set to a strong private value in production.")
    settings.uploads_path.mkdir(parents=True, exist_ok=True)
    # Create tables on startup and apply idempotent schema migrations
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.create_all)
        await conn.run_sync(migrate_schema_if_needed)

    if settings.SEED_DEMO_ON_START:
        async with AsyncSessionLocal() as session:
            user_count = (await session.execute(select(func.count(User.id)))).scalar() or 0
        if user_count == 0:
            # Imported here to keep startup imports light and avoid a cycle with seed setup.
            from backend.seed.seed_kerala_demo import run_kerala_demo
            await run_kerala_demo()
    yield


app = FastAPI(
    title=settings.PROJECT_NAME,
    version=settings.VERSION,
    description=(
        "FoodBridge API (PRD v2.0): Surplus food rescue coordination layer for "
        "Thiruvananthapuram, Kerala. Prototype uses rules-based matching (not AI) "
        "and marks demo/seed records as sample/simulated data."
    ),
    lifespan=lifespan,
)

# Static uploads serving
settings.uploads_path.mkdir(parents=True, exist_ok=True)
app.mount("/uploads", StaticFiles(directory=str(settings.uploads_path), check_dir=False), name="uploads")

# CORS: only mount when explicit web origins are configured.
if settings.BACKEND_CORS_ORIGINS:
    app.add_middleware(
        CORSMiddleware,
        allow_origins=settings.BACKEND_CORS_ORIGINS,
        allow_credentials="*" not in settings.BACKEND_CORS_ORIGINS,
        allow_methods=["GET", "POST", "PATCH", "PUT", "DELETE", "OPTIONS"],
        allow_headers=["Authorization", "Content-Type", "Accept"],
    )


def _sanitize_json_value(value):
    """Replace non-finite floats so validation errors never crash JSON encoding."""
    if isinstance(value, float) and not math.isfinite(value):
        return str(value)
    if isinstance(value, dict):
        return {k: _sanitize_json_value(v) for k, v in value.items()}
    if isinstance(value, (list, tuple)):
        return [_sanitize_json_value(v) for v in value]
    return value


@app.exception_handler(RequestValidationError)
async def safe_validation_exception_handler(request: Request, exc: RequestValidationError):
    errors = _sanitize_json_value(exc.errors())
    return JSONResponse(status_code=422, content={"detail": jsonable_encoder(errors)})


MAX_JSON_BODY_BYTES = 1 * 1024 * 1024
MAX_UPLOAD_BODY_BYTES = settings.MAX_PHOTO_UPLOAD_BYTES + 2 * 1024 * 1024


@app.middleware("http")
async def add_security_headers(request, call_next):
    response = await call_next(request)
    response.headers.setdefault("X-Content-Type-Options", "nosniff")
    response.headers.setdefault("X-Frame-Options", "DENY")
    response.headers.setdefault("Referrer-Policy", "no-referrer")
    response.headers.setdefault("Permissions-Policy", "camera=(self), geolocation=(self), microphone=()")
    response.headers.setdefault("X-Permitted-Cross-Domain-Policies", "none")
    if settings.ENVIRONMENT.lower() in {"production", "prod"}:
        response.headers.setdefault("Strict-Transport-Security", "max-age=31536000; includeSubDomains")
    return response


@app.middleware("http")
async def limit_request_body_size(request, call_next):
    if request.method in {"POST", "PUT", "PATCH"}:
        raw_length = request.headers.get("content-length")
        if raw_length:
            try:
                content_length = int(raw_length)
            except ValueError:
                content_length = 0
            max_bytes = (
                MAX_UPLOAD_BODY_BYTES
                if request.url.path.endswith("/donations/upload-photo")
                else MAX_JSON_BODY_BYTES
            )
            if content_length > max_bytes:
                from fastapi.responses import JSONResponse

                return JSONResponse(
                    status_code=413,
                    content={"detail": "Request body is too large."},
                )
    return await call_next(request)

# Include v1 Routers
api_v1 = f"{settings.API_V1_STR}"
app.include_router(auth_router, prefix=api_v1)
app.include_router(org_router, prefix=api_v1)
app.include_router(donation_router, prefix=api_v1)
app.include_router(claim_router, prefix=api_v1)
app.include_router(rescue_router, prefix=api_v1)
app.include_router(admin_router, prefix=api_v1)
app.include_router(impact_router, prefix=api_v1)
app.include_router(notification_router, prefix=api_v1)
app.include_router(volunteer_router, prefix=api_v1)
app.include_router(distributions_router, prefix=api_v1)
app.include_router(individual_recipient_router, prefix=api_v1)


@app.get("/health")
async def health_check():
    return {
        "status": "healthy",
        "service": settings.PROJECT_NAME,
        "version": settings.VERSION,
        "environment": "THIRUVANANTHAPURAM_PILOT_PROTOTYPE",
        "city": settings.DEFAULT_CITY,
        "matching_method": "Rules-based matching",
        "notice": settings.SIMULATED_DATA_BANNER,
    }


@app.get("/")
async def root():
    return {
        "message": "Welcome to FoodBridge API (PRD v2.0)",
        "docs_url": "/docs",
        "api_version": settings.VERSION,
        "matching_method": "Deterministic rules-based matching (35/30/25/10 — not AI)",
        "disclaimer": (
            "Listing Draft Helper assists data entry only and never certifies food safety. "
            "FoodBridge does not guarantee food safety or claim unvalidated emissions savings."
        ),
    }
