"""Phase 7: events, tasks, schedule, team, ready-made lists, who is busy (A27-A35, A52, A57, A62)."""

import uuid
from datetime import datetime
from typing import Literal

from pydantic import BaseModel, Field

TaskStatus = Literal["todo", "doing", "stuck", "done"]
Repeat = Literal["daily", "weekly", "before_event"]


class Counts(BaseModel):
    todo: int = 0
    doing: int = 0
    waiting: int = 0
    stuck: int = 0
    done: int = 0
    total: int = 0
    late: int = 0
    ready: int = 0  # percent done


class TaskOut(BaseModel):
    id: uuid.UUID
    title: str
    notes: str | None
    booking_id: uuid.UUID | None
    booking_title: str | None = None
    event_id: uuid.UUID | None
    event_title: str | None = None
    department_id: uuid.UUID | None
    department_name: str | None = None
    assignee_id: uuid.UUID | None
    assignee_name: str | None = None
    assignee_phone: str | None = None
    assignee_has_photo: bool = False
    helper_ids: list[uuid.UUID] = []
    helper_names: list[str] = []
    due_at: datetime | None
    status: str
    shown_status: str  # status, or 'waiting' when a 'must finish first' task is not done
    waiting_for: list[str] = []
    before_ids: list[uuid.UUID] = []  # must finish first (A34 order)
    stuck_reason: str | None
    photo_required: bool
    family_visible: bool
    repeat: str | None
    late: bool = False
    photos: int = 0
    started_at: datetime | None
    done_at: datetime | None


class TaskBrief(BaseModel):
    id: uuid.UUID
    title: str
    status: str
    shown_status: str


class PhotoOut(BaseModel):
    id: uuid.UUID
    taken_by_name: str | None
    hidden: bool
    approved: bool
    created_at: datetime


class UpdateOut(BaseModel):
    id: uuid.UUID
    actor_name: str | None
    kind: str
    status: str | None
    text: str | None
    created_at: datetime


class NewAssignee(BaseModel):
    """A person who is not in the worker list yet. Giving them a task adds them as a one-time worker."""

    name: str = Field(min_length=2, max_length=120)
    phone: str = Field(min_length=6, max_length=20)


class NewWorkerInvite(BaseModel):
    worker_id: uuid.UUID
    code: str
    created: bool  # False when the phone already belonged to a worker, who was reused
    whatsapp_url: str
    text: str


class TaskDetail(BaseModel):
    task: TaskOut
    before: list[TaskBrief]  # must finish first
    after: list[TaskBrief]  # waiting on this one
    photos: list[PhotoOut]
    updates: list[UpdateOut]
    # Set only on the answer that added a one-time worker (or found one by phone): send them the code.
    new_worker: NewWorkerInvite | None = None


class TaskIn(BaseModel):
    title: str = Field(min_length=2, max_length=160)
    notes: str | None = Field(default=None, max_length=1000)
    event_id: uuid.UUID | None = None
    department_id: uuid.UUID | None = None
    assignee_id: uuid.UUID | None = None
    new_assignee: NewAssignee | None = None  # instead of assignee_id: adds a one-time worker
    helper_ids: list[uuid.UUID] = Field(default_factory=list, max_length=10)
    due_at: datetime | None = None
    photo_required: bool | None = None  # None = the venue's task rule
    family_visible: bool = False
    repeat: Repeat | None = None
    before_ids: list[uuid.UUID] = Field(default_factory=list, max_length=10)


class TaskPatch(BaseModel):
    title: str | None = Field(default=None, min_length=2, max_length=160)
    notes: str | None = None
    department_id: uuid.UUID | None = None
    assignee_id: uuid.UUID | None = None
    new_assignee: NewAssignee | None = None
    helper_ids: list[uuid.UUID] | None = None
    due_at: datetime | None = None
    photo_required: bool | None = None
    family_visible: bool | None = None
    repeat: Repeat | None = None
    clear: list[Literal["department_id", "assignee_id", "due_at", "repeat", "notes"]] = []  # the app drops nulls, so clearing is said here


class StatusIn(BaseModel):
    status: TaskStatus
    reason: str | None = Field(default=None, max_length=300)


class NoteIn(BaseModel):
    text: str = Field(min_length=1, max_length=1000)


class LinkIn(BaseModel):
    before_id: uuid.UUID


# ---------------------------------------------------------------- events


class EventCard(BaseModel):
    id: uuid.UUID
    booking_id: uuid.UUID
    booking_title: str
    customer_name: str
    booking_status: str
    title: str
    event_type: str
    starts_at: datetime
    ends_at: datetime
    spaces: list[str]
    guests: int | None
    counts: Counts


class DeptProgress(BaseModel):
    department_id: uuid.UUID | None
    name: str
    done: int
    total: int


class PhotoRef(BaseModel):
    task_id: uuid.UUID
    photo_id: uuid.UUID
    task_title: str


class ScheduleIn(BaseModel):
    at: datetime
    title: str = Field(min_length=2, max_length=160)
    notes: str | None = None


class SchedulePatch(BaseModel):
    at: datetime | None = None
    title: str | None = Field(default=None, min_length=2, max_length=160)
    notes: str | None = None
    done: bool | None = None


class ScheduleOut(BaseModel):
    id: uuid.UUID
    at: datetime
    title: str
    notes: str | None
    done: bool


class EventOverview(BaseModel):
    event: EventCard
    needs: list[TaskOut]
    departments: list[DeptProgress]
    photos: list[PhotoRef]
    schedule: list[ScheduleOut]
    on_duty: int
    vendors: int


class TeamRow(BaseModel):
    worker_id: uuid.UUID
    name: str
    phone: str
    department: str | None
    job_title: str | None
    is_vendor: bool
    vendor_name: str | None
    has_photo: bool
    tasks_total: int
    tasks_done: int
    stuck: bool
    on_crew: bool  # added by hand (can be removed); others come from their tasks


class CrewIn(BaseModel):
    worker_ids: list[uuid.UUID] = Field(min_length=1, max_length=50)


# ---------------------------------------------------------------- lists and busy


class ListItem(BaseModel):
    title: str = Field(min_length=2, max_length=160)
    department: str | None = None  # department name, matched when the list is used
    offset_minutes: int = Field(default=0, ge=-7 * 24 * 60, le=24 * 60)
    photo_required: bool = False
    family_visible: bool = False
    after: int | None = None  # index of an earlier item that must finish first


class TaskListIn(BaseModel):
    name: str = Field(min_length=2, max_length=80)
    event_type: str | None = None
    items: list[ListItem] = Field(default_factory=list, max_length=120)


class TaskListOut(BaseModel):
    id: uuid.UUID
    name: str
    event_type: str | None
    items: list[ListItem]


class ApplyListIn(BaseModel):
    list_id: uuid.UUID


class TaskRules(BaseModel):
    photo_required_default: bool = False  # new tasks need a photo to finish
    family_photo_review: bool = False  # photos for the family wait for approval
    notify_stuck: bool = True
    late_after_minutes: int = Field(default=15, ge=0, le=720)


class BusyRow(BaseModel):
    worker_id: uuid.UUID
    name: str
    department: str | None
    has_photo: bool
    tasks: int
    open: int
    doing: int
    load: Literal["free", "light", "normal", "heavy", "over"]


class BusyOut(BaseModel):
    on_duty: int
    free: int
    rows: list[BusyRow]
