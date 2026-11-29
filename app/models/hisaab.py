"""Phase 6 Hisaab: vendors, vendor bills and the day book of money in / out (outside booking payments)."""

import uuid
from datetime import date, datetime
from decimal import Decimal

from sqlalchemy import Boolean, Date, DateTime, ForeignKey, Index, Numeric, String, Text, UniqueConstraint
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column

from app.models.base import Base, IdMixin, TenantMixin, TimestampMixin

Money = Numeric(12, 2)


class Vendor(IdMixin, TimestampMixin, TenantMixin, Base):
    """Tent house, caterer, decorator ... someone the venue pays for work."""

    __tablename__ = "vendors"
    __table_args__ = (UniqueConstraint("tenant_id", "name"),)

    name: Mapped[str] = mapped_column(String(120))
    work: Mapped[str | None] = mapped_column(String(80))  # 'Tent & chairs'
    phone: Mapped[str | None] = mapped_column(String(20))
    notes: Mapped[str | None] = mapped_column(Text)
    is_active: Mapped[bool] = mapped_column(Boolean, default=True)


class VendorBill(IdMixin, TimestampMixin, TenantMixin, Base):
    """What a vendor charged. Payments settle the oldest bills first."""

    __tablename__ = "vendor_bills"
    __table_args__ = (Index("ix_vendor_bills_vendor_date", "vendor_id", "bill_date"),)

    vendor_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("vendors.id", ondelete="CASCADE"))
    booking_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("bookings.id", ondelete="SET NULL"))
    bill_date: Mapped[date] = mapped_column(Date)
    description: Mapped[str] = mapped_column(String(200))
    amount: Mapped[Decimal] = mapped_column(Money)
    photo_key: Mapped[str | None] = mapped_column(String(300))
    created_by_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True))
    voided_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    void_reason: Mapped[str | None] = mapped_column(String(200))


class MoneyEntry(IdMixin, TimestampMixin, TenantMixin, Base):
    """
    One line of the day book that is not a booking payment: diesel, electricity, vendor and staff
    payments, room rent, other money in. Never deleted; a wrong entry is voided with a reason.
    """

    __tablename__ = "money_entries"
    __table_args__ = (Index("ix_money_entries_date", "tenant_id", "entry_date"),)

    direction: Mapped[str] = mapped_column(String(4))  # in | out
    category: Mapped[str] = mapped_column(String(30))
    amount: Mapped[Decimal] = mapped_column(Money)
    method: Mapped[str] = mapped_column(String(20))  # cash | upi | bank | cheque | other
    reference: Mapped[str | None] = mapped_column(String(80))
    entry_date: Mapped[date] = mapped_column(Date)
    note: Mapped[str | None] = mapped_column(Text)
    booking_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("bookings.id", ondelete="SET NULL"))
    vendor_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("vendors.id", ondelete="SET NULL"), index=True)
    worker_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("workers.id", ondelete="SET NULL"), index=True)
    photo_key: Mapped[str | None] = mapped_column(String(300))
    created_by_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True))
    voided_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    void_reason: Mapped[str | None] = mapped_column(String(200))
