"""Phase 8 worker app: home, my work (today / tomorrow), task, start / done, I am stuck, proof photos, alerts (W06-W12)."""

import uuid
from datetime import date, datetime, time, timedelta
from typing import Literal
from zoneinfo import ZoneInfo

from fastapi import APIRouter, Depends, File, Query, Response, UploadFile
from pydantic import BaseModel, Field
from sqlalchemy import or_, select

from app.api.deps import Ctx, worker_ctx
from app.core.errors import bad_request, not_found
from app.core.security import utcnow
from app.core.storage import clean_photo, get_storage
from app.models import Booking, BookingEvent, Department, Space, Task, TaskPhoto, TaskUpdate, User, Worker
from app.schemas.tasks import TaskBrief, TaskOut
from app.services import audit, notify, tasks as svc

router = APIRouter(prefix="/worker", tags=["worker: work"])

PHOTO_PX = 1600

STUCK_PROBLEMS = {
    "material": "Material not here",
    "people": "Need more people",
    "broken": "Something broken",
    "place": "Place not ready",
    "other": "Other",
}


class Contact(BaseModel):
    name: str
    phone: str | None
    role: str  # head | manager | owner


class WorkerEvent(BaseModel):
    id: uuid.UUID
    title: str
    booking_title: str
    starts_at: datetime
    spaces: list[str]


class WorkerTask(BaseModel):
    task: TaskOut
    places: list[str] = []  # the event's spaces


class WorkerHome(BaseModel):
    next: WorkerTask | None
    todo: int
    done: int
    events: list[WorkerEvent]
    manager: Contact | None


class WorkerPhotoOut(BaseModel):
    id: uuid.UUID
    mine: bool
    from_manager: bool
    created_at: datetime


class WorkerTaskDetail(BaseModel):
    task: TaskOut
    places: list[str]
    before: list[TaskBrief]
    photos: list[WorkerPhotoOut]
    manager_notes: list[str]
    next: WorkerTask | None = None  # after done (W10 'Next: …')


class WorkerStatusIn(BaseModel):
    status: Literal["doing", "done"]


class StuckIn(BaseModel):
    problem: Literal["material", "people", "broken", "place", "other"]
    text: str | None = Field(default=None, max_length=300)


class StuckOut(BaseModel):
    detail: WorkerTaskDetail
    manager: Contact | None


class AlertOut(BaseModel):
    id: uuid.UUID
    kind: str  # new_task | changed | reopened | note | photo_ok
    task_id: uuid.UUID
    task_title: str
    text: str | None
    created_at: datetime


# ---------------------------------------------------------------- helpers


def _zone(ctx: Ctx) -> ZoneInfo:
    return ZoneInfo(ctx.tenant.timezone)


def _window(ctx: Ctx, d: date) -> tuple[datetime, datetime]:
    start = datetime.combine(d, time.min, tzinfo=_zone(ctx))
    return start, start + timedelta(days=1)


def _mine(ctx: Ctx):
    wid = ctx.worker.id
    return or_(Task.assignee_id == wid, Task.helper_ids.contains([str(wid)]))


async def manager_of(ctx: Ctx) -> Contact | None:
    """Who the worker calls: the department head (if not themself), else a manager, else the owner."""
    w = ctx.worker
    if w.department_id:
        d = await ctx.session.get(Department, w.department_id)
        if d and d.head_worker_id and d.head_worker_id != w.id:
            head = await ctx.session.get(Worker, d.head_worker_id)
            if head and head.status != "disabled":
                return Contact(name=head.name, phone=head.phone, role="head")
    for role in ("manager", "owner"):
        u = (await ctx.session.execute(select(User).where(User.role == role, User.status == "active").order_by(User.created_at).limit(1))).scalar()
        if u:
            return Contact(name=u.display_name or u.name, phone=u.phone, role=role)
    return None


async def _places(ctx: Ctx, event_ids: set) -> dict[uuid.UUID, list[str]]:
    if not event_ids:
        return {}
    names = {s.id: s.name for s in (await ctx.session.execute(select(Space))).scalars()}
    evs = (await ctx.session.execute(select(BookingEvent).where(BookingEvent.id.in_(event_ids)))).scalars()
    return {e.id: [names[s.space_id] for s in e.spaces if s.space_id in names] for e in evs}


async def _wrap(ctx: Ctx, tasks: list[Task]) -> list[WorkerTask]:
    views = await svc.task_views(ctx.session, ctx.tenant, tasks)
    places = await _places(ctx, {t.event_id for t in tasks if t.event_id})
    return [WorkerTask(task=v, places=places.get(v.event_id, [])) for v in views]


async def _get(ctx: Ctx, task_id: uuid.UUID) -> Task:
    t = (await ctx.session.execute(select(Task).where(Task.id == task_id, _mine(ctx)))).scalar()
    if t is None:
        raise not_found("task_not_found", "This work is not yours or was removed.")
    return t


async def _next(ctx: Ctx, exclude: uuid.UUID | None = None) -> WorkerTask | None:
    """The next open task: doing first, then the earliest due today or later (or with no time)."""
    start, _ = _window(ctx, datetime.now(_zone(ctx)).date())
    q = select(Task).where(_mine(ctx), Task.status.in_(("todo", "doing", "stuck")), or_(Task.due_at.is_(None), Task.due_at >= start - timedelta(days=1)))
    rows = [t for t in (await ctx.session.execute(q)).scalars() if t.id != exclude]
    if not rows:
        return None
    wrapped = await _wrap(ctx, rows)
    far = datetime.max.replace(tzinfo=_zone(ctx))
    order = {"doing": 0, "todo": 1, "stuck": 2, "waiting": 3}
    wrapped.sort(key=lambda w: (order.get(w.task.shown_status, 4), w.task.due_at or far))
    return wrapped[0]


async def _detail(ctx: Ctx, t: Task, with_next: bool = False) -> WorkerTaskDetail:
    s = ctx.session
    wt = (await _wrap(ctx, [t]))[0]
    blk = (await svc.blockers(s, [t.id])).get(t.id, [])
    photos = list((await s.execute(select(TaskPhoto).where(TaskPhoto.task_id == t.id, TaskPhoto.hidden.is_(False)).order_by(TaskPhoto.created_at))).scalars())
    notes = list((await s.execute(
        select(TaskUpdate.text).where(TaskUpdate.task_id == t.id, TaskUpdate.kind == "note", TaskUpdate.actor_type == "admin").order_by(TaskUpdate.created_at)
    )).scalars())
    return WorkerTaskDetail(
        task=wt.task, places=wt.places,
        before=[TaskBrief(id=b.id, title=b.title, status=b.status, shown_status=svc.shown_status(b, [])) for b in blk],
        photos=[WorkerPhotoOut(id=p.id, mine=p.taken_by_type == "worker" and p.taken_by_id == ctx.worker.id, from_manager=p.taken_by_type == "admin", created_at=p.created_at) for p in photos],
        manager_notes=[n for n in notes if n],
        next=await _next(ctx, exclude=t.id) if with_next else None,
    )


# ---------------------------------------------------------------- routes


@router.get("/home", response_model=WorkerHome)
async def home(ctx: Ctx = Depends(worker_ctx)):
    today = datetime.now(_zone(ctx)).date()
    start, end = _window(ctx, today)
    todays = list((await ctx.session.execute(select(Task).where(_mine(ctx), Task.due_at >= start, Task.due_at < end))).scalars())
    ev_ids = {t.event_id for t in todays if t.event_id}
    events = []
    if ev_ids:
        rows = (await ctx.session.execute(
            select(BookingEvent, Booking).join(Booking, Booking.id == BookingEvent.booking_id).where(BookingEvent.id.in_(ev_ids)).order_by(BookingEvent.starts_at)
        )).all()
        places = await _places(ctx, ev_ids)
        events = [WorkerEvent(id=e.id, title=e.title, booking_title=b.title, starts_at=e.starts_at, spaces=places.get(e.id, [])) for e, b in rows]
    return WorkerHome(
        next=await _next(ctx), todo=sum(1 for t in todays if t.status != "done"), done=sum(1 for t in todays if t.status == "done"),
        events=events, manager=await manager_of(ctx),
    )


@router.get("/tasks", response_model=list[WorkerTask])
async def my_tasks(day: Literal["today", "tomorrow"] = Query(default="today"), ctx: Ctx = Depends(worker_ctx)):
    d = datetime.now(_zone(ctx)).date() + timedelta(days=1 if day == "tomorrow" else 0)
    start, end = _window(ctx, d)
    q = select(Task).where(_mine(ctx))
    if day == "today":
        # Today's work, plus open work from before that is still not done, plus open work with no time.
        q = q.where(or_(
            (Task.due_at >= start) & (Task.due_at < end),
            (Task.due_at < start) & (Task.status != "done"),
            Task.due_at.is_(None) & (Task.status != "done"),
        ))
    else:
        q = q.where(Task.due_at >= start, Task.due_at < end)
    rows = list((await ctx.session.execute(q.order_by(Task.due_at.asc().nulls_last(), Task.sort_order))).scalars())
    wrapped = await _wrap(ctx, rows)
    wrapped.sort(key=lambda w: (w.task.status == "done", w.task.due_at is None, w.task.due_at or start))
    return wrapped


@router.get("/tasks/{task_id}", response_model=WorkerTaskDetail)
async def task(task_id: uuid.UUID, ctx: Ctx = Depends(worker_ctx)):
    return await _detail(ctx, await _get(ctx, task_id))


@router.post("/tasks/{task_id}/status", response_model=WorkerTaskDetail)
async def set_status(task_id: uuid.UUID, body: WorkerStatusIn, ctx: Ctx = Depends(worker_ctx)):
    t = await _get(ctx, task_id)
    w = ctx.worker
    await svc.change_status(ctx.session, t, body.status, None, actor_type="worker", actor_id=w.id, actor_name=w.name, strict=True)
    await ctx.session.flush()
    return await _detail(ctx, t, with_next=body.status == "done")


@router.post("/tasks/{task_id}/stuck", response_model=StuckOut)
async def stuck(task_id: uuid.UUID, body: StuckIn, ctx: Ctx = Depends(worker_ctx)):
    t = await _get(ctx, task_id)
    if t.status == "done":
        raise bad_request("task_done", "This work is already done.")
    w = ctx.worker
    reason = STUCK_PROBLEMS[body.problem] + (f": {body.text.strip()}" if body.text and body.text.strip() else "")
    await svc.change_status(ctx.session, t, "stuck", reason, actor_type="worker", actor_id=w.id, actor_name=w.name, strict=True)
    audit.record(ctx.session, actor_type="worker", actor_id=w.id, action="task.stuck", tenant_id=ctx.tenant_id, entity="task", entity_id=t.id, data={"problem": body.problem})
    await ctx.session.flush()
    return StuckOut(detail=await _detail(ctx, t), manager=await manager_of(ctx))


@router.post("/tasks/{task_id}/photos", response_model=WorkerTaskDetail)
async def add_photo(task_id: uuid.UUID, file: UploadFile = File(...), ctx: Ctx = Depends(worker_ctx)):
    t = await _get(ctx, task_id)
    w = ctx.worker
    review = svc.task_rules(ctx.tenant)["family_photo_review"]
    pid = uuid.uuid4()
    key = await get_storage().aput(f"tenants/{ctx.tenant_id}/tasks/{t.id}/{pid}.jpg", clean_photo(await file.read(), PHOTO_PX))
    ctx.session.add(TaskPhoto(id=pid, tenant_id=ctx.tenant_id, task_id=t.id, photo_key=key, taken_by_type="worker", taken_by_id=w.id,
                              taken_by_name=w.name, approved_at=None if review else utcnow()))
    svc.log(ctx.session, t, "worker", w.id, w.name, "photo")
    if not review:
        await notify.photos_ready(ctx.session, t)
    await ctx.session.flush()
    return await _detail(ctx, t)


@router.get("/tasks/{task_id}/photos/{photo_id}")
async def photo(task_id: uuid.UUID, photo_id: uuid.UUID, ctx: Ctx = Depends(worker_ctx)):
    t = await _get(ctx, task_id)
    p = await ctx.session.get(TaskPhoto, photo_id)
    if p is None or p.task_id != t.id or p.hidden:
        raise not_found("photo_not_found", "Photo not found.")
    data = await get_storage().aget(p.photo_key)
    if data is None:
        raise not_found("no_photo", "No photo yet.")
    return Response(content=data, media_type="image/jpeg", headers={"Cache-Control": "private, no-store"})


@router.delete("/tasks/{task_id}/photos/{photo_id}", response_model=WorkerTaskDetail)
async def delete_photo(task_id: uuid.UUID, photo_id: uuid.UUID, ctx: Ctx = Depends(worker_ctx)):
    """Retake: a worker can remove their own photo while the task is not done."""
    t = await _get(ctx, task_id)
    p = await ctx.session.get(TaskPhoto, photo_id)
    if p is None or p.task_id != t.id or p.taken_by_type != "worker" or p.taken_by_id != ctx.worker.id:
        raise not_found("photo_not_found", "Photo not found.")
    if t.status == "done":
        raise bad_request("task_done", "This work is already done.")
    await get_storage().adelete(p.photo_key)
    await ctx.session.delete(p)
    await ctx.session.flush()
    return await _detail(ctx, t)


@router.get("/alerts", response_model=list[AlertOut])
async def alerts(ctx: Ctx = Depends(worker_ctx)):
    """W12: what the venue did on my work in the last 7 days (new task, changes, reopened, notes, photo approved)."""
    since = utcnow() - timedelta(days=7)
    mine = {t.id: t for t in (await ctx.session.execute(select(Task).where(_mine(ctx)))).scalars()}
    if not mine:
        return []
    rows = (await ctx.session.execute(
        select(TaskUpdate).where(TaskUpdate.task_id.in_(list(mine)), TaskUpdate.actor_type == "admin", TaskUpdate.created_at >= since)
        .order_by(TaskUpdate.created_at.desc()).limit(60)
    )).scalars()
    kinds = {"created": "new_task", "assigned": "new_task", "reopened": "reopened", "note": "note", "changed": "changed"}
    out = []
    for u in rows:
        if u.kind not in kinds:
            continue
        if u.kind == "assigned" and u.text != ctx.worker.name:
            continue
        out.append(AlertOut(id=u.id, kind=kinds[u.kind], task_id=u.task_id, task_title=mine[u.task_id].title, text=u.text if u.kind in ("note", "changed") else None, created_at=u.created_at))
    photos = (await ctx.session.execute(
        select(TaskPhoto).where(TaskPhoto.task_id.in_(list(mine)), TaskPhoto.taken_by_type == "worker", TaskPhoto.taken_by_id == ctx.worker.id,
                                TaskPhoto.approved_at >= since, TaskPhoto.approved_at > TaskPhoto.created_at + timedelta(seconds=5))
    )).scalars()
    out += [AlertOut(id=p.id, kind="photo_ok", task_id=p.task_id, task_title=mine[p.task_id].title, text=None, created_at=p.approved_at) for p in photos]
    out.sort(key=lambda a: a.created_at, reverse=True)
    return out[:60]
