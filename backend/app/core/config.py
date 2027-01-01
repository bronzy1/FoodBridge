from pathlib import Path
from typing import List
from pydantic_settings import BaseSettings, SettingsConfigDict

BACKEND_DIR = Path(__file__).resolve().parents[2]
DEFAULT_SQLITE_DB = BACKEND_DIR / "foodbridge.db"


class Settings(BaseSettings):
    PROJECT_NAME: str = "FoodBridge"
    VERSION: str = "2.0.3"
    ENVIRONMENT: str = "development"
    API_V1_STR: str = "/api/v1"
    DEFAULT_CITY: str = "Thiruvananthapuram"
    DEFAULT_STATE: str = "Kerala"
    DEFAULT_LAT: float = 8.5060
    DEFAULT_LON: float = 76.9569
    
    # Security
    JWT_SECRET: str = "foodbridge-super-secret-jwt-key-for-development-2026-kerala"
    ALGORITHM: str = "HS256"
    ACCESS_TOKEN_EXPIRE_MINUTES: int = 60 * 24 * 7  # 7 days
    
    # Database
    # Default to sqlite+aiosqlite in backend/ for consistent execution from any cwd
    DATABASE_URL: str = f"sqlite+aiosqlite:///{DEFAULT_SQLITE_DB.as_posix()}"
    
    # PRD v2.0 Explainable Rules-Based Matching Weights (sum = 1.00; NOT AI)
    WEIGHT_PICKUP_FEASIBILITY_DISTANCE: float = 0.35
    WEIGHT_URGENCY: float = 0.30
    WEIGHT_QUANTITY_CAPACITY_FIT: float = 0.25
    WEIGHT_RECIPIENT_PREFERENCE: float = 0.10
    
    # Rescue Urgency Settings
    URGENCY_THRESHOLD_HOURS: float = 2.0
    TIE_BAND_EPSILON: float = 0.015
    
    # Rescue Rounds (Kilometers)
    ROUND_1_RADIUS_KM: float = 5.0
    ROUND_2_RADIUS_KM: float = 12.0
    ROUND_3_RADIUS_KM: float = 25.0
    
    # Impact conversion
    KG_PER_MEAL: float = 0.40  # 400g per meal estimate
    
    # Sandbox Notifications & Honesty Banner (FR-26)
    SANDBOX_SMS_MODE: bool = True
    # Optional: seed labeled demo data on first startup when the database has no users
    SEED_DEMO_ON_START: bool = False
    SIMULATED_DATA_BANNER: str = "SAMPLE / SIMULATED DATA"
    
    # CORS: keep empty for the native Android client. Set explicit web origins only when needed.
    BACKEND_CORS_ORIGINS: List[str] = []
    
    # Listing Draft Helper (multi-tier free vision pipeline; human verification mandatory)
    GEMINI_API_KEY: str = ""
    GEMINI_MODEL: str = "gemini-2.5-flash"
    OPENROUTER_API_KEY: str = ""
    OPENROUTER_VISION_MODEL: str = "openrouter/free"
    GROQ_API_KEY: str = ""
    GROQ_VISION_MODEL: str = "meta-llama/llama-4-scout-17b-16e-instruct"
    LOCAL_ONNX_ENABLED: bool = True
    LOCAL_ONNX_AUTO_DOWNLOAD: bool = True
    LOCAL_ONNX_MODEL_DIR: str = str(BACKEND_DIR / "models" / "food101_swin")
    LOCAL_ONNX_MIN_CONFIDENCE: float = 0.20
    UPLOADS_DIR: str = str(BACKEND_DIR / "uploads")
    MAX_PHOTO_UPLOAD_BYTES: int = 10 * 1024 * 1024  # 10 MB

    @property
    def uploads_path(self) -> Path:
        return Path(self.UPLOADS_DIR)

    model_config = SettingsConfigDict(
        case_sensitive=True,
        env_file=str(BACKEND_DIR / ".env"),
    )


settings = Settings()
