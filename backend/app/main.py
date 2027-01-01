from contextlib import asynccontextmanager
from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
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


@app.middleware("http")
async def add_security_headers(request, call_next):
    response = await call_next(request)
    response.headers.setdefault("X-Content-Type-Options", "nosniff")
    response.headers.setdefault("X-Frame-Options", "DENY")
    response.headers.setdefault("Referrer-Policy", "no-referrer")
    return response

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
