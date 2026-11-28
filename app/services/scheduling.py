"""Clash checks and availability.

* Halls and lawns are single spaces booked by time. Two events clash when their times overlap,
  widened by the venue's set-up buffer (default 60 minutes, `slot_buffer_minutes`).
* Guest rooms are counted stock per night. A booking holds N rooms for each night from
  check-in up to (not including) check-out.
* A booking holds its dates while it is confirmed, or tentative with a hold that has not run out.
  Cancelled bookings and lapsed tentative holds free the dates; no background job is needed.
* Every check takes a per-space advisory lock, so two people booking the same lawn at the same
  moment cannot both succeed.
"""

import uuid
from datetime import date, datetime, time, timedelta
from zoneinfo import ZoneInfo

from sqlalchemy import and_, func, or_, select, text
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import ApiError, bad_request, conflict, not_found
from app.core.security import utcnow
from app.models import Booking, BookingEvent, EventSpace, RoomBlock, Space, Tenant, Worker
from app.schemas.bookings import Clash
from app.services.codes import client_code_expiry, end_of_day

DEFAULT_BUFFER_MINUTES = 60


def venue_setting(tenant: Tenant, key: str, default):
    return (tenant.settings or {}).get(key, default)


def to_instants(day: date, start: time, end: time, tz: str) -> tuple[datetime, datetime]:
    zone = ZoneInfo(tz)
    starts = datetime.combine(day, start, tzinfo=zone)
    ends = datetime.combine(day, end, tzinfo=zone)
    if ends <= starts:  # ends after midnight
        ends += timedelta(days=1)
    return starts, ends


def holds_dates():
    """SQL condition: this booking currently blocks its spaces."""
    now = utcnow()
    return or_(
        Booking.status.in_(("confirmed", "completed")),
        and_(Booking.status == "tentative", or_(Booking.hold_until.is_(None), Booking.hold_until > now)),
    )


async def lock_spaces(session: AsyncSession, space_ids: list[uuid.UUID]) -> None:
    for sid in sorted(set(space_ids)):  # fixed order avoids deadlocks
        await session.execute(text("select pg_advisory_xact_lock(hashtextextended(:k, 0))"), {"k": f"space:{sid}"})


async def load_spaces(session: AsyncSession, space_ids: list[uuid.UUID], kinds: tuple[str, ...]) -> dict[uuid.UUID, Space]:
    if not space_ids:
        return {}
    rows = (await session.execute(select(Space).where(Space.id.in_(space_ids)))).scalars().all()
    found = {s.id: s for s in rows}
    missing = set(space_ids) - set(found)
    if missing:
        raise not_found("space_not_found", "Space not found.")
    wrong = [s.name for s in rows if s.kind not in kinds]
    if wrong:
        raise bad_request("wrong_space_kind", f"Cannot use {', '.join(wrong)} here.")
    inactive = [s.name for s in rows if not s.is_active]
    if inactive:
        raise bad_request("space_inactive", f"{', '.join(inactive)} is switched off.")
    return found


async def find_clashes(
    session: AsyncSession,
    tenant: Tenant,
    space_ids: list[uuid.UUID],
    starts_at: datetime,
    ends_at: datetime,
    exclude_booking_id: uuid.UUID | None = None,
) -> list[Clash]:
    if not space_ids:
        return []
    buffer = timedelta(minutes=int(venue_setting(tenant, "slot_buffer_minutes", DEFAULT_BUFFER_MINUTES)))
    q = (
        select(EventSpace, BookingEvent, Booking, Space)
        .join(BookingEvent, BookingEvent.id == EventSpace.event_id)
        .join(Booking, Booking.id == BookingEvent.booking_id)
        .join(Space, Space.id == EventSpace.space_id)
        .where(
            EventSpace.space_id.in_(space_ids),
            EventSpace.starts_at < ends_at + buffer,
            EventSpace.ends_at > starts_at - buffer,
            holds_dates(),
        )
        .order_by(EventSpace.starts_at)
    )
    if exclude_booking_id:
        q = q.where(Booking.id != exclude_booking_id)
    return [
        Clash(
            space_id=sp.id,
            space_name=sp.name,
            booking_id=b.id,
            booking_ref=b.ref,
            booking_title=b.title,
            event_title=ev.title,
            starts_at=es.starts_at,
            ends_at=es.ends_at,
            status=b.status,
        )
        for es, ev, b, sp in (await session.execute(q)).all()
    ]


async def rooms_booked_per_night(
    session: AsyncSession, space_id: uuid.UUID, start: date, end: date, exclude_booking_id: uuid.UUID | None = None
) -> dict[date, int]:
    """Rooms taken on each night in [start, end)."""
    q = (
        select(RoomBlock)
        .join(Booking, Booking.id == RoomBlock.booking_id)
        .where(RoomBlock.space_id == space_id, RoomBlock.check_in < end, RoomBlock.check_out > start, holds_dates())
    )
    if exclude_booking_id:
        q = q.where(Booking.id != exclude_booking_id)
    nights = {start + timedelta(days=i): 0 for i in range((end - start).days)}
    for rb in (await session.execute(q)).scalars().all():
        for night in nights:
            if rb.check_in <= night < rb.check_out:
                nights[night] += rb.rooms
    return nights


async def check_rooms(
    session: AsyncSession, space: Space, check_in: date, check_out: date, rooms: int, exclude_booking_id: uuid.UUID | None
) -> None:
    booked = await rooms_booked_per_night(session, space.id, check_in, check_out, exclude_booking_id)
    total = space.room_count or 0
    short = [{"date": str(d), "free": max(0, total - n)} for d, n in booked.items() if n + rooms > total]
    if short:
        raise conflict("rooms_full", f"Not enough free rooms in {space.name}.", nights=short)


async def assert_booking_free(session: AsyncSession, tenant: Tenant, booking: Booking) -> None:
    """Re-check every event and room block of a booking (used when confirming or extending a hold)."""
    space_ids = [es.space_id for ev in booking.events for es in ev.spaces] + [rb.space_id for rb in booking.rooms]
    await lock_spaces(session, space_ids)
    clashes: list[Clash] = []
    for ev in booking.events:
        clashes += await find_clashes(session, tenant, [es.space_id for es in ev.spaces], ev.starts_at, ev.ends_at, booking.id)
    if clashes:
        raise space_clash(clashes)
    for rb in booking.rooms:
        space = await session.get(Space, rb.space_id)
        # Count this booking's other blocks for the same rooms too.
        others = sum(o.rooms for o in booking.rooms if o.id != rb.id and o.space_id == rb.space_id and o.check_in < rb.check_out and o.check_out > rb.check_in)
        await check_rooms(session, space, rb.check_in, rb.check_out, rb.rooms + others, booking.id)


def space_clash(clashes: list[Clash]) -> ApiError:
    first = clashes[0]
    return conflict(
        "space_clash",
        f"{first.space_name} is already booked for {first.booking_title} ({first.event_title}).",
        clashes=[c.model_dump(mode="json") for c in clashes],
    )


async def refresh_booking_dates(session: AsyncSession, tenant: Tenant, booking: Booking) -> None:
    """Start/end dates follow the events and rooms. The client code and one-time worker codes follow the end date."""
    tz = tenant.timezone
    starts: list[date] = []
    ends: list[date] = []
    for ev in booking.events:
        starts.append(ev.event_date)
        ends.append(ev.ends_at.astimezone(ZoneInfo(tz)).date())
    for rb in booking.rooms:
        starts.append(rb.check_in)
        ends.append(rb.check_out)
    if not starts:
        return
    booking.start_date = min(starts)
    booking.end_date = max(ends)
    grace = int(venue_setting(tenant, "client_grace_days", 30))
    booking.client_code_expires_at = client_code_expiry(booking.end_date, tz, grace)
    workers = (await session.execute(select(Worker).where(Worker.booking_id == booking.id))).scalars().all()
    for w in workers:
        w.valid_until = end_of_day(booking.end_date, tz)


async def free_and_booked_on(session: AsyncSession, day: date, tz: str) -> tuple[list[str], list[str]]:
    """For the enquiry inbox: which halls/lawns already have an event that day."""
    zone = ZoneInfo(tz)
    start = datetime.combine(day, time(0, 0), tzinfo=zone)
    end = start + timedelta(days=1)
    spaces = (await session.execute(select(Space).where(Space.kind.in_(("hall", "lawn", "other")), Space.is_active))).scalars().all()
    busy_ids = set(
        (
            await session.execute(
                select(func.distinct(EventSpace.space_id))
                .join(BookingEvent, BookingEvent.id == EventSpace.event_id)
                .join(Booking, Booking.id == BookingEvent.booking_id)
                .where(EventSpace.starts_at < end, EventSpace.ends_at > start, holds_dates())
            )
        ).scalars().all()
    )
    return [s.name for s in spaces if s.id not in busy_ids], [s.name for s in spaces if s.id in busy_ids]
