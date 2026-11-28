"""Calendar (screen 9) and the rooms view (screen 73)."""

import uuid
from datetime import date, datetime, time, timedelta
from zoneinfo import ZoneInfo

from fastapi import APIRouter, Depends, Query
from sqlalchemy import select

from app.api.deps import Ctx, admin_ctx
from app.core.errors import bad_request
from app.core.permissions import Perm
from app.models import Booking, BookingEvent, EventSpace, RoomBlock, Space
from app.schemas.bookings import AvailabilityOut, CheckOut, DayOut, RoomNightBooking, RoomNightOut, SlotOut
from app.services.scheduling import find_clashes, holds_dates, load_spaces, to_instants

router = APIRouter(prefix="/admin/availability", tags=["admin: calendar"])


@router.get("", response_model=AvailabilityOut)
async def calendar(
    start: date,
    end: date,
    ctx: Ctx = Depends(admin_ctx(Perm.bookings_view)),
    include_lapsed: bool = Query(default=False, description="Also show tentative bookings whose hold ran out"),
):
    """Every hall/lawn slot and the rooms count for each day from start to end (both included, max 92 days)."""
    if end < start or (end - start).days > 92:
        raise bad_request("bad_range", "Choose up to 3 months.")
    zone = ZoneInfo(ctx.tenant.timezone)
    lo = datetime.combine(start, time(0, 0), tzinfo=zone)
    hi = datetime.combine(end + timedelta(days=1), time(0, 0), tzinfo=zone)

    q = (
        select(EventSpace, BookingEvent, Booking)
        .join(BookingEvent, BookingEvent.id == EventSpace.event_id)
        .join(Booking, Booking.id == BookingEvent.booking_id)
        .where(EventSpace.starts_at < hi, EventSpace.ends_at > lo, Booking.status != "cancelled")
        .order_by(EventSpace.starts_at)
    )
    if not include_lapsed:
        q = q.where(holds_dates())
    slots_by_day: dict[date, list[SlotOut]] = {start + timedelta(days=i): [] for i in range((end - start).days + 1)}
    for es, ev, b in (await ctx.session.execute(q)).all():
        slot = SlotOut(
            space_id=es.space_id,
            booking_id=b.id,
            booking_ref=b.ref,
            booking_title=b.title,
            event_id=ev.id,
            event_title=ev.title,
            starts_at=es.starts_at,
            ends_at=es.ends_at,
            status=b.status,
            hold_until=b.hold_until,
        )
        day = es.starts_at.astimezone(zone).date()
        last = (es.ends_at - timedelta(seconds=1)).astimezone(zone).date()
        while day <= last:  # an event past midnight shows on both days
            if day in slots_by_day:
                slots_by_day[day].append(slot)
            day += timedelta(days=1)

    room_spaces = (await ctx.session.execute(select(Space).where(Space.kind == "rooms", Space.is_active))).scalars().all()
    block_rows = (
        await ctx.session.execute(
            select(RoomBlock, Booking)
            .join(Booking, Booking.id == RoomBlock.booking_id)
            .where(RoomBlock.check_in <= end, RoomBlock.check_out > start, holds_dates())
        )
    ).all()
    blocks = [rb for rb, _ in block_rows]
    owner = {rb.id: b for rb, b in block_rows}

    days = []
    for day, slots in slots_by_day.items():
        rooms = []
        for sp in room_spaces:
            tonight = [rb for rb in blocks if rb.space_id == sp.id and rb.check_in <= day < rb.check_out]
            booked = sum(rb.rooms for rb in tonight)
            total = sp.room_count or 0
            who = [
                RoomNightBooking(booking_id=owner[rb.id].id, title=owner[rb.id].title, customer_name=owner[rb.id].customer_name, rooms=rb.rooms)
                for rb in tonight
            ]
            rooms.append(RoomNightOut(space_id=sp.id, total=total, booked=booked, free=max(0, total - booked), bookings=who))
        days.append(DayOut(date=day, slots=slots, rooms=rooms))
    return AvailabilityOut(start=start, end=end, days=days)


@router.get("/check", response_model=CheckOut)
async def check(
    event_date: date,
    start_time: time,
    end_time: time,
    space_ids: list[uuid.UUID] = Query(...),
    exclude_booking_id: uuid.UUID | None = None,
    ctx: Ctx = Depends(admin_ctx(Perm.bookings_view)),
):
    """Quick 'is it free?' while filling the booking form."""
    await load_spaces(ctx.session, space_ids, ("hall", "lawn", "other"))
    starts, ends = to_instants(event_date, start_time, end_time, ctx.tenant.timezone)
    clashes = await find_clashes(ctx.session, ctx.tenant, space_ids, starts, ends, exclude_booking_id)
    return CheckOut(free=not clashes, clashes=clashes)
