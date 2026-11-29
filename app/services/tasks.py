"""Task views and sums (Phase 7). One place decides 'waiting', 'late' and readiness, for the app and later the worker app."""

import uuid
from collections import defaultdict
from datetime import datetime, timedelta

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.security import utcnow
from app.models import Booking, BookingEvent, Department, Space, Task, TaskLink, TaskPhoto, Tenant, Worker
from app.schemas.tasks import Counts, EventCard, TaskOut

TASK_RULE_DEFAULTS = {"photo_required_default": False, "family_photo_review": False, "notify_stuck": True, "late_after_minutes": 15}


def task_rules(t: Tenant) -> dict:
    s = dict(TASK_RULE_DEFAULTS)
    s.update({k: v for k, v in (t.settings or {}).items() if k in TASK_RULE_DEFAULTS})
    return s


async def blockers(session: AsyncSession, task_ids: list[uuid.UUID]) -> dict[uuid.UUID, list[Task]]:
    """task_id -> its 'must finish first' tasks."""
    if not task_ids:
        return {}
    links = list((await session.execute(select(TaskLink).where(TaskLink.task_id.in_(task_ids)))).scalars())
    before_ids = {l.before_id for l in links}
    before = {t.id: t for t in (await session.execute(select(Task).where(Task.id.in_(before_ids)))).scalars()} if before_ids else {}
    out: dict[uuid.UUID, list[Task]] = defaultdict(list)
    for l in links:
        if l.before_id in before:
            out[l.task_id].append(before[l.before_id])
    return out


def shown_status(t: Task, before: list[Task]) -> str:
    if t.status == "todo" and any(b.status != "done" for b in before):
        return "waiting"
    return t.status


def is_late(t: Task, rules: dict, now: datetime | None = None) -> bool:
    now = now or utcnow()
    return t.status != "done" and t.due_at is not None and t.due_at + timedelta(minutes=rules["late_after_minutes"]) < now


async def task_views(session: AsyncSession, tenant: Tenant, tasks: list[Task]) -> list[TaskOut]:
    if not tasks:
        return []
    rules = task_rules(tenant)
    ids = [t.id for t in tasks]
    blk = await blockers(session, ids)
    worker_ids = {t.assignee_id for t in tasks if t.assignee_id} | {uuid.UUID(str(h)) for t in tasks for h in (t.helper_ids or [])}
    workers = {w.id: w for w in (await session.execute(select(Worker).where(Worker.id.in_(worker_ids)))).unique().scalars()} if worker_ids else {}
    dept_ids = {t.department_id for t in tasks if t.department_id}
    depts = {d.id: d.name for d in (await session.execute(select(Department).where(Department.id.in_(dept_ids)))).scalars()} if dept_ids else {}
    ev_ids = {t.event_id for t in tasks if t.event_id}
    events = {e.id: e for e in (await session.execute(select(BookingEvent).where(BookingEvent.id.in_(ev_ids)))).scalars()} if ev_ids else {}
    b_ids = {t.booking_id for t in tasks if t.booking_id}
    bookings = {b.id: b.title for b in (await session.execute(select(Booking).where(Booking.id.in_(b_ids)))).scalars()} if b_ids else {}
    photo_counts: dict[uuid.UUID, int] = defaultdict(int)
    for p in (await session.execute(select(TaskPhoto.task_id).where(TaskPhoto.task_id.in_(ids)))).scalars():
        photo_counts[p] += 1
    now = utcnow()
    out = []
    for t in tasks:
        a = workers.get(t.assignee_id)
        before = blk.get(t.id, [])
        helpers = [uuid.UUID(str(h)) for h in (t.helper_ids or [])]
        out.append(TaskOut(
            id=t.id, title=t.title, notes=t.notes, booking_id=t.booking_id, booking_title=bookings.get(t.booking_id),
            event_id=t.event_id, event_title=events[t.event_id].title if t.event_id in events else None,
            department_id=t.department_id, department_name=depts.get(t.department_id),
            assignee_id=t.assignee_id, assignee_name=a.name if a else None, assignee_phone=a.phone if a else None,
            assignee_has_photo=bool(a and a.photo_key), helper_ids=helpers, helper_names=[workers[h].name for h in helpers if h in workers],
            due_at=t.due_at, status=t.status, shown_status=shown_status(t, before),
            waiting_for=[b.title for b in before if b.status != "done"], before_ids=[b.id for b in before], stuck_reason=t.stuck_reason if t.status == "stuck" else None,
            photo_required=t.photo_required, family_visible=t.family_visible, repeat=t.repeat,
            late=is_late(t, rules, now), photos=photo_counts[t.id], started_at=t.started_at, done_at=t.done_at,
        ))
    return out


def counts_of(views: list[TaskOut]) -> Counts:
    c = Counts()
    for v in views:
        setattr(c, v.shown_status, getattr(c, v.shown_status) + 1)
        c.total += 1
        c.late += 1 if v.late else 0
    c.ready = round(c.done * 100 / c.total) if c.total else 0
    return c


async def event_cards(session: AsyncSession, tenant: Tenant, events: list[tuple[BookingEvent, Booking]]) -> list[EventCard]:
    if not events:
        return []
    names = {s.id: s.name for s in (await session.execute(select(Space))).scalars()}
    ev_ids = [e.id for e, _ in events]
    tasks = list((await session.execute(select(Task).where(Task.event_id.in_(ev_ids)))).scalars())
    views = await task_views(session, tenant, tasks)
    by_event: dict[uuid.UUID, list[TaskOut]] = defaultdict(list)
    for v in views:
        by_event[v.event_id].append(v)
    return [
        EventCard(
            id=e.id, booking_id=b.id, booking_title=b.title, customer_name=b.customer_name, booking_status=b.status,
            title=e.title, event_type=e.event_type, starts_at=e.starts_at, ends_at=e.ends_at,
            spaces=[names[s.space_id] for s in e.spaces if s.space_id in names], guests=e.guests, counts=counts_of(by_event[e.id]),
        )
        for e, b in events
    ]


async def would_cycle(session: AsyncSession, task_id: uuid.UUID, before_id: uuid.UUID) -> bool:
    """Linking task <- before would loop if task is already (directly or not) before 'before'."""
    if task_id == before_id:
        return True
    seen, stack = set(), [before_id]
    while stack:
        cur = stack.pop()
        if cur == task_id:
            return True
        if cur in seen:
            continue
        seen.add(cur)
        stack += list((await session.execute(select(TaskLink.before_id).where(TaskLink.task_id == cur))).scalars())
    return False


# ---------------------------------------------------------------- ready-made lists

DEFAULT_LISTS = {
    "Wedding": ("wedding", [
        ("Tent and structure ready", "Lawn", -10 * 60, False, False, None),
        ("Stage ready", "Banquet Hall", -6 * 60, True, True, 0),
        ("Mandap flowers", "Flower Decoration", -4 * 60, True, True, 1),
        ("Lights on stage and mandap", "Light", -3 * 60, True, False, 2),
        ("DG checked and fuelled", "DG", -3 * 60, False, False, None),
        ("Entry gate flowers", "Flower Decoration", -3 * 60, True, True, None),
        ("Chairs and tables set", "Lawn", -3 * 60, False, False, 0),
        ("Washrooms clean and stocked", "Building", -2 * 60, False, False, None),
        ("Welcome drinks ready", "Catering", -60, False, False, None),
        ("Lights check before guests", "Light", -60, False, False, 3),
        ("Baraat path clear and lit", "Lawn", -45, False, False, None),
        ("Dinner counters open", "Catering", 60, True, True, None),
        ("Pheras area ready", "Flower Decoration", 3 * 60, True, True, 2),
        ("Clean-up after event", "Building", 7 * 60, False, False, None),
    ]),
    "Reception": ("reception", [
        ("Stage backdrop ready", "Banquet Hall", -5 * 60, True, True, None),
        ("Stage flowers", "Flower Decoration", -4 * 60, True, True, 0),
        ("Chandeliers and stage lights", "Light", -3 * 60, True, False, 0),
        ("DG checked and fuelled", "DG", -3 * 60, False, False, None),
        ("Tables and chairs set", "Banquet Hall", -3 * 60, False, False, None),
        ("Welcome drinks ready", "Catering", -60, False, False, None),
        ("Dinner counters open", "Catering", 60, True, True, None),
        ("Clean-up after event", "Building", 5 * 60, False, False, None),
    ]),
    "Mehendi": ("mehendi", [
        ("Seating with cushions", "Lawn", -4 * 60, False, False, None),
        ("Marigold and swing decor", "Flower Decoration", -3 * 60, True, True, 0),
        ("Fairy lights", "Light", -2 * 60, True, False, 1),
        ("Snacks and chaat counters", "Catering", 0, True, True, None),
        ("Clean-up after event", "Building", 4 * 60, False, False, None),
    ]),
    "Haldi": ("haldi", [
        ("Haldi seating and sheet on floor", "Lawn", -3 * 60, False, False, None),
        ("Yellow flower decor", "Flower Decoration", -2 * 60, True, True, 0),
        ("Water and towels ready", "Building", -60, False, False, None),
        ("Clean-up after haldi", "Building", 3 * 60, False, False, None),
    ]),
    "Birthday": ("birthday", [
        ("Balloon and theme decor", "Flower Decoration", -3 * 60, True, True, None),
        ("Cake table set", "Banquet Hall", -2 * 60, True, True, 0),
        ("Music and lights", "Light", -60, False, False, None),
        ("Snacks counter open", "Catering", 0, False, False, None),
        ("Clean-up after party", "Building", 4 * 60, False, False, None),
    ]),
}


def default_list_items(rows) -> list[dict]:
    return [
        {"title": t, "department": d, "offset_minutes": o, "photo_required": p, "family_visible": f, "after": a}
        for (t, d, o, p, f, a) in rows
    ]


# ---------------------------------------------------------------- changes (shared with the worker app)

def log(session: AsyncSession, task: Task, actor_type: str, actor_id: uuid.UUID | None, actor_name: str | None, kind: str,
        status: str | None = None, text: str | None = None) -> None:
    from app.models import TaskUpdate

    session.add(TaskUpdate(tenant_id=task.tenant_id, task_id=task.id, actor_type=actor_type, actor_id=actor_id,
                           actor_name=actor_name, kind=kind, status=status, text=text))


async def change_status(session: AsyncSession, task: Task, status: str, reason: str | None, *, actor_type: str,
                        actor_id: uuid.UUID | None, actor_name: str | None, strict: bool) -> None:
    """strict (worker app): a waiting task can't start and a photo task can't be done without a photo.
    The admin app may override both, and the override is written in the updates."""
    from app.core.errors import bad_request, conflict

    if status == task.status:
        return
    if status == "stuck" and not (reason or "").strip():
        raise bad_request("reason_needed", "Say why it is stuck.")
    before = (await blockers(session, [task.id])).get(task.id, [])
    if status in ("doing", "done") and any(b.status != "done" for b in before) and strict:
        raise conflict("task_waiting", "Finish the tasks before this one first.")
    if status == "done" and task.photo_required and strict:
        has = (await session.execute(select(TaskPhoto.id).where(TaskPhoto.task_id == task.id).limit(1))).scalar()
        if has is None:
            raise conflict("photo_needed", "Add a photo to finish this task.")
    now = utcnow()
    kind = {"doing": "started", "stuck": "stuck", "done": "done", "todo": "reopened"}[status]
    if status == "doing" and task.started_at is None:
        task.started_at = now
    if status == "done":
        task.done_at = now
    elif task.status == "done":
        task.done_at = None
    task.stuck_reason = reason.strip() if status == "stuck" and reason else None
    task.status = status
    log(session, task, actor_type, actor_id, actor_name, kind, status, reason.strip() if reason else None)
    if status == "stuck":
        from app.services import notify

        tenant = await session.get(Tenant, task.tenant_id)
        if tenant is not None:
            await notify.task_stuck(session, tenant, task, task.stuck_reason, actor_name)
