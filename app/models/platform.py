"""Platform tables for the EventFlow Console (Super Admin web panel).

None of these belong to a venue, so they have no row-level security. The console
always works in system mode (app.system = 'on').
"""

import uuid
from datetime import datetime
from decimal import Decimal

from sqlalchemy import Boolean, DateTime, ForeignKey, Integer, Numeric, String, func
from sqlalchemy.dialects.postgresql import JSONB, UUID
from sqlalchemy.orm import Mapped, mapped_column

from app.models.base import Base, IdMixin, TimestampMixin


class Plan(IdMixin, TimestampMixin, Base):
    """A subscription plan (screen S09). Venues point at it by code (tenants.plan)."""

    __tablename__ = "plans"

    code: Mapped[str] = mapped_column(String(40), unique=True)  # "venue"
    name: Mapped[str] = mapped_column(String(60))  # "Venue"
    tagline: Mapped[str | None] = mapped_column(String(160))
    price_month: Mapped[Decimal] = mapped_column(Numeric(12, 2), default=Decimal(0))
    # None = unlimited
    max_workers: Mapped[int | None] = mapped_column(Integer)
    max_spaces: Mapped[int | None] = mapped_column(Integer)
    storage_gb: Mapped[int | None] = mapped_column(Integer)
    whatsapp_per_month: Mapped[int | None] = mapped_column(Integer)
    is_featured: Mapped[bool] = mapped_column(Boolean, default=False)  # 'Most venues'
    is_active: Mapped[bool] = mapped_column(Boolean, default=True)
    sort_order: Mapped[int] = mapped_column(Integer, default=0)


class PlatformSetting(Base):
    """Key/value settings for the whole platform (screen S10)."""

    __tablename__ = "platform_settings"

    key: Mapped[str] = mapped_column(String(60), primary_key=True)
    value: Mapped[dict] = mapped_column(JSONB, default=dict)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now(), onupdate=func.now())
    updated_by_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True))


class ConsoleSession(IdMixin, Base):
    """A signed-in browser of a Loopax team member. The cookie holds a random token; we keep only its hash."""

    __tablename__ = "console_sessions"

    admin_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("super_admins.id", ondelete="CASCADE"), index=True)
    token_hash: Mapped[str] = mapped_column(String(128), unique=True)
    user_agent: Mapped[str | None] = mapped_column(String(300))
    ip: Mapped[str | None] = mapped_column(String(64))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())
    last_seen_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    revoked_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))


class ConsoleDraft(Base):
    """An unfinished console form (the Add venue wizard), one per team member and kind.

    Saved as the form is filled in, so closing the tab or leaving half-way loses nothing: the form opens
    again on the same step with the same answers. Deleted when the venue is created or on 'Start over'.
    """

    __tablename__ = "console_drafts"

    admin_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("super_admins.id", ondelete="CASCADE"), primary_key=True
    )
    kind: Mapped[str] = mapped_column(String(40), primary_key=True)  # "venue"
    step: Mapped[int] = mapped_column(Integer, default=1)
    data: Mapped[dict] = mapped_column(JSONB, default=dict)
    logo_key: Mapped[str | None] = mapped_column(String(300))  # logo chosen in the draft, already cleaned
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now(), onupdate=func.now())


class ConsoleTrustedBrowser(IdMixin, Base):
    """A browser that already passed the email code, so two-step sign-in does not ask again (90 days)."""

    __tablename__ = "console_trusted_browsers"

    admin_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("super_admins.id", ondelete="CASCADE"), index=True)
    token_hash: Mapped[str] = mapped_column(String(128), unique=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())
    last_used_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
