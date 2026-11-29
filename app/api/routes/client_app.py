"""Phase 9 family app: home, events, progress, photos, days (timeline), updates (C02-C08).

The family never sees worker names, internal notes or task details: progress is shown per department
('Flower Decoration 60%'), photos only from tasks the venue marked 'Family can see this'.
"""

import uuid
from collections import defaultdict
from datetime import date, datetime
from urllib.parse import quote_plus

from fastapi import APIRouter, Depends, Response
from pydantic import BaseModel
from sqlalchemy import select
from sqlalchemy.orm.attributes import flag_modified

from app.api.deps import Ctx, client_ctx
from app.core.errors import forbidden, not_found
from app.core.storage import get_storage
from app.models import BookingContact, BookingEvent, Department, Notification, ScheduleItem, Space, Task, TaskPhoto, User

router = APIRouter(prefix="/client", tags=["client: family app"])


class Venue(BaseModel):
    name: str
    phone: str | None
    phone_label: str  # 'Venue manager' (never a person's name)
    address: str | None
    map_url: str | None


class EventCard(BaseModel):
    id: uuid.UUID
    title: str
    event_type: str
    starts_at: datetime
    ends_at: datetime
    spaces: list[str]
    guests: int | None
    ready: int  # percent
    has_tasks: bool


class PhotoRef(BaseModel):
    id: uuid.UUID
    event_id: uuid.UUID | None
    caption: str
    created_at: datetime


class Area(BaseModel):
    name: str
    status: str  # done | doing | todo
    ready: int
    updated_at: datetime | None
    photo_id: uuid.UUID | None


class ClientHome(BaseModel):
    title: str
    start_date: date
    end_date: date
    ready: int
    has_tasks: bool
    doing_line: str | None  # 'Flower Decoration is underway'
    events: list[EventCard]
    photos: list[PhotoRef]
    show_photos: bool
    show_payments: bool
    venue: Venue
    unread: int


class PlanItem(BaseModel):
    at: datetime
    title: str
    done: bool


class EventDetail(BaseModel):
    event: EventCard
    plan: list[PlanItem]
    notes: str | None
    venue: Venue


class ProgressOut(BaseModel):
    ready: int
    has_tasks: bool
    areas: list[Area]


class DayItem(BaseModel):
    at: datetime
    title: str
    event_id: uuid.UUID
    event_type: str
    is_event: bool  # the event itself, or a plan item inside it


class Day(BaseModel):
    day: date
    items: list[DayItem]


class UpdateRow(BaseModel):
    id: uuid.UUID
    kind: str
    title: str
    line: str | None
    ref_type: str | None
    ref_id: uuid.UUID | None
    unread: bool
    created_at: datetime


class FamilyContact(BaseModel):
    name: str
    is_primary: bool
    is_me: bool


# ---------------------------------------------------------------- helpers


async def venue_of(ctx: Ctx) -> Venue:
    t = ctx.tenant
    phone = t.phone
    if not phone:
        for role in ("manager", "owner"):
            phone = (await ctx.session.execute(select(User.phone).where(User.role == role, User.status == "active", User.phone.is_not(None)).limit(1))).scalar()
            if phone:
                break
    return Venue(name=t.name, phone=phone, phone_label="Venue manager", address=t.address,
                 map_url=f"https://www.google.com/maps/search/?api=1&query={quote_plus(t.name + ', ' + t.address)}" if t.address else None)


def pct(done: int, total: int) -> int:
    return round(done * 100 / total) if total else 0


async def _events(ctx: Ctx) -> list[BookingEvent]:
    return list((await ctx.session.execute(select(BookingEvent).where(BookingEvent.booking_id == ctx.booking.id).order_by(BookingEvent.starts_at))).scalars())


async def _tasks(ctx: Ctx, event_id: uuid.UUID | None = None) -> list[Task]:
    q = select(Task).where(Task.booking_id == ctx.booking.id)
    if event_id:
        q = q.where(Task.event_id == event_id)
    return list((await ctx.session.execute(q)).scalars())


async def _cards(ctx: Ctx, events: list[BookingEvent], tasks: list[Task]) -> list[EventCard]:
    names = {s.id: s.name for s in (await ctx.session.execute(select(Space))).scalars()}
    by_ev: dict = defaultdict(list)
    for t in tasks:
        by_ev[t.event_id].append(t)
    return [EventCard(
        id=e.id, title=e.title, event_type=e.event_type, starts_at=e.starts_at, ends_at=e.ends_at,
        spaces=[names[s.space_id] for s in e.spaces if s.space_id in names], guests=e.guests,
        ready=pct(sum(1 for t in by_ev[e.id] if t.status == "done"), len(by_ev[e.id])), has_tasks=bool(by_ev[e.id]),
    ) for e in events]


async def _photos(ctx: Ctx, event_id: uuid.UUID | None = None, limit: int = 200) -> list[PhotoRef]:
    if not ctx.booking.show_photos_to_client:
        return []
    q = (select(TaskPhoto, Task).join(Task, Task.id == TaskPhoto.task_id)
         .where(Task.booking_id == ctx.booking.id, Task.family_visible.is_(True), TaskPhoto.hidden.is_(False), TaskPhoto.approved_at.is_not(None)))
    if event_id:
        q = q.where(Task.event_id == event_id)
    rows = (await ctx.session.execute(q.order_by(TaskPhoto.created_at.desc()).limit(limit))).all()
    return [PhotoRef(id=p.id, event_id=t.event_id, caption=t.title, created_at=p.created_at) for p, t in rows]


async def _areas(ctx: Ctx, tasks: list[Task]) -> list[Area]:
    depts = {d.id: d.name for d in (await ctx.session.execute(select(Department))).scalars()}
    photos = {p.task_id: p.id for p in (await ctx.session.execute(
        select(TaskPhoto).where(TaskPhoto.task_id.in_([t.id for t in tasks if t.family_visible] or [uuid.uuid4()]), TaskPhoto.hidden.is_(False), TaskPhoto.approved_at.is_not(None))
    )).scalars()} if ctx.booking.show_photos_to_client else {}
    groups: dict = defaultdict(list)
    for t in tasks:
        groups[depts.get(t.department_id, "Other work")].append(t)
    out = []
    for name, ts in groups.items():
        done = sum(1 for t in ts if t.status == "done")
        status = "done" if done == len(ts) else "doing" if done or any(t.status in ("doing", "stuck") for t in ts) else "todo"
        stamps = [x for t in ts for x in (t.done_at, t.started_at) if x]
        photo = next((photos[t.id] for t in sorted(ts, key=lambda t: t.done_at or t.updated_at, reverse=True) if t.id in photos), None)
        out.append(Area(name=name, status=status, ready=pct(done, len(ts)), updated_at=max(stamps) if stamps else None, photo_id=photo))
    order = {"doing": 0, "todo": 1, "done": 2}
    return sorted(out, key=lambda a: (order[a.status], a.name))


def _unread_q(ctx: Ctx):
    return select(Notification).where(Notification.audience == "client", Notification.booking_id == ctx.booking.id)


# ---------------------------------------------------------------- routes


@router.get("/home", response_model=ClientHome)
async def home(ctx: Ctx = Depends(client_ctx)):
    b = ctx.booking
    events = await _events(ctx)
    tasks = await _tasks(ctx)
    doing = [t for t in tasks if t.status == "doing" and t.department_id]
    doing_line = None
    if doing:
        d = await ctx.session.get(Department, sorted(doing, key=lambda t: t.started_at or t.updated_at)[-1].department_id)
        doing_line = f"{d.name} is underway" if d else None
    me = str(ctx.contact.id)
    unread = sum(1 for n in (await ctx.session.execute(_unread_q(ctx))).scalars() if me not in (n.read_by or []))
    return ClientHome(
        title=b.title, start_date=b.start_date, end_date=b.end_date,
        ready=pct(sum(1 for t in tasks if t.status == "done"), len(tasks)), has_tasks=bool(tasks), doing_line=doing_line,
        events=await _cards(ctx, events, tasks), photos=(await _photos(ctx, limit=8)),
        show_photos=b.show_photos_to_client, show_payments=b.show_payments_to_client, venue=await venue_of(ctx), unread=unread,
    )


@router.get("/events/{event_id}", response_model=EventDetail)
async def event(event_id: uuid.UUID, ctx: Ctx = Depends(client_ctx)):
    e = await ctx.session.get(BookingEvent, event_id)
    if e is None or e.booking_id != ctx.booking.id:
        raise not_found("event_not_found", "Event not found.")
    card = (await _cards(ctx, [e], await _tasks(ctx, e.id)))[0]
    plan = (await ctx.session.execute(select(ScheduleItem).where(ScheduleItem.event_id == e.id).order_by(ScheduleItem.at))).scalars()
    return EventDetail(event=card, plan=[PlanItem(at=s.at, title=s.title, done=s.done) for s in plan], notes=None, venue=await venue_of(ctx))


@router.get("/progress", response_model=ProgressOut)
async def progress(event_id: uuid.UUID | None = None, ctx: Ctx = Depends(client_ctx)):
    tasks = await _tasks(ctx, event_id)
    return ProgressOut(ready=pct(sum(1 for t in tasks if t.status == "done"), len(tasks)), has_tasks=bool(tasks), areas=await _areas(ctx, tasks))


@router.get("/photos", response_model=list[PhotoRef])
async def photos(event_id: uuid.UUID | None = None, ctx: Ctx = Depends(client_ctx)):
    if not ctx.booking.show_photos_to_client:
        raise forbidden("not_shared", "The venue has not shared photos in the app.")
    return await _photos(ctx, event_id)


@router.get("/photos/{photo_id}")
async def photo(photo_id: uuid.UUID, ctx: Ctx = Depends(client_ctx)):
    refs = {p.id for p in await _photos(ctx)}
    if photo_id not in refs:
        raise not_found("photo_not_found", "Photo not found.")
    p = await ctx.session.get(TaskPhoto, photo_id)
    data = await get_storage().aget(p.photo_key)
    if data is None:
        raise not_found("no_photo", "No photo yet.")
    return Response(content=data, media_type="image/jpeg", headers={"Cache-Control": "private, max-age=3600"})


@router.get("/days", response_model=list[Day])
async def days(ctx: Ctx = Depends(client_ctx)):
    """C07 Your days: each event and its plan, grouped by the day in the venue's time."""
    from zoneinfo import ZoneInfo

    zone = ZoneInfo(ctx.tenant.timezone)
    events = await _events(ctx)
    plan = list((await ctx.session.execute(select(ScheduleItem).where(ScheduleItem.event_id.in_([e.id for e in events] or [uuid.uuid4()])))).scalars())
    by_ev = {e.id: e for e in events}
    items = [DayItem(at=e.starts_at, title=e.title, event_id=e.id, event_type=e.event_type, is_event=True) for e in events]
    items += [DayItem(at=s.at, title=s.title, event_id=s.event_id, event_type=by_ev[s.event_id].event_type, is_event=False) for s in plan]
    groups: dict = defaultdict(list)
    for i in sorted(items, key=lambda x: (x.at, not x.is_event)):
        groups[i.at.astimezone(zone).date()].append(i)
    return [Day(day=d, items=v) for d, v in sorted(groups.items())]


@router.get("/updates", response_model=list[UpdateRow])
async def updates(ctx: Ctx = Depends(client_ctx)):
    me = str(ctx.contact.id)
    rows = (await ctx.session.execute(_unread_q(ctx).order_by(Notification.created_at.desc()).limit(100))).scalars()
    return [UpdateRow(id=n.id, kind=n.kind, title=n.title, line=n.line, ref_type=n.ref_type, ref_id=n.ref_id, unread=me not in (n.read_by or []), created_at=n.created_at) for n in rows]


@router.post("/updates/read-all", status_code=204)
async def read_all(ctx: Ctx = Depends(client_ctx)):
    me = str(ctx.contact.id)
    for n in (await ctx.session.execute(_unread_q(ctx))).scalars():
        if me not in (n.read_by or []):
            n.read_by = [*(n.read_by or []), me]
            flag_modified(n, "read_by")
    return Response(status_code=204)


@router.get("/family", response_model=list[FamilyContact])
async def family(ctx: Ctx = Depends(client_ctx)):
    rows = (await ctx.session.execute(select(BookingContact).where(BookingContact.booking_id == ctx.booking.id).order_by(BookingContact.is_primary.desc(), BookingContact.name))).scalars()
    return [FamilyContact(name=c.name, is_primary=c.is_primary, is_me=c.id == ctx.contact.id) for c in rows]


@router.get("/venue", response_model=Venue)
async def venue(ctx: Ctx = Depends(client_ctx)):
    return await venue_of(ctx)
