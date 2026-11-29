"""Phase 7: tasks (with 'must finish first' links, updates and proof photos), event schedule and crew, ready-made task lists."""

import uuid
from datetime import datetime

from sqlalchemy import Boolean, DateTime, ForeignKey, Index, Integer, String, Text, UniqueConstraint
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column

from app.core.security import utcnow
from app.models.base import Base, IdMixin, TenantMixin, TimestampMixin
from app.models.tables import JsonB


class Task(IdMixin, TimestampMixin, TenantMixin, Base):
    """
    One piece of work. Usually tied to an event of a booking; without an event it is venue work
    (a department's regular work, with how often it repeats). Status: todo | doing | stuck | done.
    'Waiting' is not stored: a to-do task whose 'must finish first' tasks are not done is shown as waiting.
    """

    __tablename__ = "tasks"
    __table_args__ = (Index("ix_tasks_event", "event_id"), Index("ix_tasks_due", "tenant_id", "due_at"))

    booking_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("bookings.id", ondelete="CASCADE"))
    event_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("booking_events.id", ondelete="CASCADE"))
    department_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("departments.id", ondelete="SET NULL"), index=True)
    title: Mapped[str] = mapped_column(String(160))
    notes: Mapped[str | None] = mapped_column(Text)
    assignee_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("workers.id", ondelete="SET NULL"), index=True)
    helper_ids: Mapped[list] = mapped_column(JsonB, default=list)
    due_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    status: Mapped[str] = mapped_column(String(10), default="todo")
    stuck_reason: Mapped[str | None] = mapped_column(String(300))
    photo_required: Mapped[bool] = mapped_column(Boolean, default=False)
    family_visible: Mapped[bool] = mapped_column(Boolean, default=False)
    repeat: Mapped[str | None] = mapped_column(String(20))  # daily | weekly | before_event (venue work only)
    sort_order: Mapped[int] = mapped_column(Integer, default=0)
    started_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    done_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    created_by_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True))


class TaskLink(IdMixin, TenantMixin, Base):
    """[task_id] can start only after [before_id] is done (A34 task order)."""

    __tablename__ = "task_links"
    __table_args__ = (UniqueConstraint("task_id", "before_id"),)

    task_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("tasks.id", ondelete="CASCADE"), index=True)
    before_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("tasks.id", ondelete="CASCADE"), index=True)


class TaskUpdate(IdMixin, TenantMixin, Base):
    """A33 'Updates' timeline: created, started, stuck, done, reopened, note, photo."""

    __tablename__ = "task_updates"

    task_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("tasks.id", ondelete="CASCADE"), index=True)
    actor_type: Mapped[str] = mapped_column(String(10))  # admin | worker
    actor_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True))
    actor_name: Mapped[str | None] = mapped_column(String(120))
    kind: Mapped[str] = mapped_column(String(20))
    status: Mapped[str | None] = mapped_column(String(10))
    text: Mapped[str | None] = mapped_column(Text)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)


class TaskPhoto(IdMixin, TenantMixin, Base):
    """Proof photo for a task. Hidden photos never reach the family; with review on, only approved ones do."""

    __tablename__ = "task_photos"

    task_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("tasks.id", ondelete="CASCADE"), index=True)
    photo_key: Mapped[str] = mapped_column(String(300))
    taken_by_type: Mapped[str] = mapped_column(String(10))  # admin | worker
    taken_by_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True))
    taken_by_name: Mapped[str | None] = mapped_column(String(120))
    hidden: Mapped[bool] = mapped_column(Boolean, default=False)
    approved_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)


class ScheduleItem(IdMixin, TimestampMixin, TenantMixin, Base):
    """A29 run of the day for one event: '6:30 PM Baraat arrives at Gate 1'."""

    __tablename__ = "schedule_items"

    event_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("booking_events.id", ondelete="CASCADE"), index=True)
    at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    title: Mapped[str] = mapped_column(String(160))
    notes: Mapped[str | None] = mapped_column(Text)
    done: Mapped[bool] = mapped_column(Boolean, default=False)


class EventCrew(IdMixin, TenantMixin, Base):
    """A30 people on duty for an event, beyond those who already have its tasks."""

    __tablename__ = "event_crew"
    __table_args__ = (UniqueConstraint("event_id", "worker_id"),)

    event_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("booking_events.id", ondelete="CASCADE"), index=True)
    worker_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("workers.id", ondelete="CASCADE"))


class TaskList(IdMixin, TimestampMixin, TenantMixin, Base):
    """
    A35 ready-made list. items: [{title, department_id, offset_minutes (from event start, may be negative),
    photo_required, family_visible, after (index of an earlier item that must finish first)}]
    """

    __tablename__ = "task_lists"
    __table_args__ = (UniqueConstraint("tenant_id", "name"),)

    name: Mapped[str] = mapped_column(String(80))
    event_type: Mapped[str | None] = mapped_column(String(30))
    items: Mapped[list] = mapped_column(JsonB, default=list)
