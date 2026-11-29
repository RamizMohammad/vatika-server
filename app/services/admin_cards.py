"""Booking cards (A11 list) and the admin home (A07-A09), built from bookings, bills and payments."""

import uuid
from collections import defaultdict
from datetime import date, datetime, time, timedelta
from decimal import Decimal
from zoneinfo import ZoneInfo

from pydantic import BaseModel
from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.security import utcnow
from app.models import Booking, BookingEvent, Enquiry, LineItem, Payment, Space, Tenant
from app.schemas.bookings import Totals
from app.services.billing import totals

ACTIVE = ("tentative", "confirmed")


class BookingCardOut(BaseModel):
    id: uuid.UUID
    ref: str
    title: str
    customer_name: str
    customer_phone: str | None
    status: str
    start_date: date
    end_date: date
    hold_until: datetime | None
    hold_expired: bool
    events_count: int
    rooms_count: int
    first_event: str | None
    spaces: list[str]
    # Money users only
    total: Decimal | None = None
    received: Decimal | None = None
    balance: Decimal | None = None


async def bill_totals(session: AsyncSession, bookings: list[Booking]) -> dict[uuid.UUID, Totals]:
    ids = [b.id for b in bookings]
    if not ids:
        return {}
    items: dict[uuid.UUID, list[LineItem]] = defaultdict(list)
    pays: dict[uuid.UUID, list[Payment]] = defaultdict(list)
    for i in (await session.execute(select(LineItem).where(LineItem.booking_id.in_(ids)))).scalars():
        items[i.booking_id].append(i)
    for p in (await session.execute(select(Payment).where(Payment.booking_id.in_(ids)))).scalars():
        pays[p.booking_id].append(p)
    return {b.id: totals(b, items[b.id], pays[b.id]) for b in bookings}


async def space_names(session: AsyncSession) -> dict[uuid.UUID, str]:
    return {s.id: s.name for s in (await session.execute(select(Space))).scalars()}


def _hold_expired(b: Booking) -> bool:
    return b.status == "tentative" and b.hold_until is not None and b.hold_until < utcnow()


async def booking_cards(session: AsyncSession, bookings: list[Booking], with_money: bool) -> list[BookingCardOut]:
    names = await space_names(session)
    money = await bill_totals(session, bookings) if with_money else {}
    out = []
    for b in bookings:
        primary = next((c for c in b.contacts if c.is_primary), b.contacts[0] if b.contacts else None)
        spaces: list[str] = []
        for ev in b.events:
            for es in ev.spaces:
                n = names.get(es.space_id)
                if n and n not in spaces:
                    spaces.append(n)
        for rb in b.rooms:
            n = names.get(rb.space_id)
            if n and n not in spaces:
                spaces.append(n)
        t = money.get(b.id)
        out.append(
            BookingCardOut(
                id=b.id,
                ref=b.ref,
                title=b.title,
                customer_name=b.customer_name,
                customer_phone=primary.phone if primary else None,
                status=b.status,
                start_date=b.start_date,
                end_date=b.end_date,
                hold_until=b.hold_until,
                hold_expired=_hold_expired(b),
                events_count=len(b.events),
                rooms_count=max((rb.rooms for rb in b.rooms), default=0),
                first_event=b.events[0].title if b.events else None,
                spaces=spaces,
                total=t.total if t else None,
                received=t.received if t else None,
                balance=t.balance if t else None,
            )
        )
    return out


# ---------------------------------------------------------------- home


class HomeEvent(BaseModel):
    booking_id: uuid.UUID
    event_id: uuid.UUID
    booking_title: str
    event_title: str
    event_type: str
    starts_at: datetime
    ends_at: datetime
    guests: int | None
    spaces: list[str]
    status: str


class NeedsItem(BaseModel):
    kind: str  # hold_ending | balance_due | new_enquiries
    title: str
    booking_id: uuid.UUID | None = None
    amount: Decimal | None = None
    when: datetime | date | None = None
    count: int | None = None


class MoneyMonth(BaseModel):
    received: Decimal
    to_receive: Decimal
    # Hisaab (Phase 6): money out this month, and what is still owed to vendors and staff.
    spent: Decimal | None = None
    to_pay: Decimal | None = None


class MoneyToday(BaseModel):
    came_in: Decimal
    cash_in: Decimal
    went_out: Decimal | None = None


class DueRow(BaseModel):
    booking_id: uuid.UUID
    title: str
    customer_name: str
    customer_phone: str | None
    first_date: date
    balance: Decimal


class HomeOut(BaseModel):
    today: date
    month: MoneyMonth | None = None
    today_money: MoneyToday | None = None
    events_today: list[HomeEvent]
    next_event: HomeEvent | None
    needs: list[NeedsItem]
    new_enquiries: int
    upcoming_bookings: int
    due_this_week: list[DueRow] = []


def _signed(p: Payment) -> Decimal:
    return -p.amount if p.kind == "refund" else p.amount


async def home(session: AsyncSession, tenant: Tenant, with_money: bool) -> HomeOut:
    zone = ZoneInfo(tenant.timezone)
    now = utcnow()
    today = now.astimezone(zone).date()
    day_start = datetime.combine(today, time(0, 0), tzinfo=zone)
    day_end = day_start + timedelta(days=1)
    names = await space_names(session)

    def home_event(ev: BookingEvent, b: Booking) -> HomeEvent:
        return HomeEvent(
            booking_id=b.id, event_id=ev.id, booking_title=b.title, event_title=ev.title, event_type=ev.event_type,
            starts_at=ev.starts_at, ends_at=ev.ends_at, guests=ev.guests,
            spaces=[names[es.space_id] for es in ev.spaces if es.space_id in names], status=b.status,
        )

    rows = (
        await session.execute(
            select(BookingEvent, Booking)
            .join(Booking, Booking.id == BookingEvent.booking_id)
            .where(Booking.status.in_(ACTIVE + ("completed",)), BookingEvent.starts_at < day_end, BookingEvent.ends_at > day_start)
            .order_by(BookingEvent.starts_at)
        )
    ).all()
    events_today = [home_event(ev, b) for ev, b in rows if not _hold_expired(b)]

    nxt = (
        await session.execute(
            select(BookingEvent, Booking)
            .join(Booking, Booking.id == BookingEvent.booking_id)
            .where(Booking.status.in_(ACTIVE), BookingEvent.starts_at >= now)
            .order_by(BookingEvent.starts_at)
            .limit(5)
        )
    ).all()
    next_event = next((home_event(ev, b) for ev, b in nxt if not _hold_expired(b)), None)

    active = list((await session.execute(select(Booking).where(Booking.status.in_(ACTIVE), Booking.end_date >= today))).scalars())
    active = [b for b in active if not _hold_expired(b)]
    new_enquiries = (await session.execute(select(func.count()).select_from(Enquiry).where(Enquiry.status == "new"))).scalar_one()

    needs: list[NeedsItem] = []
    for b in sorted(active, key=lambda x: x.hold_until or now):
        if b.status == "tentative" and b.hold_until and b.hold_until <= now + timedelta(days=2):
            needs.append(NeedsItem(kind="hold_ending", title=b.title, booking_id=b.id, when=b.hold_until))

    out = HomeOut(
        today=today, events_today=events_today, next_event=next_event, needs=needs,
        new_enquiries=new_enquiries, upcoming_bookings=len(active),
    )

    if with_money:
        money = await bill_totals(session, active)
        month_start = today.replace(day=1)
        pays = list((await session.execute(select(Payment).where(Payment.paid_on >= month_start, Payment.voided_at.is_(None)))).scalars())
        out.month = MoneyMonth(
            received=sum((_signed(p) for p in pays), Decimal(0)),
            to_receive=sum((max(t.balance, Decimal(0)) for t in money.values()), Decimal(0)),
        )
        todays = [p for p in pays if p.paid_on == today]
        out.today_money = MoneyToday(
            came_in=sum((_signed(p) for p in todays), Decimal(0)),
            cash_in=sum((_signed(p) for p in todays if p.method == "cash"), Decimal(0)),
        )
        # Hisaab: other money in / out from the day book, vendor and staff dues.
        from app.services import hisaab

        month_rows = [r for r in await hisaab.day_rows(session, month_start, today) if not r.voided]
        month_in, month_out = hisaab.totals_of(month_rows)
        out.month.received = month_in
        out.month.spent = month_out
        sums = await hisaab.vendor_sums(session)
        staff = await hisaab.staff_pay(session, tenant)
        out.month.to_pay = sum((max(b - p, Decimal(0)) for b, p in sums.values()), Decimal(0)) + sum((r.due for r in staff), Decimal(0))
        day_in, day_out = hisaab.totals_of([r for r in month_rows if r.entry_date == today])
        out.today_money.came_in = day_in
        out.today_money.went_out = day_out
        out.today_money.cash_in = sum((r.amount for r in month_rows if r.entry_date == today and r.direction == "in" and r.method == "cash"), Decimal(0))
        week_end = today + timedelta(days=7)
        for b in sorted(active, key=lambda x: x.start_date):
            t = money.get(b.id)
            if t and t.balance > 0 and b.start_date <= week_end:
                primary = next((c for c in b.contacts if c.is_primary), None)
                out.due_this_week.append(
                    DueRow(booking_id=b.id, title=b.title, customer_name=b.customer_name,
                           customer_phone=primary.phone if primary else None, first_date=b.start_date, balance=t.balance)
                )
                out.needs.append(NeedsItem(kind="balance_due", title=b.customer_name, booking_id=b.id, amount=t.balance, when=b.start_date))

    if new_enquiries:
        out.needs.append(NeedsItem(kind="new_enquiries", title="New enquiries", count=new_enquiries))
    out.needs = out.needs[:6]
    return out
