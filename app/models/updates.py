"""Phase 9: in-app updates (A10 for the venue team, C08 for the family) and the DG log (A58-A59)."""

import uuid
from datetime import date, datetime
from decimal import Decimal

from sqlalchemy import Date, DateTime, ForeignKey, Index, Numeric, String, Text
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column

from app.core.security import utcnow
from app.models.base import Base, IdMixin, TenantMixin, TimestampMixin
from app.models.tables import JsonB


class Notification(IdMixin, TenantMixin, Base):
    """
    One update line. audience 'admin' = the venue team (everyone allowed to see it; read state per person
    in read_by), 'client' = the family of [booking_id]. Worker alerts are worked out from task updates.
    """

    __tablename__ = "notifications"
    __table_args__ = (Index("ix_notifications_feed", "tenant_id", "audience", "created_at"),)

    audience: Mapped[str] = mapped_column(String(10))  # admin | client
    kind: Mapped[str] = mapped_column(String(30))  # payment | enquiry | task_stuck | dg_problem | photos | time_changed ...
    title: Mapped[str] = mapped_column(String(160))
    line: Mapped[str | None] = mapped_column(String(300))
    booking_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("bookings.id", ondelete="CASCADE"), index=True)
    ref_type: Mapped[str | None] = mapped_column(String(20))  # booking | task | enquiry | payment | event | dg
    ref_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True))
    perm: Mapped[str | None] = mapped_column(String(40))  # admin rows: only people with this permission see it
    read_by: Mapped[list] = mapped_column(JsonB, default=list)  # user ids (admin) or contact ids (client)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)


class DgEntry(IdMixin, TimestampMixin, TenantMixin, Base):
    """A58 DG and diesel log: test run, event run, diesel bought (also a Hisaab entry), problem."""

    __tablename__ = "dg_entries"
    __table_args__ = (Index("ix_dg_entries_date", "tenant_id", "entry_date"),)

    kind: Mapped[str] = mapped_column(String(10))  # test | event | diesel | problem
    entry_date: Mapped[date] = mapped_column(Date)
    meter_start: Mapped[Decimal | None] = mapped_column(Numeric(10, 1))
    meter_end: Mapped[Decimal | None] = mapped_column(Numeric(10, 1))
    hours: Mapped[Decimal | None] = mapped_column(Numeric(8, 2))
    litres: Mapped[Decimal | None] = mapped_column(Numeric(10, 2))
    amount: Mapped[Decimal | None] = mapped_column(Numeric(12, 2))
    result: Mapped[str | None] = mapped_column(String(10))  # ok | problem (test runs)
    booking_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("bookings.id", ondelete="SET NULL"))
    event_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("booking_events.id", ondelete="SET NULL"))
    money_entry_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("money_entries.id", ondelete="SET NULL"))
    note: Mapped[str | None] = mapped_column(Text)
    photo_key: Mapped[str | None] = mapped_column(String(300))
    by_name: Mapped[str | None] = mapped_column(String(120))
    created_by_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True))
    resolved_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
