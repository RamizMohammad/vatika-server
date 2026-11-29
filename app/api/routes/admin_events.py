"""Phase 7 events: list, overview, schedule, team, use a ready-made list (A27-A30, A35 apply)."""

import uuid
from collections import defaultdict
from datetime import timedelta
from typing import Literal
from zoneinfo import ZoneInfo

from fastapi import APIRouter, Depends, Query
from sqlalchemy import delete, select

from app.api.deps import Ctx, admin_ctx
from app.api.routes.admin_tasks import day_window, today
from app.core.errors import not_found
from app.core.permissions import Perm
from app.core.security import utcnow
from app.models import Booking, BookingEvent, Department, EventCrew, ScheduleItem, Task, TaskLink, TaskList, TaskPhoto, Worker
from app.schemas.tasks import (
    ApplyListIn,
    CrewIn,
    DeptProgress,
    EventCard,
    EventOverview,
    PhotoRef,
    ScheduleIn,
    ScheduleOut,
    SchedulePatch,
    TaskOut,
    TeamRow,
)
from app.services import audit, notify, tasks as svc

router = APIRouter(prefix="/admin/events", tags=["admin: events"])

SHOWN = ("tentative", "confirmed", "completed")


async def _event(ctx: Ctx, event_id: uuid.UUID) -> tuple[BookingEvent, Booking]:
    row = (await ctx.session.execute(select(BookingEvent, Booking).join(Booking, Booking.id == BookingEvent.booking_id).where(BookingEvent.id == event_id))).first()
    if row is None:
        raise not_found("event_not_found", "Event not found.")
    return row[0], row[1]


@router.get("", response_model=list[EventCard])
async def list_events(range: Literal["today", "week", "upcoming", "done"] = Query(default="today"), ctx: Ctx = Depends(admin_ctx(Perm.bookings_view))):
    now = utcnow()
    q = select(BookingEvent, Booking).join(Booking, Booking.id == BookingEvent.booking_id).where(Booking.status.in_(SHOWN))
    if range == "today":
        start, end = day_window(ctx, today(ctx))
        q = q.where(BookingEvent.starts_at < end, BookingEvent.ends_at > start).order_by(BookingEvent.starts_at)
    elif range == "week":
        start, _ = day_window(ctx, today(ctx))
        q = q.where(BookingEvent.starts_at < start + timedelta(days=7), BookingEvent.ends_at > start).order_by(BookingEvent.starts_at)
    elif range == "upcoming":
        q = q.where(BookingEvent.starts_at >= now, Booking.status != "completed").order_by(BookingEvent.starts_at).limit(60)
    else:
        q = q.where(BookingEvent.ends_at < now).order_by(BookingEvent.starts_at.desc()).limit(60)
    rows = [(e, b) for e, b in (await ctx.session.execute(q)).all()]
    return await svc.event_cards(ctx.session, ctx.tenant, rows)


async def _tasks(ctx: Ctx, event_id: uuid.UUID) -> list[TaskOut]:
    rows = list((await ctx.session.execute(select(Task).where(Task.event_id == event_id).order_by(Task.due_at.asc().nulls_last(), Task.sort_order))).scalars())
    return await svc.task_views(ctx.session, ctx.tenant, rows)


async def _schedule(ctx: Ctx, event_id: uuid.UUID) -> list[ScheduleOut]:
    rows = (await ctx.session.execute(select(ScheduleItem).where(ScheduleItem.event_id == event_id).order_by(ScheduleItem.at))).scalars()
    return [ScheduleOut(id=s.id, at=s.at, title=s.title, notes=s.notes, done=s.done) for s in rows]


async def _team(ctx: Ctx, event_id: uuid.UUID, views: list[TaskOut]) -> list[TeamRow]:
    crew = set((await ctx.session.execute(select(EventCrew.worker_id).where(EventCrew.event_id == event_id))).scalars())
    per: dict[uuid.UUID, list[TaskOut]] = defaultdict(list)
    for v in views:
        for wid in {v.assignee_id, *v.helper_ids} - {None}:
            per[wid].append(v)
    ids = crew | set(per)
    if not ids:
        return []
    workers = list((await ctx.session.execute(select(Worker).where(Worker.id.in_(ids)).order_by(Worker.name))).unique().scalars())
    depts = {d.id: d.name for d in (await ctx.session.execute(select(Department))).scalars()}
    return [
        TeamRow(
            worker_id=w.id, name=w.name, phone=w.phone, department=depts.get(w.department_id), job_title=w.job_title,
            is_vendor=w.is_outside_vendor, vendor_name=w.vendor_name, has_photo=bool(w.photo_key),
            tasks_total=len(per[w.id]), tasks_done=sum(1 for v in per[w.id] if v.status == "done"),
            stuck=any(v.status == "stuck" for v in per[w.id]), on_crew=w.id in crew,
        )
        for w in workers
    ]


@router.get("/{event_id}", response_model=EventOverview)
async def overview(event_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.bookings_view))):
    e, b = await _event(ctx, event_id)
    card = (await svc.event_cards(ctx.session, ctx.tenant, [(e, b)]))[0]
    views = await _tasks(ctx, e.id)
    needs = [v for v in views if v.status == "stuck"] + [v for v in views if v.late and v.status != "stuck"]
    by_dept: dict[uuid.UUID | None, list[TaskOut]] = defaultdict(list)
    for v in views:
        by_dept[v.department_id].append(v)
    departments = sorted(
        (DeptProgress(department_id=d, name=vs[0].department_name or "General", done=sum(1 for v in vs if v.status == "done"), total=len(vs)) for d, vs in by_dept.items()),
        key=lambda p: (p.department_id is None, p.name),
    )
    titles = {v.id: v.title for v in views}
    photos = (
        await ctx.session.execute(
            select(TaskPhoto).where(TaskPhoto.task_id.in_(list(titles)), TaskPhoto.hidden.is_(False)).order_by(TaskPhoto.created_at.desc()).limit(8)
        )
    ).scalars() if titles else []
    team = await _team(ctx, e.id, views)
    return EventOverview(
        event=card, needs=needs[:10], departments=departments,
        photos=[PhotoRef(task_id=p.task_id, photo_id=p.id, task_title=titles[p.task_id]) for p in photos],
        schedule=await _schedule(ctx, e.id), on_duty=len(team), vendors=sum(1 for t in team if t.is_vendor),
    )


# ---------------------------------------------------------------- schedule (A29)


@router.get("/{event_id}/schedule", response_model=list[ScheduleOut])
async def schedule(event_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.bookings_view))):
    await _event(ctx, event_id)
    return await _schedule(ctx, event_id)


@router.post("/{event_id}/schedule", response_model=list[ScheduleOut], status_code=201)
async def add_schedule(event_id: uuid.UUID, body: ScheduleIn, ctx: Ctx = Depends(admin_ctx(Perm.tasks_manage))):
    await _event(ctx, event_id)
    ctx.session.add(ScheduleItem(tenant_id=ctx.tenant_id, event_id=event_id, at=body.at, title=body.title.strip(), notes=body.notes))
    await ctx.session.flush()
    return await _schedule(ctx, event_id)


async def _item(ctx: Ctx, event_id: uuid.UUID, item_id: uuid.UUID) -> ScheduleItem:
    s = await ctx.session.get(ScheduleItem, item_id)
    if s is None or s.event_id != event_id:
        raise not_found("item_not_found", "Schedule item not found.")
    return s


@router.patch("/{event_id}/schedule/{item_id}", response_model=list[ScheduleOut])
async def edit_schedule(event_id: uuid.UUID, item_id: uuid.UUID, body: SchedulePatch, ctx: Ctx = Depends(admin_ctx(Perm.tasks_manage))):
    s = await _item(ctx, event_id, item_id)
    old_at = s.at
    for k, v in body.model_dump(exclude_unset=True).items():
        if v is not None or k == "notes":
            setattr(s, k, v.strip() if k == "title" else v)
    if s.at != old_at:
        e, b = await _event(ctx, event_id)
        when = s.at.astimezone(ZoneInfo(ctx.tenant.timezone)).strftime("%-I:%M %p")
        notify.client(ctx.session, ctx.tenant_id, b.id, "time_changed", f"Time changed: {s.title} now at {when}", e.title, ref_type="event", ref_id=e.id)
    await ctx.session.flush()
    return await _schedule(ctx, event_id)


@router.delete("/{event_id}/schedule/{item_id}", response_model=list[ScheduleOut])
async def delete_schedule(event_id: uuid.UUID, item_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.tasks_manage))):
    await ctx.session.delete(await _item(ctx, event_id, item_id))
    await ctx.session.flush()
    return await _schedule(ctx, event_id)


# ---------------------------------------------------------------- team (A30)


@router.get("/{event_id}/team", response_model=list[TeamRow])
async def team(event_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.bookings_view))):
    await _event(ctx, event_id)
    return await _team(ctx, event_id, await _tasks(ctx, event_id))


@router.post("/{event_id}/team", response_model=list[TeamRow])
async def add_crew(event_id: uuid.UUID, body: CrewIn, ctx: Ctx = Depends(admin_ctx(Perm.tasks_manage))):
    await _event(ctx, event_id)
    have = set((await ctx.session.execute(select(EventCrew.worker_id).where(EventCrew.event_id == event_id))).scalars())
    for wid in dict.fromkeys(body.worker_ids):
        if wid in have:
            continue
        if await ctx.session.get(Worker, wid) is None:
            raise not_found("worker_not_found", "Worker not found.")
        ctx.session.add(EventCrew(tenant_id=ctx.tenant_id, event_id=event_id, worker_id=wid))
    await ctx.session.flush()
    return await _team(ctx, event_id, await _tasks(ctx, event_id))


@router.delete("/{event_id}/team/{worker_id}", response_model=list[TeamRow])
async def remove_crew(event_id: uuid.UUID, worker_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.tasks_manage))):
    await ctx.session.execute(delete(EventCrew).where(EventCrew.event_id == event_id, EventCrew.worker_id == worker_id))
    return await _team(ctx, event_id, await _tasks(ctx, event_id))


# ---------------------------------------------------------------- use a ready-made list


@router.post("/{event_id}/apply-list", response_model=list[TaskOut])
async def apply_list(event_id: uuid.UUID, body: ApplyListIn, ctx: Ctx = Depends(admin_ctx(Perm.tasks_manage))):
    e, b = await _event(ctx, event_id)
    tl = await ctx.session.get(TaskList, body.list_id)
    if tl is None:
        raise not_found("list_not_found", "List not found.")
    depts = {d.name.strip().lower(): d.id for d in (await ctx.session.execute(select(Department).where(Department.is_active.is_(True)))).scalars()}
    have = {t.title.strip().lower() for t in (await ctx.session.execute(select(Task).where(Task.event_id == e.id))).scalars()}
    rules = svc.task_rules(ctx.tenant)
    made: list[Task | None] = []
    for i, item in enumerate(tl.items or []):
        if item["title"].strip().lower() in have:
            made.append(None)
            continue
        t = Task(
            tenant_id=ctx.tenant_id, booking_id=b.id, event_id=e.id, title=item["title"],
            department_id=depts.get((item.get("department") or "").strip().lower()),
            due_at=e.starts_at + timedelta(minutes=item.get("offset_minutes") or 0), status="todo",
            photo_required=bool(item.get("photo_required")) or rules["photo_required_default"],
            family_visible=bool(item.get("family_visible")), sort_order=i, created_by_id=ctx.id,
        )
        ctx.session.add(t)
        made.append(t)
    await ctx.session.flush()
    for i, item in enumerate(tl.items or []):
        a = item.get("after")
        if made[i] is not None and a is not None and 0 <= a < i and made[a] is not None:
            ctx.session.add(TaskLink(tenant_id=ctx.tenant_id, task_id=made[i].id, before_id=made[a].id))
    for t in made:
        if t is not None:
            svc.log(ctx.session, t, "admin", ctx.id, None, "created", "todo", f"From list: {tl.name}")
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="tasks.apply_list", tenant_id=ctx.tenant_id, entity="booking_event", entity_id=e.id,
                 data={"list": tl.name, "added": sum(1 for t in made if t)})
    await ctx.session.flush()
    return await _tasks(ctx, e.id)
