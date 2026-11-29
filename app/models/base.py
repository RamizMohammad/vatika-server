import uuid
from datetime import datetime

from sqlalchemy import DateTime, ForeignKey, MetaData, func
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import DeclarativeBase, Mapped, mapped_column

NAMING = {
    "ix": "ix_%(column_0_label)s",
    "uq": "uq_%(table_name)s_%(column_0_N_name)s",
    "ck": "ck_%(table_name)s_%(constraint_name)s",
    "fk": "fk_%(table_name)s_%(column_0_name)s_%(referred_table_name)s",
    "pk": "pk_%(table_name)s",
}


class Base(DeclarativeBase):
    metadata = MetaData(naming_convention=NAMING)


class IdMixin:
    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)


class TimestampMixin:
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), onupdate=func.now()
    )


class TenantMixin:
    """Rows that belong to one venue. These tables get row-level security (see migration 0001)."""

    tenant_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("tenants.id", ondelete="CASCADE"), index=True
    )


# Tables protected by row-level security on tenant_id. Keep in sync with the migration.
TENANT_TABLES = [
    "users", "workers", "departments", "spaces", "bookings", "booking_contacts",
    # Phase 4
    "booking_events", "event_spaces", "room_blocks", "line_items", "payments", "doc_counters", "enquiries", "enquiry_notes",
    # Phase 6
    "vendors", "vendor_bills", "money_entries",
    # Phase 7
    "tasks", "task_links", "task_updates", "task_photos", "schedule_items", "event_crew", "task_lists",
    # Phase 9
    "notifications", "dg_entries",
]
