from functools import lru_cache
from typing import Literal

from pydantic import Field, field_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    app_name: str = "EventFlow API"
    environment: Literal["dev", "test", "staging", "prod"] = "dev"
    api_prefix: str = "/api/v1"
    public_base_url: str = "http://localhost:8000"
    app_download_url: str = "https://play.google.com/store/apps/details?id=in.loopax.ramiz.eventflow"
    cors_origins: list[str] = Field(default_factory=lambda: ["http://localhost:5173"])

    # Database: your existing PostgreSQL. The app connects as a NON-superuser role so
    # row-level security applies (see sql/setup-app-role.sql).
    database_url: str = "postgresql+asyncpg://eventflow_app:eventflow_app@localhost:5432/eventflow"
    # Migrations run as the table owner.
    migration_database_url: str = "postgresql+asyncpg://eventflow:eventflow@localhost:5432/eventflow"
    app_db_role: str = "eventflow_app"
    db_echo: bool = False

    # Security
    jwt_secret: str = "change-me-in-env"
    jwt_algorithm: str = "HS256"
    access_token_minutes: int = 30
    refresh_token_days: int = 30
    setup_token_minutes: int = 30
    otp_secret: str = "change-me-too"

    # OTP
    otp_length: int = 6
    otp_ttl_seconds: int = 300
    otp_max_attempts: int = 5
    otp_resend_cooldown_seconds: int = 30
    otp_max_per_hour: int = 5
    otp_debug_echo: bool = False  # returns the OTP in the API response; NEVER enable in prod
    sms_provider: Literal["console", "twilio"] = "console"
    whatsapp_provider: Literal["console", "twilio", "none"] = "console"
    email_provider: Literal["console", "smtp"] = "console"

    twilio_account_sid: str = ""
    twilio_auth_token: str = ""
    twilio_sms_from: str = ""
    twilio_whatsapp_from: str = ""  # e.g. whatsapp:+14155238886
    twilio_whatsapp_otp_content_sid: str = ""  # approved WhatsApp template with one {{1}} variable

    smtp_host: str = ""
    smtp_port: int = 587
    smtp_username: str = ""
    smtp_password: str = ""
    smtp_from: str = "EventFlow <no-reply@loopax.online>"
    smtp_starttls: bool = True

    # Business rules
    default_timezone: str = "Asia/Kolkata"
    default_client_grace_days: int = 30
    default_country_code: str = "IN"
    worker_pin_max_failures: int = 5

    # EventFlow Console (Super Admin web panel, served at /console)
    console_cookie_secure: bool | None = None  # None = secure everywhere except dev/test (plain http on localhost)

    # Storage
    # pixelvault: new uploads go to PixelVault (files kept as-is); files saved earlier on disk are still read from storage_dir
    storage_backend: Literal["local", "pixelvault"] = "local"
    storage_dir: str = "./storage"
    pixelvault_url: str = "https://pixelvault.vrindavanvatika.co.in"
    pixelvault_api_key: str | None = None  # sent as X-API-Key if PixelVault is given one
    max_upload_mb: int = 8

    @field_validator("database_url", "migration_database_url")
    @classmethod
    def _asyncpg_url(cls, v: str) -> str:
        """Accept a plain postgres:// URL (as most providers give it) and use the asyncpg driver."""
        for prefix in ("postgres://", "postgresql://", "postgresql+psycopg2://", "postgresql+psycopg://"):
            if v.startswith(prefix):
                v = "postgresql+asyncpg://" + v[len(prefix):]
                break
        # asyncpg calls it ssl=, not sslmode=
        return v.replace("sslmode=", "ssl=")

    @property
    def is_prod(self) -> bool:
        return self.environment == "prod"

    @property
    def cookie_secure(self) -> bool:
        if self.console_cookie_secure is not None:
            return self.console_cookie_secure
        return self.environment not in ("dev", "test")


@lru_cache
def get_settings() -> Settings:
    s = Settings()
    if s.is_prod:
        if s.otp_debug_echo:
            raise RuntimeError("OTP_DEBUG_ECHO must be false in prod")
        if s.jwt_secret.startswith("change-me") or s.otp_secret.startswith("change-me"):
            raise RuntimeError("Set JWT_SECRET and OTP_SECRET in prod")
    return s
