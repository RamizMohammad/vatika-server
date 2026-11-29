"""Phase 9: A10 Updates (the bell) and A58-A59 DG and diesel."""

import uuid
from datetime import date, datetime, timedelta
from decimal import Decimal
from typing import Literal
from zoneinfo import ZoneInfo

from fastapi import APIRouter, Depends, File, Response, UploadFile
from pydantic import BaseModel, Field
from sqlalchemy import or_, select
from sqlalchemy.orm.attributes import flag_modified

from app.api.deps import Ctx, admin_ctx
from app.core.errors import bad_request, not_found
from app.core.permissions import Perm
from app.core.security import utcnow
from app.core.storage import clean_photo, get_storage
from app.models import Booking, BookingEvent, DgEntry, MoneyEntry, Notification
from app.services import audit, notify
from app.services.billing import inr

router = APIRouter(prefix="/admin", tags=["admin: updates and DG"])


# ---------------------------------------------------------------- A10 Updates


class UpdateRow(BaseModel):
    id: uuid.UUID
    kind: str
    title: str
    line: str | None
    booking_id: uuid.UUID | None
    ref_type: str | None
    ref_id: uuid.UUID | None
    unread: bool
    created_at: datetime


class UpdatesOut(BaseModel):
    unread: int
    items: list[UpdateRow]


def _visible(ctx: Ctx):
    return select(Notification).where(
        Notification.audience == "admin",
        or_(Notification.perm.is_(None), Notification.perm.in_([str(p) for p in ctx.perms])),
        Notification.created_at > utcnow() - timedelta(days=30),
    )


async def _holds(ctx: Ctx) -> None:
    """Add 'Hold ending' once per tentative booking whose hold ends within the reminder days."""
    days = int((ctx.tenant.settings or {}).get("hold_reminder_days", 2))
    now = utcnow()
    rows = (await ctx.session.execute(
        select(Booking).where(Booking.status == "tentative", Booking.hold_until.is_not(None), Booking.hold_until > now, Booking.hold_until <= now + timedelta(days=days))
    )).scalars()
    for b in rows:
        seen = (await ctx.session.execute(
            select(Notification.id).where(Notification.kind == "hold_ending", Notification.ref_id == b.id, Notification.created_at > b.hold_until - timedelta(days=days + 1)).limit(1)
        )).scalar()
        if seen is None:
            when = b.hold_until.astimezone(ZoneInfo(ctx.tenant.timezone))
            notify.admin(ctx.session, ctx.tenant_id, "hold_ending", f"Hold ending · {b.title}", when.strftime("%a, %d %b %-I:%M %p"),
                         booking_id=b.id, ref_type="booking", ref_id=b.id, perm="bookings.view")
    await ctx.session.flush()


@router.get("/updates", response_model=UpdatesOut)
async def updates(ctx: Ctx = Depends(admin_ctx())):
    await _holds(ctx)
    me = str(ctx.id)
    rows = list((await ctx.session.execute(_visible(ctx).order_by(Notification.created_at.desc()).limit(100))).scalars())
    items = [UpdateRow(id=n.id, kind=n.kind, title=n.title, line=n.line, booking_id=n.booking_id, ref_type=n.ref_type, ref_id=n.ref_id,
                       unread=me not in (n.read_by or []), created_at=n.created_at) for n in rows]
    return UpdatesOut(unread=sum(1 for i in items if i.unread), items=items)


@router.get("/updates/unread")
async def unread(ctx: Ctx = Depends(admin_ctx())):
    me = str(ctx.id)
    rows = (await ctx.session.execute(_visible(ctx).limit(200))).scalars()
    return {"unread": sum(1 for n in rows if me not in (n.read_by or []))}


@router.post("/updates/read-all", response_model=UpdatesOut)
async def read_all(ctx: Ctx = Depends(admin_ctx())):
    me = str(ctx.id)
    for n in (await ctx.session.execute(_visible(ctx))).scalars():
        if me not in (n.read_by or []):
            n.read_by = [*(n.read_by or []), me]
            flag_modified(n, "read_by")
    await ctx.session.flush()
    return await updates(ctx)


@router.post("/updates/{update_id}/read", status_code=204)
async def read_one(update_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx())):
    n = await ctx.session.get(Notification, update_id)
    if n is not None and n.audience == "admin" and str(ctx.id) not in (n.read_by or []):
        n.read_by = [*(n.read_by or []), str(ctx.id)]
        flag_modified(n, "read_by")
    return Response(status_code=204)


# ---------------------------------------------------------------- A58-A59 DG and diesel

DG_TEST_EVERY_DAYS = 7


class DgIn(BaseModel):
    kind: Literal["test", "event", "diesel", "problem"]
    entry_date: date | None = None
    meter_start: Decimal | None = Field(default=None, ge=0)
    meter_end: Decimal | None = Field(default=None, ge=0)
    hours: Decimal | None = Field(default=None, ge=0, le=72)
    litres: Decimal | None = Field(default=None, ge=0, le=10000)
    amount: Decimal | None = Field(default=None, ge=0)
    method: Literal["cash", "upi", "bank", "cheque", "other"] = "cash"
    result: Literal["ok", "problem"] | None = None
    event_id: uuid.UUID | None = None
    note: str | None = Field(default=None, max_length=500)
    tell_owner: bool = False


class DgRow(BaseModel):
    id: uuid.UUID
    kind: str
    entry_date: date
    hours: Decimal | None
    litres: Decimal | None
    amount: Decimal | None
    result: str | None
    event_title: str | None
    booking_title: str | None
    note: str | None
    by_name: str | None
    has_photo: bool
    resolved: bool
    money_entry_id: uuid.UUID | None


class DgPoint(BaseModel):
    label: str
    litres: Decimal


class DgOut(BaseModel):
    last_test: date | None
    last_test_ok: bool | None
    next_test_due: date | None
    hours_month: Decimal
    litres_month: Decimal
    diesel_amount_month: Decimal
    open_problems: int
    per_event: list[DgPoint]
    log: list[DgRow]


async def _rows(ctx: Ctx, entries: list[DgEntry]) -> list[DgRow]:
    ev_ids = {e.event_id for e in entries if e.event_id}
    evs = {}
    if ev_ids:
        for e, b in (await ctx.session.execute(select(BookingEvent, Booking).join(Booking, Booking.id == BookingEvent.booking_id).where(BookingEvent.id.in_(ev_ids)))).all():
            evs[e.id] = (e.title, b.title)
    return [DgRow(
        id=d.id, kind=d.kind, entry_date=d.entry_date, hours=d.hours, litres=d.litres, amount=d.amount, result=d.result,
        event_title=evs.get(d.event_id, (None, None))[0], booking_title=evs.get(d.event_id, (None, None))[1], note=d.note, by_name=d.by_name,
        has_photo=bool(d.photo_key), resolved=d.resolved_at is not None, money_entry_id=d.money_entry_id,
    ) for d in entries]


@router.get("/dg", response_model=DgOut)
async def dg(ctx: Ctx = Depends(admin_ctx(Perm.bookings_view))):
    today = datetime.now(ZoneInfo(ctx.tenant.timezone)).date()
    month_start = today.replace(day=1)
    all_rows = list((await ctx.session.execute(select(DgEntry).order_by(DgEntry.entry_date.desc(), DgEntry.created_at.desc()).limit(300))).scalars())
    tests = [d for d in all_rows if d.kind == "test"]
    month = [d for d in all_rows if d.entry_date >= month_start]
    zero = Decimal(0)
    events = [d for d in all_rows if d.kind == "event" and d.litres]
    rows = await _rows(ctx, all_rows[:100])
    titles = {r.id: (r.booking_title or r.event_title or "") for r in rows}
    per_event = [DgPoint(label=(titles.get(d.id) or d.entry_date.strftime("%d %b"))[:18], litres=d.litres) for d in reversed(events[:8])]
    return DgOut(
        last_test=tests[0].entry_date if tests else None,
        last_test_ok=(tests[0].result != "problem") if tests else None,
        next_test_due=(tests[0].entry_date + timedelta(days=DG_TEST_EVERY_DAYS)) if tests else today,
        hours_month=sum((d.hours or zero for d in month if d.kind in ("test", "event")), zero),
        litres_month=sum((d.litres or zero for d in month if d.kind == "event"), zero),
        diesel_amount_month=sum((d.amount or zero for d in month if d.kind == "diesel"), zero),
        open_problems=sum(1 for d in all_rows if (d.kind == "problem" or d.result == "problem") and d.resolved_at is None),
        per_event=per_event,
        log=rows,
    )


@router.post("/dg", response_model=DgRow, status_code=201)
async def add_dg(body: DgIn, ctx: Ctx = Depends(admin_ctx(Perm.bookings_view))):
    tz_today = datetime.now(ZoneInfo(ctx.tenant.timezone)).date()
    d = DgEntry(tenant_id=ctx.tenant_id, kind=body.kind, entry_date=body.entry_date or tz_today, note=body.note,
                by_name=(ctx.user.display_name or ctx.user.name) if ctx.user else None, created_by_id=ctx.id)
    if body.kind == "test":
        if body.meter_start is not None and body.meter_end is not None:
            if body.meter_end < body.meter_start:
                raise bad_request("meter_back", "The end reading is less than the start reading.")
            d.meter_start, d.meter_end, d.hours = body.meter_start, body.meter_end, body.meter_end - body.meter_start
        else:
            d.hours = body.hours
        d.result = body.result or "ok"
    elif body.kind == "event":
        if body.event_id is None:
            raise bad_request("event_needed", "Pick the event.")
        ev = await ctx.session.get(BookingEvent, body.event_id)
        if ev is None:
            raise not_found("event_not_found", "Event not found.")
        d.event_id, d.booking_id, d.hours, d.litres = ev.id, ev.booking_id, body.hours, body.litres
    elif body.kind == "diesel":
        if not body.litres or not body.amount:
            raise bad_request("diesel_needed", "Add the litres and the amount.")
        ctx.require(Perm.money_edit)
        d.litres, d.amount = body.litres, body.amount
        m = MoneyEntry(tenant_id=ctx.tenant_id, direction="out", category="diesel", amount=body.amount, method=body.method,
                       entry_date=d.entry_date, note=f"Diesel {body.litres} L" + (f" · {body.note}" if body.note else ""), created_by_id=ctx.id)
        ctx.session.add(m)
        await ctx.session.flush()
        d.money_entry_id = m.id
    else:
        if not (body.note or "").strip():
            raise bad_request("note_needed", "Say what happened.")
    ctx.session.add(d)
    await ctx.session.flush()
    if (body.kind == "problem" and body.tell_owner) or d.result == "problem":
        notify.admin(ctx.session, ctx.tenant_id, "dg_problem", "DG problem", body.note or "Test run had a problem", ref_type="dg", ref_id=d.id, actor_id=ctx.id)
    if body.kind == "diesel":
        audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="dg.diesel", tenant_id=ctx.tenant_id, entity="dg_entry", entity_id=d.id,
                     data={"litres": str(d.litres), "amount": inr(d.amount)})
    return (await _rows(ctx, [d]))[0]


async def _dg(ctx: Ctx, entry_id: uuid.UUID) -> DgEntry:
    d = await ctx.session.get(DgEntry, entry_id)
    if d is None:
        raise not_found("dg_not_found", "Entry not found.")
    return d


@router.put("/dg/{entry_id}/photo", response_model=DgRow)
async def dg_photo_upload(entry_id: uuid.UUID, file: UploadFile = File(...), ctx: Ctx = Depends(admin_ctx(Perm.bookings_view))):
    d = await _dg(ctx, entry_id)
    d.photo_key = await get_storage().aput(f"tenants/{ctx.tenant_id}/dg/{d.id}.jpg", clean_photo(await file.read(), 1600))
    if d.money_entry_id:
        m = await ctx.session.get(MoneyEntry, d.money_entry_id)
        if m is not None and not m.photo_key:
            m.photo_key = d.photo_key
    return (await _rows(ctx, [d]))[0]


@router.get("/dg/{entry_id}/photo")
async def dg_photo(entry_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.bookings_view))):
    d = await _dg(ctx, entry_id)
    data = await get_storage().aget(d.photo_key) if d.photo_key else None
    if data is None:
        raise not_found("no_photo", "No photo yet.")
    return Response(content=data, media_type="image/jpeg", headers={"Cache-Control": "private, no-store"})


@router.post("/dg/{entry_id}/resolve", response_model=DgRow)
async def dg_resolve(entry_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.bookings_view))):
    d = await _dg(ctx, entry_id)
    d.resolved_at = utcnow()
    return (await _rows(ctx, [d]))[0]
