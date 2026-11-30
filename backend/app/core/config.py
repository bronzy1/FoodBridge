from pathlib import Path
from typing import List
from pydantic_settings import BaseSettings, SettingsConfigDict

BACKEND_DIR = Path(__file__).resolve().parents[2]
DEFAULT_SQLITE_DB = BACKEND_DIR / "foodbridge.db"


class Settings(BaseSettings):
    PROJECT_NAME: str = "FoodBridge"
    VERSION: str = "1.0.0"
    API_V1_STR: str = "/api/v1"
    
    # Security
    JWT_SECRET: str = "foodbridge-super-secret-jwt-key-for-development-2026-kerala"
    ALGORITHM: str = "HS256"
    ACCESS_TOKEN_EXPIRE_MINUTES: int = 60 * 24 * 7  # 7 days
    
    # Database
    # Default to sqlite+aiosqlite in backend/ for consistent execution from any cwd
    DATABASE_URL: str = f"sqlite+aiosqlite:///{DEFAULT_SQLITE_DB.as_posix()}"
    
    # Rescue Engine Default Weights
    WEIGHT_TIME_FEASIBILITY: float = 0.25
    WEIGHT_UNMET_DEMAND: float = 0.20
    WEIGHT_FAIRNESS: float = 0.20
    WEIGHT_DIET_FIT: float = 0.15
    WEIGHT_STORAGE_HEADROOM: float = 0.10
    WEIGHT_CLAIM_RELIABILITY: float = 0.10
    
    # Rescue Urgency Settings
    URGENCY_THRESHOLD_HOURS: float = 2.0
    TIE_BAND_EPSILON: float = 0.015
    
    # Rescue Rounds (Kilometers)
    ROUND_1_RADIUS_KM: float = 5.0
    ROUND_2_RADIUS_KM: float = 12.0
    ROUND_3_RADIUS_KM: float = 25.0
    
    # Impact conversion
    KG_PER_MEAL: float = 0.40  # 400g per meal estimate
    
    # Sandbox Notifications
    SANDBOX_SMS_MODE: bool = True
    SIMULATED_DATA_BANNER: str = "SIMULATED DATA"
    
    # CORS
    BACKEND_CORS_ORIGINS: List[str] = ["*"]
    
    # Gemini AI & Uploads
    GEMINI_API_KEY: str = ""
    GEMINI_MODEL: str = "gemini-2.5-flash"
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
