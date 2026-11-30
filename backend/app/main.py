from contextlib import asynccontextmanager
from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from fastapi.staticfiles import StaticFiles
from backend.app.core.config import settings
from backend.app.core.database import engine, Base, migrate_schema_if_needed
import backend.app.models.entities  # Ensure all models are registered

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


@asynccontextmanager
async def lifespan(app: FastAPI):
    settings.uploads_path.mkdir(parents=True, exist_ok=True)
    # Create tables on startup and apply idempotent schema migrations
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.create_all)
        await conn.run_sync(migrate_schema_if_needed)
    yield


app = FastAPI(
    title=settings.PROJECT_NAME,
    version=settings.VERSION,
    description="FoodBridge API: Surplus food rescue coordination layer for the Indian context (Kerala).",
    lifespan=lifespan,
)

# Static uploads serving
settings.uploads_path.mkdir(parents=True, exist_ok=True)
app.mount("/uploads", StaticFiles(directory=str(settings.uploads_path), check_dir=False), name="uploads")

# CORS
app.add_middleware(
    CORSMiddleware,
    allow_origins=settings.BACKEND_CORS_ORIGINS,
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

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


@app.get("/health")
async def health_check():
    return {
        "status": "healthy",
        "service": settings.PROJECT_NAME,
        "version": settings.VERSION,
        "environment": "KERALA_PILOT_PROTOTYPE",
        "notice": settings.SIMULATED_DATA_BANNER,
    }


@app.get("/")
async def root():
    return {
        "message": "Welcome to FoodBridge API",
        "docs_url": "/docs",
        "api_version": settings.VERSION,
        "disclaimer": "AI assists data entry only. AI never certifies food safety.",
    }
