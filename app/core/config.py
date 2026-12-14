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
    # The Console's own address, e.g. https://eventflow.saas.mohammadramiz.in. When set, /console on any
    # other host (the API domain) redirects there, and "/" on that host opens the Console. Empty = the
    # Console is served wherever the API is (dev). nginx must pass the Host header (proxy_set_header Host $host).
    console_url: str = ""

    # The EventFlow product website (legal pages, support, download). Linked from the Console and emails.
    website_url: str = "https://eventflow.mohammadramiz.in"

    # Storage
    # pixelvault: new uploads go to PixelVault (files kept as-is); files saved earlier on disk are still read from storage_dir
    storage_backend: Literal["local", "pixelvault"] = "local"
    storage_dir: str = "./storage"
    pixelvault_url: str = "https://pixelvault.vrindavanvatika.co.in"
    pixelvault_api_key: str | None = None  # sent as X-API-Key if PixelVault is given one
    max_upload_mb: int = 8
    # Every saved photo and logo is compressed to at most this size (quality first, then pixels).
    max_image_kb: int = 1024
    # Biggest image (in pixels) we agree to decode. Stops "decompression bomb" uploads.
    max_image_pixels: int = 40_000_000

    # Abuse protection (per client IP, per worker process). See app/core/hardening.py.
    rate_limit_enabled: bool = True
    rate_limit_per_minute: int = 240
    # 60, not lower: a venue's staff share one Wi-Fi IP (and mobile carriers share IPs), and a wedding
    # morning can mean 20-30 one-time workers signing in at once. OTPs have their own per-number limits.
    rate_limit_auth_per_minute: int = 60
    rate_limit_public_form_per_minute: int = 6
    # Wrong passwords allowed per account in 15 minutes before sign-in is paused.
    login_max_failures: int = 8
    # POST /auth/platform/login (Super Admin by API, no email code). None = only in dev/test.
    platform_api_login: bool | None = None

    # Legal pages (Play Console: privacy policy and account deletion URLs)
    legal_company: str = "Loopax Technologies"
    legal_app_name: str = "EventFlow"
    legal_contact_email: str = "support@loopax.online"
    legal_address: str = "Gaya Road, Islampur, Nalanda, Bihar, India"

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
    def platform_login_allowed(self) -> bool:
        if self.platform_api_login is not None:
            return self.platform_api_login
        return self.environment in ("dev", "test")

    @property
    def cookie_secure(self) -> bool:
        if self.console_cookie_secure is not None:
            return self.console_cookie_secure
        return self.environment not in ("dev", "test")

    def launch_warnings(self) -> list[str]:
        """Settings that work but are not ready for real venues. Logged at every start (prod and staging)."""
        w = []
        if self.sms_provider == "console":
            w.append("SMS_PROVIDER=console: OTP SMS are only written to the log, not sent.")
        if self.whatsapp_provider == "console":
            w.append("WHATSAPP_PROVIDER=console: WhatsApp OTPs are only written to the log.")
        if self.email_provider == "console":
            w.append("EMAIL_PROVIDER=console: invite and OTP emails are only written to the log.")
        if "localhost" in self.public_base_url or "127.0.0.1" in self.public_base_url:
            w.append("PUBLIC_BASE_URL points at localhost: WhatsApp document links will not open on phones.")
        if self.storage_backend == "local":
            w.append("STORAGE_BACKEND=local: uploads stay on this server's disk (not PixelVault).")
        if self.platform_login_allowed:
            w.append("PLATFORM_API_LOGIN is on: Super Admin can sign in by API with only a password (no email code).")
        if not self.rate_limit_enabled:
            w.append("RATE_LIMIT_ENABLED=false: no per-IP request limits.")
        if any("localhost" in o for o in self.cors_origins):
            w.append("CORS_ORIGINS still allows localhost.")
        if not self.console_url:
            w.append("CONSOLE_URL is empty: the Super Admin console is served on the API domain at /console.")
        return w


@lru_cache
def get_settings() -> Settings:
    s = Settings()
    if s.is_prod:
        if s.otp_debug_echo:
            raise RuntimeError("OTP_DEBUG_ECHO must be false in prod")
        if s.jwt_secret.startswith("change-me") or s.otp_secret.startswith("change-me"):
            raise RuntimeError("Set JWT_SECRET and OTP_SECRET in prod")
        if len(s.jwt_secret) < 32 or len(s.otp_secret) < 32:
            raise RuntimeError("JWT_SECRET and OTP_SECRET must be at least 32 characters in prod")
        if s.jwt_secret == s.otp_secret:
            raise RuntimeError("JWT_SECRET and OTP_SECRET must be different in prod")
        if "*" in s.cors_origins:
            raise RuntimeError("CORS_ORIGINS must list the venue websites, not '*', in prod")
    return s
