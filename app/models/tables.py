import uuid
from datetime import date, datetime
from decimal import Decimal

from sqlalchemy import (
    JSON,
    Boolean,
    Date,
    DateTime,
    ForeignKey,
    Integer,
    Numeric,
    String,
    Text,
    UniqueConstraint,
    func,
)
from sqlalchemy.dialects.postgresql import JSONB, UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.models.base import Base, IdMixin, TenantMixin, TimestampMixin

JsonB = JSONB().with_variant(JSON(), "sqlite")


# ---------------------------------------------------------------- platform


class Tenant(IdMixin, TimestampMixin, Base):
    """A venue (business) on EventFlow. Created by Loopax from the Super Admin panel."""

    __tablename__ = "tenants"

    slug: Mapped[str] = mapped_column(String(60), unique=True)
    code_prefix: Mapped[str] = mapped_column(String(6), unique=True)  # "VV" -> worker code VV-4821
    name: Mapped[str] = mapped_column(String(120))
    tagline: Mapped[str | None] = mapped_column(String(160))
    business_type: Mapped[str] = mapped_column(String(40), default="banquet_hall")
    address: Mapped[str | None] = mapped_column(Text)
    phone: Mapped[str | None] = mapped_column(String(20))
    email: Mapped[str | None] = mapped_column(String(160))
    website: Mapped[str | None] = mapped_column(String(200))
    gstin: Mapped[str | None] = mapped_column(String(15))
    status: Mapped[str] = mapped_column(String(20), default="active")
    plan: Mapped[str] = mapped_column(String(40), default="venue")  # plans.code
    trial_ends_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))  # None = paid / no trial
    paused_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    timezone: Mapped[str] = mapped_column(String(40), default="Asia/Kolkata")

    # Branding (Super Admin step "Brand")
    brand_color: Mapped[str] = mapped_column(String(7), default="#6C4CF1")
    highlight_color: Mapped[str | None] = mapped_column(String(7))
    logo_key: Mapped[str | None] = mapped_column(String(300))

    # Venue settings: role permissions, client grace days, tentative hold days ...
    settings: Mapped[dict] = mapped_column(JsonB, default=dict)


class SuperAdmin(IdMixin, TimestampMixin, Base):
    """Loopax platform team. Not tied to a venue."""

    __tablename__ = "super_admins"

    email: Mapped[str] = mapped_column(String(160), unique=True)
    name: Mapped[str] = mapped_column(String(120))
    password_hash: Mapped[str] = mapped_column(String(200))
    is_active: Mapped[bool] = mapped_column(Boolean, default=True)
    must_change_password: Mapped[bool] = mapped_column(Boolean, default=False, server_default="false")
    last_login_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))


# ---------------------------------------------------------------- people


class User(IdMixin, TimestampMixin, TenantMixin, Base):
    """Admin-mode people of a venue: owner, manager, accountant."""

    __tablename__ = "users"
    __table_args__ = (
        UniqueConstraint("tenant_id", "phone"),
        UniqueConstraint("tenant_id", "email"),
    )

    role: Mapped[str] = mapped_column(String(20))
    status: Mapped[str] = mapped_column(String(20), default="invited")
    name: Mapped[str] = mapped_column(String(120))
    display_name: Mapped[str | None] = mapped_column(String(80))  # "Anil ji"
    phone: Mapped[str | None] = mapped_column(String(20), index=True)
    email: Mapped[str | None] = mapped_column(String(160), index=True)
    password_hash: Mapped[str | None] = mapped_column(String(200))
    photo_key: Mapped[str | None] = mapped_column(String(300))
    # {"money.view": true} - per-person switches on top of the role's switches
    permission_overrides: Mapped[dict] = mapped_column(JsonB, default=dict)
    invited_by_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True))
    last_login_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))


class Department(IdMixin, TimestampMixin, TenantMixin, Base):
    __tablename__ = "departments"
    __table_args__ = (UniqueConstraint("tenant_id", "name"),)

    name: Mapped[str] = mapped_column(String(80))
    name_hi: Mapped[str | None] = mapped_column(String(80))
    color: Mapped[str | None] = mapped_column(String(7))
    icon: Mapped[str | None] = mapped_column(String(40))
    head_worker_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True))
    sort_order: Mapped[int] = mapped_column(Integer, default=0)
    is_active: Mapped[bool] = mapped_column(Boolean, default=True)


class Worker(IdMixin, TimestampMixin, TenantMixin, Base):
    """Worker-mode people: full-time staff and one-time helpers, including outside vendors."""

    __tablename__ = "workers"
    __table_args__ = (UniqueConstraint("tenant_id", "phone"),)

    code: Mapped[str] = mapped_column(String(16), unique=True)  # "VV-4821", globally unique
    employment_type: Mapped[str] = mapped_column(String(20))
    status: Mapped[str] = mapped_column(String(20), default="invited")
    name: Mapped[str] = mapped_column(String(120))
    phone: Mapped[str] = mapped_column(String(20))
    department_id: Mapped[uuid.UUID | None] = mapped_column(
        UUID(as_uuid=True), ForeignKey("departments.id", ondelete="SET NULL")
    )
    job_title: Mapped[str | None] = mapped_column(String(80))
    is_outside_vendor: Mapped[bool] = mapped_column(Boolean, default=False)
    vendor_name: Mapped[str | None] = mapped_column(String(120))

    # One-time workers: the code stops working after valid_until.
    booking_id: Mapped[uuid.UUID | None] = mapped_column(
        UUID(as_uuid=True), ForeignKey("bookings.id", ondelete="SET NULL")
    )
    valid_until: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))

    pay_amount: Mapped[Decimal | None] = mapped_column(Numeric(12, 2))
    pay_unit: Mapped[str | None] = mapped_column(String(20))

    # Full-time workers register a live photo (consent recorded).
    photo_key: Mapped[str | None] = mapped_column(String(300))
    photo_consent_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))

    pin_hash: Mapped[str | None] = mapped_column(String(200))
    pin_failed_count: Mapped[int] = mapped_column(Integer, default=0)
    last_login_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    created_by_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True))

    department: Mapped[Department | None] = relationship(lazy="joined")


# ---------------------------------------------------------------- venue


class Space(IdMixin, TimestampMixin, TenantMixin, Base):
    """Bookable spaces: Banquet Hall, Wedding Lawn (by time slot) and Guest Rooms (counted stock)."""

    __tablename__ = "spaces"
    __table_args__ = (UniqueConstraint("tenant_id", "name"),)

    name: Mapped[str] = mapped_column(String(80))
    kind: Mapped[str] = mapped_column(String(20))
    capacity: Mapped[int | None] = mapped_column(Integer)
    room_count: Mapped[int | None] = mapped_column(Integer)
    base_price: Mapped[Decimal | None] = mapped_column(Numeric(12, 2))
    is_active: Mapped[bool] = mapped_column(Boolean, default=True)


class Booking(IdMixin, TimestampMixin, TenantMixin, Base):
    """The customer's order. Phase 4 adds events, costs and payments under it.

    Phase 3 needs it for the client code: one code per booking, valid until the last
    event date plus the venue's grace period.
    """

    __tablename__ = "bookings"
    __table_args__ = (UniqueConstraint("tenant_id", "ref"),)

    ref: Mapped[str] = mapped_column(String(30))  # VV-2027-084
    title: Mapped[str] = mapped_column(String(160))  # "Sharma Family Wedding"
    customer_name: Mapped[str] = mapped_column(String(120))
    status: Mapped[str] = mapped_column(String(20), default="tentative")
    start_date: Mapped[date] = mapped_column(Date)
    end_date: Mapped[date] = mapped_column(Date)

    client_code: Mapped[str] = mapped_column(String(16), unique=True)  # VVC-7310
    client_code_expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    show_photos_to_client: Mapped[bool] = mapped_column(Boolean, default=True)
    show_payments_to_client: Mapped[bool] = mapped_column(Boolean, default=True)
    created_by_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True))

    # Phase 4
    hold_until: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))  # tentative: date released after this
    discount_amount: Mapped[Decimal] = mapped_column(Numeric(12, 2), default=Decimal(0), server_default="0")
    invoice_no: Mapped[str | None] = mapped_column(String(40))
    notes: Mapped[str | None] = mapped_column(Text)

    contacts: Mapped[list["BookingContact"]] = relationship(
        back_populates="booking", cascade="all, delete-orphan", lazy="selectin"
    )
    events: Mapped[list["BookingEvent"]] = relationship(  # noqa: F821
        cascade="all, delete-orphan", lazy="selectin", order_by="BookingEvent.starts_at"
    )
    rooms: Mapped[list["RoomBlock"]] = relationship(  # noqa: F821
        cascade="all, delete-orphan", lazy="selectin", order_by="RoomBlock.check_in"
    )


class BookingContact(IdMixin, TimestampMixin, TenantMixin, Base):
    """Family phone numbers allowed to use a booking's client code."""

    __tablename__ = "booking_contacts"
    __table_args__ = (UniqueConstraint("booking_id", "phone"),)

    booking_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("bookings.id", ondelete="CASCADE"))
    name: Mapped[str] = mapped_column(String(120))
    phone: Mapped[str] = mapped_column(String(20))
    is_primary: Mapped[bool] = mapped_column(Boolean, default=False)
    last_login_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))

    booking: Mapped[Booking] = relationship(back_populates="contacts")


# ---------------------------------------------------------------- auth (system tables, no RLS)


class OtpChallenge(IdMixin, Base):
    __tablename__ = "otp_challenges"

    purpose: Mapped[str] = mapped_column(String(30))
    channel: Mapped[str] = mapped_column(String(20))
    destination: Mapped[str] = mapped_column(String(160), index=True)
    code_hash: Mapped[str] = mapped_column(String(128))
    tenant_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True))
    subject_type: Mapped[str] = mapped_column(String(20))
    subject_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True))
    attempts: Mapped[int] = mapped_column(Integer, default=0)
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    consumed_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now(), index=True)


class Device(IdMixin, Base):
    """A phone bound to an account. Workers keep only one active device."""

    __tablename__ = "devices"
    __table_args__ = (UniqueConstraint("subject_type", "subject_id", "device_id"),)

    tenant_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), index=True)
    subject_type: Mapped[str] = mapped_column(String(20))
    subject_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True))
    device_id: Mapped[str] = mapped_column(String(120))
    platform: Mapped[str | None] = mapped_column(String(20))
    name: Mapped[str | None] = mapped_column(String(120))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())
    last_seen_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    revoked_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))


class RefreshSession(IdMixin, Base):
    """One login session. The refresh token rotates on every use."""

    __tablename__ = "refresh_sessions"

    tenant_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), index=True)
    subject_type: Mapped[str] = mapped_column(String(20))
    subject_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), index=True)
    device_id: Mapped[str | None] = mapped_column(String(120))
    contact_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True))  # client logins
    token_hash: Mapped[str] = mapped_column(String(128), unique=True)
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    revoked_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())
    last_used_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))


class AuditLog(IdMixin, Base):
    __tablename__ = "audit_log"

    tenant_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), index=True)
    actor_type: Mapped[str] = mapped_column(String(20))
    actor_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True))
    action: Mapped[str] = mapped_column(String(60))
    entity: Mapped[str | None] = mapped_column(String(40))
    entity_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True))
    data: Mapped[dict] = mapped_column(JsonB, default=dict)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now(), index=True)
