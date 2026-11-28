"""Bookings: the customer's order, its events (hall / lawn by time), rooms (counted per night) and client code."""

import uuid
from datetime import timedelta

from fastapi import APIRouter, Depends, Query
from sqlalchemy import func, select, update
from sqlalchemy.exc import IntegrityError

from app.api.deps import Ctx, admin_ctx
from app.core.config import get_settings
from app.core.db import system_mode
from app.core.errors import bad_request, conflict, forbidden, not_found
from app.core.permissions import Perm
from app.core.security import utcnow
from app.core.text import normalize_phone
from app.models import Booking, BookingContact, BookingEvent, Enquiry, EventSpace, RefreshSession, RoomBlock
from app.schemas.bookings import BookingCreateV2, BookingDetailOut, Clash, EventIn, EventPatch, HoldIn, RoomBlockIn
from app.schemas.venue import (
    BookingOut,
    BookingPatch,
    ClientAccessOut,
    ContactIn,
    ContactOut,
    ShareOut,
)
from app.services import audit, messages
from app.services.admin_cards import BookingCardOut, booking_cards
from app.services.booking_view import booking_detail
from app.services.codes import client_code_expiry, new_client_code
from app.services.scheduling import (
    assert_booking_free,
    check_rooms,
    find_clashes,
    load_spaces,
    lock_spaces,
    refresh_booking_dates,
    space_clash,
    to_instants,
    venue_setting,
)
from app.services.sessions import revoke_all_for

router = APIRouter(prefix="/admin/bookings", tags=["admin: bookings"])


def _grace_days(ctx: Ctx) -> int:
    return int((ctx.tenant.settings or {}).get("client_grace_days", get_settings().default_client_grace_days))


async def _next_ref(ctx: Ctx, year: int) -> str:
    count = (
        await ctx.session.execute(select(func.count()).select_from(Booking).where(Booking.ref.like(f"{ctx.tenant.code_prefix}-{year}-%")))
    ).scalar_one()
    return f"{ctx.tenant.code_prefix}-{year}-{count + 1:03d}"


def _primary(b: Booking) -> BookingContact | None:
    return next((c for c in b.contacts if c.is_primary), b.contacts[0] if b.contacts else None)


def _access(b: Booking, ctx: Ctx) -> ClientAccessOut:
    p = _primary(b)
    text = messages.client_invite(p.name if p else b.customer_name, ctx.tenant.name, b.client_code)
    return ClientAccessOut(
        client_code=b.client_code,
        valid_until=b.client_code_expires_at,
        contacts=[ContactOut.model_validate(c) for c in b.contacts],
        invite=ShareOut(**messages.share(p.phone if p else None, text)),
    )


@router.get("", response_model=list[BookingOut])
async def list_bookings(
    ctx: Ctx = Depends(admin_ctx(Perm.bookings_view)),
    status: str | None = Query(default=None, pattern="^(tentative|confirmed|completed|cancelled)$"),
):
    q = select(Booking).order_by(Booking.start_date)
    if status:
        q = q.where(Booking.status == status)
    return (await ctx.session.execute(q)).scalars().all()


@router.get("/cards", response_model=list[BookingCardOut])
async def booking_cards_list(
    ctx: Ctx = Depends(admin_ctx(Perm.bookings_view)),
    status: str | None = Query(default=None, pattern="^(tentative|confirmed|completed|cancelled)$"),
):
    """A11 Bookings list: one card per booking with events, rooms and (for money users) the balance."""
    q = select(Booking).order_by(Booking.start_date)
    if status:
        q = q.where(Booking.status == status)
    bookings = list((await ctx.session.execute(q)).scalars().all())
    return await booking_cards(ctx.session, bookings, with_money=Perm.money_view in ctx.perms)


@router.post("", response_model=BookingDetailOut, status_code=201)
async def create_booking(body: BookingCreateV2, ctx: Ctx = Depends(admin_ctx(Perm.bookings_create))):
    """One booking with all its events and rooms. Everything is clash-checked; any clash rejects the whole booking."""
    phone = normalize_phone(body.customer_phone)
    first_day = min([e.event_date for e in body.events] + [r.check_in for r in body.rooms] + ([body.start_date] if body.start_date else []))
    async with system_mode(ctx.session, ctx.tenant_id):
        code = await new_client_code(ctx.session, ctx.tenant.code_prefix)
    b = Booking(
        tenant_id=ctx.tenant_id,
        ref=await _next_ref(ctx, first_day.year),
        title=body.title,
        customer_name=body.customer_name,
        status=body.status,
        notes=body.notes,
        start_date=body.start_date or first_day,
        end_date=body.end_date or body.start_date or first_day,
        client_code=code,
        client_code_expires_at=client_code_expiry(body.end_date or body.start_date or first_day, ctx.tenant.timezone, _grace_days(ctx)),
        hold_until=_hold_until(ctx) if body.status == "tentative" else None,
        created_by_id=ctx.id,
        contacts=[BookingContact(tenant_id=ctx.tenant_id, name=body.customer_name, phone=phone, is_primary=True)],
        events=[],
        rooms=[],
    )
    ctx.session.add(b)
    try:
        await ctx.session.flush()
    except IntegrityError as e:
        raise conflict("try_again", "Please try again.") from e
    for i, ev in enumerate(body.events):
        await add_event_to(ctx, b, ev, sort_order=i)
    for rb in body.rooms:
        await add_rooms_to(ctx, b, rb)
    if body.enquiry_id:
        enq = await ctx.session.get(Enquiry, body.enquiry_id)
        if enq:
            enq.status, enq.booking_id = "booked", b.id
    await ctx.session.flush()
    await refresh_booking_dates(ctx.session, ctx.tenant, b)
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="booking.create", tenant_id=ctx.tenant_id, entity="booking", entity_id=b.id)
    return await booking_detail(ctx.session, b)


async def _get(ctx: Ctx, booking_id: uuid.UUID) -> Booking:
    b = await ctx.session.get(Booking, booking_id)
    if b is None:
        raise not_found()
    return b


@router.get("/{booking_id}", response_model=BookingDetailOut)
async def get_booking(booking_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.bookings_view))):
    return await booking_detail(ctx.session, await _get(ctx, booking_id))


@router.patch("/{booking_id}", response_model=BookingDetailOut)
async def edit_booking(booking_id: uuid.UUID, body: BookingPatch, ctx: Ctx = Depends(admin_ctx(Perm.bookings_create))):
    b = await _get(ctx, booking_id)
    data = body.model_dump(exclude_unset=True)
    new_status = data.get("status")
    if new_status == "cancelled":
        ctx.require(Perm.bookings_cancel)
    if new_status == "confirmed" and b.status != "confirmed":
        await assert_booking_free(ctx.session, ctx.tenant, b)  # a lapsed hold may have lost its dates
        b.hold_until = None
    if new_status == "tentative" and b.status != "tentative":
        b.hold_until = _hold_until(ctx)
    for k, v in data.items():
        setattr(b, k, v)
    if b.end_date < b.start_date:
        raise bad_request("bad_dates", "End date is before start date.")
    b.client_code_expires_at = client_code_expiry(b.end_date, ctx.tenant.timezone, _grace_days(ctx))
    await refresh_booking_dates(ctx.session, ctx.tenant, b)  # events and rooms win over typed dates
    await ctx.session.flush()
    await ctx.session.refresh(b)
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="booking.update", tenant_id=ctx.tenant_id, entity="booking", entity_id=b.id, data={"fields": list(data)})
    return await booking_detail(ctx.session, b)


@router.post("/{booking_id}/hold", response_model=BookingDetailOut)
async def extend_hold(booking_id: uuid.UUID, body: HoldIn, ctx: Ctx = Depends(admin_ctx(Perm.bookings_create))):
    """Keep a tentative booking's dates for more days (checks the dates are still free)."""
    b = await _get(ctx, booking_id)
    if b.status != "tentative":
        raise bad_request("not_tentative", "Only tentative bookings have a hold.")
    await assert_booking_free(ctx.session, ctx.tenant, b)
    b.hold_until = utcnow() + timedelta(days=body.days)
    await ctx.session.flush()
    return await booking_detail(ctx.session, b)


# ---------------------------------------------------------------- events


def _hold_until(ctx: Ctx):
    return utcnow() + timedelta(days=int(venue_setting(ctx.tenant, "tentative_hold_days", 7)))


def _own_overlaps(b: Booking, spaces: dict, starts, ends, skip_event_id: uuid.UUID | None) -> list[Clash]:
    """Two events of the same booking may not use the same space at the same time (no buffer here)."""
    out = []
    for ev in b.events:
        if ev.id == skip_event_id or not (starts < ev.ends_at and ends > ev.starts_at):
            continue
        for es in ev.spaces:
            if es.space_id in spaces:
                sp = spaces[es.space_id]
                out.append(Clash(space_id=sp.id, space_name=sp.name, booking_id=b.id, booking_ref=b.ref, booking_title=b.title, event_title=ev.title, starts_at=ev.starts_at, ends_at=ev.ends_at, status=b.status))
    return out


async def _check_event(ctx: Ctx, b: Booking, body: EventIn, skip_event_id: uuid.UUID | None):
    spaces = await load_spaces(ctx.session, body.space_ids, ("hall", "lawn", "other"))
    starts, ends = to_instants(body.event_date, body.start_time, body.end_time, ctx.tenant.timezone)
    await lock_spaces(ctx.session, body.space_ids)
    clashes = await find_clashes(ctx.session, ctx.tenant, body.space_ids, starts, ends, exclude_booking_id=b.id)
    clashes += _own_overlaps(b, spaces, starts, ends, skip_event_id)
    if clashes:
        raise space_clash(clashes)
    return starts, ends


def _space_rows(ctx: Ctx, space_ids: list[uuid.UUID], starts, ends) -> list[EventSpace]:
    return [EventSpace(tenant_id=ctx.tenant_id, space_id=s, starts_at=starts, ends_at=ends) for s in dict.fromkeys(space_ids)]


async def add_event_to(ctx: Ctx, b: Booking, body: EventIn, sort_order: int = 0) -> BookingEvent:
    starts, ends = await _check_event(ctx, b, body, None)
    ev = BookingEvent(
        tenant_id=ctx.tenant_id,
        booking_id=b.id,
        title=body.title,
        event_type=body.event_type,
        event_date=body.event_date,
        start_time=body.start_time,
        end_time=body.end_time,
        starts_at=starts,
        ends_at=ends,
        guests=body.guests,
        notes=body.notes,
        sort_order=sort_order,
        spaces=_space_rows(ctx, body.space_ids, starts, ends),
    )
    b.events.append(ev)
    await ctx.session.flush()
    return ev


async def _event(ctx: Ctx, b: Booking, event_id: uuid.UUID) -> BookingEvent:
    ev = next((e for e in b.events if e.id == event_id), None)
    if ev is None:
        raise not_found("event_not_found", "Event not found.")
    return ev


@router.post("/{booking_id}/events", response_model=BookingDetailOut, status_code=201)
async def add_event(booking_id: uuid.UUID, body: EventIn, ctx: Ctx = Depends(admin_ctx(Perm.bookings_create))):
    b = await _get(ctx, booking_id)
    await add_event_to(ctx, b, body, sort_order=len(b.events))
    await refresh_booking_dates(ctx.session, ctx.tenant, b)
    return await booking_detail(ctx.session, b)


@router.patch("/{booking_id}/events/{event_id}", response_model=BookingDetailOut)
async def edit_event(booking_id: uuid.UUID, event_id: uuid.UUID, body: EventPatch, ctx: Ctx = Depends(admin_ctx(Perm.bookings_create))):
    b = await _get(ctx, booking_id)
    ev = await _event(ctx, b, event_id)
    merged = EventIn(
        title=body.title or ev.title,
        event_type=body.event_type or ev.event_type,
        event_date=body.event_date or ev.event_date,
        start_time=body.start_time or ev.start_time,
        end_time=body.end_time or ev.end_time,
        guests=body.guests if body.guests is not None else ev.guests,
        notes=body.notes if body.notes is not None else ev.notes,
        space_ids=body.space_ids if body.space_ids is not None else [s.space_id for s in ev.spaces],
    )
    starts, ends = await _check_event(ctx, b, merged, ev.id)
    for field in ("title", "event_type", "event_date", "start_time", "end_time", "guests", "notes"):
        setattr(ev, field, getattr(merged, field))
    ev.starts_at, ev.ends_at = starts, ends
    ev.spaces.clear()
    await ctx.session.flush()
    ev.spaces.extend(_space_rows(ctx, merged.space_ids, starts, ends))
    await ctx.session.flush()
    await refresh_booking_dates(ctx.session, ctx.tenant, b)
    return await booking_detail(ctx.session, b)


@router.delete("/{booking_id}/events/{event_id}", response_model=BookingDetailOut)
async def delete_event(booking_id: uuid.UUID, event_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.bookings_create))):
    b = await _get(ctx, booking_id)
    ev = await _event(ctx, b, event_id)
    b.events.remove(ev)
    await ctx.session.flush()
    await refresh_booking_dates(ctx.session, ctx.tenant, b)
    return await booking_detail(ctx.session, b)


# ---------------------------------------------------------------- rooms


async def add_rooms_to(ctx: Ctx, b: Booking, body: RoomBlockIn) -> RoomBlock:
    spaces = await load_spaces(ctx.session, [body.space_id], ("rooms",))
    space = spaces[body.space_id]
    await lock_spaces(ctx.session, [space.id])
    mine = sum(r.rooms for r in b.rooms if r.space_id == space.id and r.check_in < body.check_out and r.check_out > body.check_in)
    await check_rooms(ctx.session, space, body.check_in, body.check_out, body.rooms + mine, exclude_booking_id=b.id)
    rb = RoomBlock(tenant_id=ctx.tenant_id, booking_id=b.id, **body.model_dump())
    b.rooms.append(rb)
    await ctx.session.flush()
    return rb


@router.post("/{booking_id}/rooms", response_model=BookingDetailOut, status_code=201)
async def add_rooms(booking_id: uuid.UUID, body: RoomBlockIn, ctx: Ctx = Depends(admin_ctx(Perm.bookings_create))):
    b = await _get(ctx, booking_id)
    await add_rooms_to(ctx, b, body)
    await refresh_booking_dates(ctx.session, ctx.tenant, b)
    return await booking_detail(ctx.session, b)


@router.delete("/{booking_id}/rooms/{block_id}", response_model=BookingDetailOut)
async def delete_rooms(booking_id: uuid.UUID, block_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.bookings_create))):
    b = await _get(ctx, booking_id)
    rb = next((r for r in b.rooms if r.id == block_id), None)
    if rb is None:
        raise not_found()
    b.rooms.remove(rb)
    await ctx.session.flush()
    await refresh_booking_dates(ctx.session, ctx.tenant, b)
    return await booking_detail(ctx.session, b)


@router.get("/{booking_id}/client-access", response_model=ClientAccessOut)
async def client_access(booking_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.bookings_view))):
    return _access(await _get(ctx, booking_id), ctx)


@router.post("/{booking_id}/contacts", response_model=ClientAccessOut, status_code=201)
async def add_contact(booking_id: uuid.UUID, body: ContactIn, ctx: Ctx = Depends(admin_ctx(Perm.bookings_create))):
    b = await _get(ctx, booking_id)
    phone = normalize_phone(body.phone)
    if any(c.phone == phone for c in b.contacts):
        raise conflict("contact_exists", "This number is already on the booking.")
    if len(b.contacts) >= 6:
        raise bad_request("too_many_contacts", "A booking can have up to 6 family numbers.")
    b.contacts.append(BookingContact(tenant_id=ctx.tenant_id, name=body.name, phone=phone))
    await ctx.session.flush()
    await ctx.session.refresh(b)
    return _access(b, ctx)


@router.delete("/{booking_id}/contacts/{contact_id}", response_model=ClientAccessOut)
async def remove_contact(booking_id: uuid.UUID, contact_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.bookings_create))):
    b = await _get(ctx, booking_id)
    c = next((c for c in b.contacts if c.id == contact_id), None)
    if c is None:
        raise not_found()
    if c.is_primary:
        raise forbidden("primary_contact", "The main contact cannot be removed.")
    b.contacts.remove(c)
    # Sign out sessions opened with this number.
    await ctx.session.execute(
        update(RefreshSession).where(RefreshSession.contact_id == contact_id, RefreshSession.revoked_at.is_(None)).values(revoked_at=utcnow())
    )
    await ctx.session.flush()
    await ctx.session.refresh(b)
    return _access(b, ctx)


@router.post("/{booking_id}/client-code/new", response_model=ClientAccessOut)
async def new_client_code_for(booking_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.bookings_create))):
    b = await _get(ctx, booking_id)
    async with system_mode(ctx.session, ctx.tenant_id):
        b.client_code = await new_client_code(ctx.session, ctx.tenant.code_prefix)
    await revoke_all_for(ctx.session, "client", b.id)
    await ctx.session.flush()
    await ctx.session.refresh(b)
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="booking.new_client_code", tenant_id=ctx.tenant_id, entity="booking", entity_id=b.id)
    return _access(b, ctx)

