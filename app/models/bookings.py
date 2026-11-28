"""Phase 4: events inside a booking, space and room reservations, bill lines, payments, enquiries."""

import uuid
from datetime import date, datetime, time
from decimal import Decimal

from sqlalchemy import (
    Date,
    DateTime,
    ForeignKey,
    Index,
    Integer,
    Numeric,
    PrimaryKeyConstraint,
    String,
    Text,
    Time,
    UniqueConstraint,
    func,
)
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.models.base import Base, IdMixin, TenantMixin, TimestampMixin

Money = Numeric(12, 2)


class BookingEvent(IdMixin, TimestampMixin, TenantMixin, Base):
    """One function of a booking (Mehendi, Wedding, Reception...). Has its own date, time and spaces."""

    __tablename__ = "booking_events"

    booking_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("bookings.id", ondelete="CASCADE"), index=True)
    title: Mapped[str] = mapped_column(String(120))
    event_type: Mapped[str] = mapped_column(String(30), default="other")
    event_date: Mapped[date] = mapped_column(Date)
    start_time: Mapped[time] = mapped_column(Time)
    end_time: Mapped[time] = mapped_column(Time)
    # Venue-local times turned into real instants (end after midnight is handled).
    starts_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    ends_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    guests: Mapped[int | None] = mapped_column(Integer)
    notes: Mapped[str | None] = mapped_column(Text)
    sort_order: Mapped[int] = mapped_column(Integer, default=0)

    spaces: Mapped[list["EventSpace"]] = relationship(back_populates="event", cascade="all, delete-orphan", lazy="selectin")


class EventSpace(IdMixin, TenantMixin, Base):
    """A hall or lawn held for an event. Clash checks run on these rows."""

    __tablename__ = "event_spaces"
    __table_args__ = (
        UniqueConstraint("event_id", "space_id"),
        Index("ix_event_spaces_space_time", "space_id", "starts_at", "ends_at"),
    )

    event_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("booking_events.id", ondelete="CASCADE"))
    space_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("spaces.id", ondelete="RESTRICT"))
    starts_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    ends_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))

    event: Mapped[BookingEvent] = relationship(back_populates="spaces")


class RoomBlock(IdMixin, TimestampMixin, TenantMixin, Base):
    """Guest rooms are counted stock per night: N rooms from check-in to check-out (exclusive)."""

    __tablename__ = "room_blocks"
    __table_args__ = (Index("ix_room_blocks_space_dates", "space_id", "check_in", "check_out"),)

    booking_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("bookings.id", ondelete="CASCADE"), index=True)
    space_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("spaces.id", ondelete="RESTRICT"))
    check_in: Mapped[date] = mapped_column(Date)
    check_out: Mapped[date] = mapped_column(Date)
    rooms: Mapped[int] = mapped_column(Integer)
    notes: Mapped[str | None] = mapped_column(Text)


class LineItem(IdMixin, TimestampMixin, TenantMixin, Base):
    """One cost line of the bill. Optionally tied to an event."""

    __tablename__ = "line_items"

    booking_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("bookings.id", ondelete="CASCADE"), index=True)
    event_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("booking_events.id", ondelete="SET NULL"))
    category: Mapped[str] = mapped_column(String(30), default="other")
    description: Mapped[str] = mapped_column(String(200))
    quantity: Mapped[Decimal] = mapped_column(Numeric(12, 2), default=Decimal(1))
    unit: Mapped[str | None] = mapped_column(String(20))  # plate, night, room, day
    unit_price: Mapped[Decimal] = mapped_column(Money)
    tax_rate: Mapped[Decimal] = mapped_column(Numeric(5, 2), default=Decimal(0))  # % GST, 0 when GST is off
    sort_order: Mapped[int] = mapped_column(Integer, default=0)


class Payment(IdMixin, TimestampMixin, TenantMixin, Base):
    """Money received for a booking (or a refund). Never deleted: a wrong entry is voided with a reason."""

    __tablename__ = "payments"
    __table_args__ = (UniqueConstraint("tenant_id", "receipt_no"),)

    booking_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("bookings.id", ondelete="CASCADE"), index=True)
    kind: Mapped[str] = mapped_column(String(20), default="installment")  # advance | installment | final | refund
    amount: Mapped[Decimal] = mapped_column(Money)
    method: Mapped[str] = mapped_column(String(20))  # cash | upi | bank | cheque | other
    reference: Mapped[str | None] = mapped_column(String(80))
    paid_on: Mapped[date] = mapped_column(Date)
    note: Mapped[str | None] = mapped_column(Text)
    receipt_no: Mapped[str] = mapped_column(String(40))
    voided_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    void_reason: Mapped[str | None] = mapped_column(String(200))
    created_by_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True))


class DocCounter(TenantMixin, Base):
    """Running numbers per venue, document kind and financial year (VV/INV/2026-27/001)."""

    __tablename__ = "doc_counters"
    __table_args__ = (PrimaryKeyConstraint("tenant_id", "kind", "period"),)

    kind: Mapped[str] = mapped_column(String(20))
    period: Mapped[str] = mapped_column(String(10))
    last: Mapped[int] = mapped_column(Integer, default=0)


class Enquiry(IdMixin, TimestampMixin, TenantMixin, Base):
    """A lead from the website, WhatsApp, a phone call or a walk-in (screens 71-72)."""

    __tablename__ = "enquiries"

    source: Mapped[str] = mapped_column(String(20), default="website")  # website | whatsapp | phone | walk_in
    status: Mapped[str] = mapped_column(String(20), default="new")  # new | called | visit_planned | booked | lost
    name: Mapped[str] = mapped_column(String(120))
    phone: Mapped[str] = mapped_column(String(20), index=True)
    email: Mapped[str | None] = mapped_column(String(160))
    occasion: Mapped[str | None] = mapped_column(String(60))
    event_date: Mapped[date | None] = mapped_column(Date)
    guests: Mapped[int | None] = mapped_column(Integer)
    space_pref: Mapped[str | None] = mapped_column(String(120))
    message: Mapped[str | None] = mapped_column(Text)
    lost_reason: Mapped[str | None] = mapped_column(String(200))
    booking_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("bookings.id", ondelete="SET NULL"))
    source_ip: Mapped[str | None] = mapped_column(String(64))

    notes: Mapped[list["EnquiryNote"]] = relationship(cascade="all, delete-orphan", lazy="selectin", order_by="EnquiryNote.created_at")


class EnquiryNote(IdMixin, TenantMixin, Base):
    __tablename__ = "enquiry_notes"

    enquiry_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("enquiries.id", ondelete="CASCADE"), index=True)
    text: Mapped[str] = mapped_column(Text)
    author_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True))
    author_name: Mapped[str | None] = mapped_column(String(120))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())
