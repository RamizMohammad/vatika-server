"""Phase 7 tasks: board lists, create / edit, status, notes, order, photos, ready-made lists, who is busy, task rules
(A31-A35, A52, A57, A62). Event screens are in admin_events."""

import uuid
from datetime import date, datetime, time, timedelta
from zoneinfo import ZoneInfo

from fastapi import APIRouter, Depends, File, Query, Response, UploadFile
from pydantic import BaseModel
from sqlalchemy import delete, or_, select
from sqlalchemy.orm.attributes import flag_modified

from app.api.deps import Ctx, admin_ctx, worker_is_expired
from app.core.db import system_mode
from app.core.errors import bad_request, conflict, not_found
from app.core.permissions import Perm
from app.core.storage import clean_photo, get_storage
from app.core.text import normalize_phone
from app.models import BookingEvent, Department, Task, TaskLink, TaskList, TaskPhoto, TaskUpdate, Worker
from app.schemas.tasks import (
    BusyOut,
    BusyRow,
    LinkIn,
    ListItem,
    NewAssignee,
    NewWorkerInvite,
    NoteIn,
    PhotoOut,
    StatusIn,
    TaskBrief,
    TaskDetail,
    TaskIn,
    TaskListIn,
    TaskListOut,
    TaskOut,
    TaskPatch,
    TaskRules,
    UpdateOut,
)
from app.services import audit, inapp
from app.services import tasks as svc
from app.services.codes import end_of_day, new_worker_code

router = APIRouter(prefix="/admin", tags=["admin: tasks"])

PHOTO_PX = 1600


def actor(ctx: Ctx) -> str | None:
    return (ctx.user.display_name or ctx.user.name) if ctx.user else None


def day_window(ctx: Ctx, day: date) -> tuple[datetime, datetime]:
    zone = ZoneInfo(ctx.tenant.timezone)
    start = datetime.combine(day, time.min, tzinfo=zone)
    return start, start + timedelta(days=1)


def today(ctx: Ctx) -> date:
    return datetime.now(ZoneInfo(ctx.tenant.timezone)).date()


async def get_task(ctx: Ctx, task_id: uuid.UUID) -> Task:
    t = await ctx.session.get(Task, task_id)
    if t is None:
        raise not_found("task_not_found", "Task not found.")
    return t


async def _check(ctx: Ctx, department_id=None, worker_ids=(), event_id=None) -> BookingEvent | None:
    if department_id and await ctx.session.get(Department, department_id) is None:
        raise not_found("department_not_found", "Department not found.")
    for wid in worker_ids:
        if wid and await ctx.session.get(Worker, wid) is None:
            raise not_found("worker_not_found", "Worker not found.")
    if event_id:
        ev = await ctx.session.get(BookingEvent, event_id)
        if ev is None:
            raise not_found("event_not_found", "Event not found.")
        return ev
    return None


async def _one_time_assignee(ctx: Ctx, person: NewAssignee, ev: BookingEvent | None, due_at: datetime | None) -> tuple[Worker, NewWorkerInvite]:
    """'Not in the list': find the worker by phone, or add them as a one-time worker.

    The code ends with the event's booking, else at the end of the due day, else at the end of today.
    Adding someone needs the workers permission as well as the tasks one.
    """
    from app.api.routes.admin_workers import invite_for

    phone = normalize_phone(person.phone)
    w = (await ctx.session.execute(select(Worker).where(Worker.phone == phone))).unique().scalar_one_or_none()
    created = False
    if w is not None and w.status == "disabled":
        raise conflict("worker_turned_off", "A worker with this phone number is turned off. Turn them on in People first.")
    if w is not None and worker_is_expired(w):
        # An old one-time code for this phone: extend it for this work.
        ctx.require(Perm.workers_manage)
        w.valid_until = await _task_validity(ctx, ev, due_at)
    elif w is None:
        ctx.require(Perm.workers_manage)
        async with system_mode(ctx.session, ctx.tenant_id):
            code = await new_worker_code(ctx.session, ctx.tenant.code_prefix)
        w = Worker(
            tenant_id=ctx.tenant_id, code=code, phone=phone, name=person.name.strip(), employment_type="one_time",
            booking_id=ev.booking_id if ev else None, valid_until=await _task_validity(ctx, ev, due_at),
            status="invited", created_by_id=ctx.id,
        )
        ctx.session.add(w)
        await ctx.session.flush()
        await ctx.session.refresh(w)
        created = True
        audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="worker.create", tenant_id=ctx.tenant_id,
                     entity="worker", entity_id=w.id, data={"from": "task_assign"})
    invite = invite_for(w, ctx)
    return w, NewWorkerInvite(worker_id=w.id, code=w.code, created=created, whatsapp_url=invite.whatsapp_url or "", text=invite.message)


async def _task_validity(ctx: Ctx, ev: BookingEvent | None, due_at: datetime | None) -> datetime:
    from app.api.routes.admin_workers import _validity

    if ev and ev.booking_id:
        return await _validity(ctx, ev.booking_id, None)
    tz = ZoneInfo(ctx.tenant.timezone)
    day = max(due_at.astimezone(tz).date(), datetime.now(tz).date()) if due_at else datetime.now(tz).date()
    return end_of_day(day, ctx.tenant.timezone)


async def view(ctx: Ctx, t: Task) -> TaskOut:
    return (await svc.task_views(ctx.session, ctx.tenant, [t]))[0]


async def detail(ctx: Ctx, t: Task) -> TaskDetail:
    s = ctx.session
    before_ids = list((await s.execute(select(TaskLink.before_id).where(TaskLink.task_id == t.id))).scalars())
    after_ids = list((await s.execute(select(TaskLink.task_id).where(TaskLink.before_id == t.id))).scalars())
    linked = list((await s.execute(select(Task).where(Task.id.in_(before_ids + after_ids)))).scalars()) if before_ids or after_ids else []
    views = {v.id: v for v in await svc.task_views(s, ctx.tenant, linked)}
    brief = lambda i: TaskBrief(id=i, title=views[i].title, status=views[i].status, shown_status=views[i].shown_status)  # noqa: E731
    photos = (await s.execute(select(TaskPhoto).where(TaskPhoto.task_id == t.id).order_by(TaskPhoto.created_at.desc()))).scalars()
    updates = (await s.execute(select(TaskUpdate).where(TaskUpdate.task_id == t.id).order_by(TaskUpdate.created_at.desc()).limit(100))).scalars()
    return TaskDetail(
        task=await view(ctx, t),
        before=[brief(i) for i in before_ids if i in views],
        after=[brief(i) for i in after_ids if i in views],
        photos=[PhotoOut(id=p.id, taken_by_name=p.taken_by_name, hidden=p.hidden, approved=p.approved_at is not None, created_at=p.created_at) for p in photos],
        updates=[UpdateOut(id=u.id, actor_name=u.actor_name, kind=u.kind, status=u.status, text=u.text, created_at=u.created_at) for u in updates],
    )


# ---------------------------------------------------------------- lists (board, department tabs)


@router.get("/tasks", response_model=list[TaskOut])
async def list_tasks(
    event_id: uuid.UUID | None = None,
    department_id: uuid.UUID | None = None,
    worker_id: uuid.UUID | None = None,
    day: date | None = None,
    scope: str | None = Query(default=None, pattern="^(today|regular|open)$"),
    ctx: Ctx = Depends(admin_ctx(Perm.bookings_view)),
):
    """A31 board (event_id), A57 department tabs (department_id + scope today | regular), a worker's tasks (worker_id)."""
    q = select(Task)
    if event_id:
        q = q.where(Task.event_id == event_id)
    if department_id:
        q = q.where(Task.department_id == department_id)
    if worker_id:
        q = q.where(or_(Task.assignee_id == worker_id, Task.helper_ids.contains([str(worker_id)])))
    if scope == "regular":
        q = q.where(Task.event_id.is_(None), Task.repeat.is_not(None))
    elif scope == "open":
        q = q.where(Task.status != "done")
    if scope == "today" or day:
        start, end = day_window(ctx, day or today(ctx))
        q = q.where(Task.due_at >= start, Task.due_at < end)
    rows = list((await ctx.session.execute(q.order_by(Task.due_at.asc().nulls_last(), Task.sort_order, Task.created_at).limit(500))).scalars())
    return await svc.task_views(ctx.session, ctx.tenant, rows)


@router.post("/tasks", response_model=TaskDetail, status_code=201)
async def create_task(body: TaskIn, ctx: Ctx = Depends(admin_ctx(Perm.tasks_manage))):
    ev = await _check(ctx, body.department_id, [body.assignee_id, *body.helper_ids], body.event_id)
    invite = None
    if body.new_assignee:
        w, invite = await _one_time_assignee(ctx, body.new_assignee, ev, body.due_at)
        body.assignee_id = w.id
    rules = svc.task_rules(ctx.tenant)
    t = Task(
        tenant_id=ctx.tenant_id, booking_id=ev.booking_id if ev else None, event_id=body.event_id, department_id=body.department_id,
        title=body.title.strip(), notes=body.notes, assignee_id=body.assignee_id,
        helper_ids=[str(h) for h in dict.fromkeys(body.helper_ids) if h != body.assignee_id],
        due_at=body.due_at, status="todo",
        photo_required=rules["photo_required_default"] if body.photo_required is None else body.photo_required,
        family_visible=body.family_visible and ev is not None, repeat=None if ev else body.repeat, created_by_id=ctx.id,
    )
    ctx.session.add(t)
    await ctx.session.flush()
    for b in dict.fromkeys(body.before_ids):
        await get_task(ctx, b)
        ctx.session.add(TaskLink(tenant_id=ctx.tenant_id, task_id=t.id, before_id=b))
    svc.log(ctx.session, t, "admin", ctx.id, actor(ctx), "created", "todo")
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="task.create", tenant_id=ctx.tenant_id, entity="task", entity_id=t.id)
    await ctx.session.flush()
    out = await detail(ctx, t)
    out.new_worker = invite
    return out


@router.get("/tasks/{task_id}", response_model=TaskDetail)
async def task_detail(task_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.bookings_view))):
    return await detail(ctx, await get_task(ctx, task_id))


@router.patch("/tasks/{task_id}", response_model=TaskDetail)
async def edit_task(task_id: uuid.UUID, body: TaskPatch, ctx: Ctx = Depends(admin_ctx(Perm.tasks_manage))):
    t = await get_task(ctx, task_id)
    data = body.model_dump(exclude_unset=True, exclude={"clear", "new_assignee"})
    await _check(ctx, data.get("department_id"), [data.get("assignee_id"), *(data.get("helper_ids") or [])])
    invite = None
    if body.new_assignee:
        ev = await ctx.session.get(BookingEvent, t.event_id) if t.event_id else None
        w, invite = await _one_time_assignee(ctx, body.new_assignee, ev, data.get("due_at") or t.due_at)
        data["assignee_id"] = w.id
    for k, v in data.items():
        if v is None:
            continue
        if k == "helper_ids":
            v = [str(h) for h in dict.fromkeys(v)]
        if k == "title":
            v = v.strip()
        if k == "repeat" and t.event_id:
            continue
        if k == "family_visible" and not t.event_id:
            continue
        setattr(t, k, v)
    for k in body.clear:
        setattr(t, k, None)
    if t.assignee_id and str(t.assignee_id) in (t.helper_ids or []):
        t.helper_ids = [h for h in t.helper_ids if h != str(t.assignee_id)]
    if ("due_at" in data and data["due_at"] is not None) or "due_at" in body.clear:
        svc.log(ctx.session, t, "admin", ctx.id, actor(ctx), "changed", text=t.due_at.isoformat() if t.due_at else None)
    if "assignee_id" in data or "assignee_id" in body.clear:
        name = (await ctx.session.get(Worker, t.assignee_id)).name if t.assignee_id else None
        svc.log(ctx.session, t, "admin", ctx.id, actor(ctx), "assigned", text=name)
    out = await detail(ctx, t)
    out.new_worker = invite
    return out


@router.delete("/tasks/{task_id}", status_code=204)
async def delete_task(task_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.tasks_manage))):
    t = await get_task(ctx, task_id)
    for p in (await ctx.session.execute(select(TaskPhoto).where(TaskPhoto.task_id == t.id))).scalars():
        await get_storage().adelete(p.photo_key)
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="task.delete", tenant_id=ctx.tenant_id, entity="task", entity_id=t.id, data={"title": t.title})
    await ctx.session.delete(t)
    return Response(status_code=204)


@router.post("/tasks/{task_id}/status", response_model=TaskDetail)
async def task_status(task_id: uuid.UUID, body: StatusIn, ctx: Ctx = Depends(admin_ctx(Perm.tasks_manage))):
    t = await get_task(ctx, task_id)
    await svc.change_status(ctx.session, t, body.status, body.reason, actor_type="admin", actor_id=ctx.id, actor_name=actor(ctx), strict=False)
    return await detail(ctx, t)


@router.post("/tasks/{task_id}/notes", response_model=TaskDetail)
async def task_note(task_id: uuid.UUID, body: NoteIn, ctx: Ctx = Depends(admin_ctx(Perm.bookings_view))):
    t = await get_task(ctx, task_id)
    svc.log(ctx.session, t, "admin", ctx.id, actor(ctx), "note", text=body.text.strip())
    return await detail(ctx, t)


# ---------------------------------------------------------------- order (A34)


@router.post("/tasks/{task_id}/links", response_model=TaskDetail)
async def add_link(task_id: uuid.UUID, body: LinkIn, ctx: Ctx = Depends(admin_ctx(Perm.tasks_manage))):
    t = await get_task(ctx, task_id)
    b = await get_task(ctx, body.before_id)
    if t.event_id != b.event_id:
        raise bad_request("other_event", "Both tasks must be for the same event.")
    exists = (await ctx.session.execute(select(TaskLink.id).where(TaskLink.task_id == t.id, TaskLink.before_id == b.id))).scalar()
    if exists is None:
        if await svc.would_cycle(ctx.session, t.id, b.id):
            raise conflict("link_loop", "That would make the tasks wait for each other.")
        ctx.session.add(TaskLink(tenant_id=ctx.tenant_id, task_id=t.id, before_id=b.id))
        await ctx.session.flush()
    return await detail(ctx, t)


@router.delete("/tasks/{task_id}/links/{before_id}", response_model=TaskDetail)
async def remove_link(task_id: uuid.UUID, before_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.tasks_manage))):
    t = await get_task(ctx, task_id)
    await ctx.session.execute(delete(TaskLink).where(TaskLink.task_id == t.id, TaskLink.before_id == before_id))
    return await detail(ctx, t)


# ---------------------------------------------------------------- photos


async def _photo(ctx: Ctx, task_id: uuid.UUID, photo_id: uuid.UUID) -> TaskPhoto:
    p = await ctx.session.get(TaskPhoto, photo_id)
    if p is None or p.task_id != task_id:
        raise not_found("photo_not_found", "Photo not found.")
    return p


@router.post("/tasks/{task_id}/photos", response_model=TaskDetail)
async def add_photo(task_id: uuid.UUID, file: UploadFile = File(...), ctx: Ctx = Depends(admin_ctx(Perm.tasks_manage))):
    t = await get_task(ctx, task_id)
    pid = uuid.uuid4()
    key = await get_storage().aput(f"tenants/{ctx.tenant_id}/tasks/{t.id}/{pid}.jpg", clean_photo(await file.read(), PHOTO_PX))
    ctx.session.add(TaskPhoto(id=pid, tenant_id=ctx.tenant_id, task_id=t.id, photo_key=key, taken_by_type="admin", taken_by_id=ctx.id,
                              taken_by_name=actor(ctx), approved_at=svc.utcnow()))
    svc.log(ctx.session, t, "admin", ctx.id, actor(ctx), "photo")
    await inapp.photos_ready(ctx.session, t)
    await ctx.session.flush()
    return await detail(ctx, t)


@router.get("/tasks/{task_id}/photos/{photo_id}")
async def photo(task_id: uuid.UUID, photo_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.bookings_view))):
    data = await get_storage().aget((await _photo(ctx, task_id, photo_id)).photo_key)
    if data is None:
        raise not_found("no_photo", "No photo yet.")
    return Response(content=data, media_type="image/jpeg", headers={"Cache-Control": "private, no-store"})


class PhotoPatch(BaseModel):
    hidden: bool | None = None
    approved: bool | None = None


@router.patch("/tasks/{task_id}/photos/{photo_id}", response_model=TaskDetail)
async def edit_photo(task_id: uuid.UUID, photo_id: uuid.UUID, body: PhotoPatch, ctx: Ctx = Depends(admin_ctx(Perm.tasks_manage))):
    p = await _photo(ctx, task_id, photo_id)
    if body.hidden is not None:
        p.hidden = body.hidden
    if body.approved is not None:
        p.approved_at = svc.utcnow() if body.approved else None
        if body.approved and not p.hidden:
            await inapp.photos_ready(ctx.session, await get_task(ctx, task_id))
    return await detail(ctx, await get_task(ctx, task_id))


@router.delete("/tasks/{task_id}/photos/{photo_id}", response_model=TaskDetail)
async def delete_photo(task_id: uuid.UUID, photo_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.tasks_manage))):
    p = await _photo(ctx, task_id, photo_id)
    await get_storage().adelete(p.photo_key)
    await ctx.session.delete(p)
    await ctx.session.flush()
    return await detail(ctx, await get_task(ctx, task_id))


# ---------------------------------------------------------------- ready-made lists (A35)


def list_out(tl: TaskList) -> TaskListOut:
    return TaskListOut(id=tl.id, name=tl.name, event_type=tl.event_type, items=[ListItem(**i) for i in (tl.items or [])])


def _clean_items(items: list[ListItem]) -> list[dict]:
    out = []
    for i, it in enumerate(items):
        d = it.model_dump()
        if d["after"] is not None and not (0 <= d["after"] < i):
            d["after"] = None
        out.append(d)
    return out


@router.get("/task-lists", response_model=list[TaskListOut])
async def task_lists(ctx: Ctx = Depends(admin_ctx(Perm.bookings_view))):
    rows = list((await ctx.session.execute(select(TaskList).order_by(TaskList.name))).scalars())
    if not rows and not (ctx.tenant.settings or {}).get("task_lists_seeded"):
        for name, (etype, items) in svc.DEFAULT_LISTS.items():
            ctx.session.add(TaskList(tenant_id=ctx.tenant_id, name=name, event_type=etype, items=svc.default_list_items(items)))
        ctx.tenant.settings = {**(ctx.tenant.settings or {}), "task_lists_seeded": True}
        flag_modified(ctx.tenant, "settings")
        await ctx.session.flush()
        rows = list((await ctx.session.execute(select(TaskList).order_by(TaskList.name))).scalars())
    return [list_out(r) for r in rows]


@router.post("/task-lists", response_model=TaskListOut, status_code=201)
async def create_list(body: TaskListIn, ctx: Ctx = Depends(admin_ctx(Perm.tasks_manage))):
    if (await ctx.session.execute(select(TaskList.id).where(TaskList.name == body.name.strip()))).scalar():
        raise conflict("list_exists", "A list with this name already exists.")
    tl = TaskList(tenant_id=ctx.tenant_id, name=body.name.strip(), event_type=body.event_type, items=_clean_items(body.items))
    ctx.session.add(tl)
    await ctx.session.flush()
    return list_out(tl)


async def _list(ctx: Ctx, list_id: uuid.UUID) -> TaskList:
    tl = await ctx.session.get(TaskList, list_id)
    if tl is None:
        raise not_found("list_not_found", "List not found.")
    return tl


@router.get("/task-lists/{list_id}", response_model=TaskListOut)
async def get_list(list_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.bookings_view))):
    return list_out(await _list(ctx, list_id))


@router.put("/task-lists/{list_id}", response_model=TaskListOut)
async def edit_list(list_id: uuid.UUID, body: TaskListIn, ctx: Ctx = Depends(admin_ctx(Perm.tasks_manage))):
    tl = await _list(ctx, list_id)
    name = body.name.strip()
    if name != tl.name and (await ctx.session.execute(select(TaskList.id).where(TaskList.name == name))).scalar():
        raise conflict("list_exists", "A list with this name already exists.")
    tl.name, tl.event_type, tl.items = name, body.event_type, _clean_items(body.items)
    flag_modified(tl, "items")
    return list_out(tl)


@router.delete("/task-lists/{list_id}", status_code=204)
async def delete_list(list_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.tasks_manage))):
    await ctx.session.delete(await _list(ctx, list_id))
    return Response(status_code=204)


# ---------------------------------------------------------------- who is busy (A52)


def load_of(open_: int) -> str:
    return "free" if open_ == 0 else "light" if open_ <= 2 else "normal" if open_ <= 5 else "heavy" if open_ <= 8 else "over"


@router.get("/busy", response_model=BusyOut)
async def busy(day: date | None = None, department_id: uuid.UUID | None = None, ctx: Ctx = Depends(admin_ctx(Perm.bookings_view))):
    start, end = day_window(ctx, day or today(ctx))
    wq = select(Worker).where(Worker.status == "active")
    if department_id:
        wq = wq.where(Worker.department_id == department_id)
    workers = list((await ctx.session.execute(wq.order_by(Worker.name))).unique().scalars())
    depts = {d.id: d.name for d in (await ctx.session.execute(select(Department))).scalars()}
    tasks = list((await ctx.session.execute(select(Task).where(Task.due_at >= start, Task.due_at < end))).scalars())
    rows = []
    for w in workers:
        mine = [t for t in tasks if t.assignee_id == w.id or str(w.id) in (t.helper_ids or [])]
        open_ = [t for t in mine if t.status != "done"]
        rows.append(BusyRow(worker_id=w.id, name=w.name, department=depts.get(w.department_id), has_photo=bool(w.photo_key),
                            tasks=len(mine), open=len(open_), doing=sum(1 for t in mine if t.status == "doing"), load=load_of(len(open_))))
    rows.sort(key=lambda r: (-r.open, r.name))
    return BusyOut(on_duty=sum(1 for r in rows if r.tasks), free=sum(1 for r in rows if r.open == 0), rows=rows)


# ---------------------------------------------------------------- task rules (A62)


@router.get("/settings/tasks", response_model=TaskRules)
async def get_rules(ctx: Ctx = Depends(admin_ctx())):
    return TaskRules(**svc.task_rules(ctx.tenant))


@router.put("/settings/tasks", response_model=TaskRules)
async def set_rules(body: TaskRules, ctx: Ctx = Depends(admin_ctx(Perm.settings_manage))):
    ctx.tenant.settings = {**(ctx.tenant.settings or {}), **body.model_dump()}
    flag_modified(ctx.tenant, "settings")
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="settings.tasks", tenant_id=ctx.tenant_id, data=body.model_dump())
    return body
