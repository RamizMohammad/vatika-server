"""
Hisaab sums (Phase 6). Money comes in as booking payments (payments table) and other money entries;
it goes out as money entries (vendor and staff payments, diesel ...) and booking refunds.
Vendor payments settle the oldest unpaid bills first. Staff pay is worked out from the worker's
pay (monthly, per day, per event or fixed) minus what was paid or given as advance.
"""

import uuid
from collections import defaultdict
from datetime import date, datetime, timedelta
from decimal import Decimal
from zoneinfo import ZoneInfo

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.security import utcnow
from app.models import Booking, MoneyEntry, Payment, Tenant, Vendor, VendorBill, Worker
from app.schemas.hisaab import BillRow, DayRow, DueBooking, DuesOut, LedgerRow, StaffPayRow, VendorOut
from app.services.admin_cards import bill_totals

ZERO = Decimal("0.00")
CATEGORY_TITLES = {
    "vendor_payment": "Vendor payment", "staff_pay": "Staff pay", "staff_advance": "Staff advance",
    "diesel": "Diesel", "electricity": "Electricity", "repairs": "Repairs", "groceries": "Groceries",
    "cleaning": "Cleaning", "other_out": "Other", "room_rent": "Room rent", "other_in": "Other",
}


def today_for(t: Tenant) -> date:
    return utcnow().astimezone(ZoneInfo(t.timezone)).date()


def signed_payment(p: Payment) -> Decimal:
    return -p.amount if p.kind == "refund" else p.amount


# ---------------------------------------------------------------- day book


async def day_rows(session: AsyncSession, start: date, end: date, include_voided: bool = True) -> list[DayRow]:
    pays = (
        await session.execute(
            select(Payment, Booking).join(Booking, Booking.id == Payment.booking_id).where(Payment.paid_on >= start, Payment.paid_on <= end)
        )
    ).all()
    entries = list((await session.execute(select(MoneyEntry).where(MoneyEntry.entry_date >= start, MoneyEntry.entry_date <= end))).scalars())
    vendor_ids = {e.vendor_id for e in entries if e.vendor_id}
    worker_ids = {e.worker_id for e in entries if e.worker_id}
    booking_ids = {e.booking_id for e in entries if e.booking_id}
    vendors = {v.id: v.name for v in (await session.execute(select(Vendor).where(Vendor.id.in_(vendor_ids)))).scalars()} if vendor_ids else {}
    workers = {w.id: w.name for w in (await session.execute(select(Worker).where(Worker.id.in_(worker_ids)))).unique().scalars()} if worker_ids else {}
    bookings = {b.id: b.title for b in (await session.execute(select(Booking).where(Booking.id.in_(booking_ids)))).scalars()} if booking_ids else {}

    rows: list[DayRow] = []
    for p, b in pays:
        rows.append(DayRow(
            id=p.id, source="payment", direction="out" if p.kind == "refund" else "in", category=p.kind,
            title=b.customer_name, method=p.method, amount=p.amount, entry_date=p.paid_on,
            booking_id=b.id, booking_title=b.title, voided=p.voided_at is not None, note=p.note,
        ))
    for e in entries:
        title = vendors.get(e.vendor_id) or workers.get(e.worker_id) or CATEGORY_TITLES.get(e.category, e.category)
        rows.append(DayRow(
            id=e.id, source="entry", direction=e.direction, category=e.category, title=title, method=e.method,
            amount=e.amount, entry_date=e.entry_date, booking_id=e.booking_id, booking_title=bookings.get(e.booking_id),
            has_photo=bool(e.photo_key), voided=e.voided_at is not None, note=e.note,
        ))
    if not include_voided:
        rows = [r for r in rows if not r.voided]
    rows.sort(key=lambda r: (r.entry_date, r.direction), reverse=True)
    return rows


def totals_of(rows: list[DayRow]) -> tuple[Decimal, Decimal]:
    came_in = sum((r.amount for r in rows if not r.voided and r.direction == "in"), ZERO)
    went_out = sum((r.amount for r in rows if not r.voided and r.direction == "out"), ZERO)
    return came_in, went_out


async def cash_in_hand(session: AsyncSession, upto: date) -> Decimal:
    """All cash ever received minus all cash paid out, up to and including [upto]."""
    cash = ZERO
    for p in (await session.execute(select(Payment).where(Payment.method == "cash", Payment.voided_at.is_(None), Payment.paid_on <= upto))).scalars():
        cash += signed_payment(p)
    for e in (await session.execute(select(MoneyEntry).where(MoneyEntry.method == "cash", MoneyEntry.voided_at.is_(None), MoneyEntry.entry_date <= upto))).scalars():
        cash += e.amount if e.direction == "in" else -e.amount
    return cash


# ---------------------------------------------------------------- customers


async def customer_dues(session: AsyncSession, t: Tenant) -> DuesOut:
    today = today_for(t)
    bookings = list((await session.execute(select(Booking).where(Booking.status.in_(("tentative", "confirmed", "completed"))))).scalars())
    money = await bill_totals(session, bookings)
    rows: list[DueBooking] = []
    for b in bookings:
        tot = money.get(b.id)
        if tot is None or tot.total <= 0:
            continue
        primary = next((c for c in b.contacts if c.is_primary), b.contacts[0] if b.contacts else None)
        overdue = (today - b.start_date).days if tot.balance > 0 and b.start_date < today else 0
        rows.append(DueBooking(
            booking_id=b.id, ref=b.ref, title=b.title, customer_name=b.customer_name, customer_phone=primary.phone if primary else None,
            status=b.status, start_date=b.start_date, end_date=b.end_date, total=tot.total, received=tot.received,
            balance=tot.balance, overdue_days=max(overdue, 0),
        ))
    rows.sort(key=lambda r: (r.balance <= 0, r.start_date))
    owing = [r for r in rows if r.balance > 0]
    week = today + timedelta(days=7)
    return DuesOut(
        total=sum((r.balance for r in owing), ZERO),
        bookings=len(owing),
        due_this_week=sum((r.balance for r in owing if r.start_date <= week), ZERO),
        rows=rows,
    )


# ---------------------------------------------------------------- vendors


async def vendor_sums(session: AsyncSession, vendor_ids: list[uuid.UUID] | None = None) -> dict[uuid.UUID, tuple[Decimal, Decimal]]:
    """vendor_id -> (bills, paid), not counting voided lines."""
    bills: dict[uuid.UUID, Decimal] = defaultdict(lambda: ZERO)
    paid: dict[uuid.UUID, Decimal] = defaultdict(lambda: ZERO)
    qb = select(VendorBill).where(VendorBill.voided_at.is_(None))
    qp = select(MoneyEntry).where(MoneyEntry.voided_at.is_(None), MoneyEntry.category == "vendor_payment")
    if vendor_ids is not None:
        qb = qb.where(VendorBill.vendor_id.in_(vendor_ids))
        qp = qp.where(MoneyEntry.vendor_id.in_(vendor_ids))
    for x in (await session.execute(qb)).scalars():
        bills[x.vendor_id] += x.amount
    for e in (await session.execute(qp)).scalars():
        if e.vendor_id:
            paid[e.vendor_id] += e.amount
    keys = set(bills) | set(paid)
    return {k: (bills[k], paid[k]) for k in keys}


def vendor_out(v: Vendor, sums: dict[uuid.UUID, tuple[Decimal, Decimal]]) -> VendorOut:
    bills, paid = sums.get(v.id, (ZERO, ZERO))
    return VendorOut(id=v.id, name=v.name, work=v.work, phone=v.phone, notes=v.notes, is_active=v.is_active, bills=bills, paid=paid, to_pay=bills - paid)


async def vendor_account(session: AsyncSession, v: Vendor) -> tuple[list[BillRow], list[LedgerRow]]:
    bills = list((await session.execute(select(VendorBill).where(VendorBill.vendor_id == v.id).order_by(VendorBill.bill_date, VendorBill.created_at))).scalars())
    pays = list((await session.execute(
        select(MoneyEntry).where(MoneyEntry.vendor_id == v.id, MoneyEntry.category == "vendor_payment").order_by(MoneyEntry.entry_date, MoneyEntry.created_at)
    )).scalars())
    booking_ids = {b.booking_id for b in bills if b.booking_id}
    titles = {b.id: b.title for b in (await session.execute(select(Booking).where(Booking.id.in_(booking_ids)))).scalars()} if booking_ids else {}

    # Oldest bills are settled first.
    left = sum((p.amount for p in pays if p.voided_at is None), ZERO)
    bill_rows: list[BillRow] = []
    for b in bills:
        unpaid = ZERO
        if b.voided_at is None:
            used = min(left, b.amount)
            left -= used
            unpaid = b.amount - used
        bill_rows.append(BillRow(
            id=b.id, bill_date=b.bill_date, description=b.description, amount=b.amount, unpaid=unpaid,
            booking_id=b.booking_id, booking_title=titles.get(b.booking_id), has_photo=bool(b.photo_key), voided=b.voided_at is not None,
        ))

    lines: list[tuple[date, datetime, LedgerRow]] = []
    for b in bills:
        line = f"Bill · {titles[b.booking_id]} · {b.description}" if b.booking_id in titles else f"Bill · {b.description}"
        lines.append((b.bill_date, b.created_at, LedgerRow(id=b.id, kind="bill", entry_date=b.bill_date, line=line, amount=b.amount, balance=ZERO, has_photo=bool(b.photo_key), voided=b.voided_at is not None)))
    for p in pays:
        line = f"Paid · {p.note}" if p.note else "Paid"
        lines.append((p.entry_date, p.created_at, LedgerRow(id=p.id, kind="payment", entry_date=p.entry_date, line=line, amount=p.amount, balance=ZERO, method=p.method, has_photo=bool(p.photo_key), voided=p.voided_at is not None)))
    lines.sort(key=lambda x: (x[0], x[1]))
    bal = ZERO
    ledger: list[LedgerRow] = []
    for _, _, row in lines:
        if not row.voided:
            bal += row.amount if row.kind == "bill" else -row.amount
        row.balance = bal
        ledger.append(row)
    ledger.reverse()
    return bill_rows, ledger


# ---------------------------------------------------------------- staff pay


def _months_between(a: date, b: date) -> int:
    """Whole months from a's month up to and including b's month (0 if b is before a)."""
    n = (b.year - a.year) * 12 + (b.month - a.month) + 1
    return max(n, 0)


def _month_label(start: date, add: int) -> str:
    y = start.year + (start.month - 1 + add) // 12
    m = (start.month - 1 + add) % 12 + 1
    return date(y, m, 1).strftime("%b %Y")


async def staff_pay(session: AsyncSession, t: Tenant, worker_ids: list[uuid.UUID] | None = None) -> list[StaffPayRow]:
    zone = ZoneInfo(t.timezone)
    today = today_for(t)
    q = select(Worker).where(Worker.pay_amount.is_not(None), Worker.pay_amount > 0)
    if worker_ids is not None:
        q = q.where(Worker.id.in_(worker_ids))
    workers = list((await session.execute(q)).unique().scalars())
    if not workers:
        return []
    paid: dict[uuid.UUID, Decimal] = defaultdict(lambda: ZERO)
    adv: dict[uuid.UUID, Decimal] = defaultdict(lambda: ZERO)
    for e in (await session.execute(
        select(MoneyEntry).where(MoneyEntry.voided_at.is_(None), MoneyEntry.worker_id.in_([w.id for w in workers]), MoneyEntry.category.in_(("staff_pay", "staff_advance")))
    )).scalars():
        (adv if e.category == "staff_advance" else paid)[e.worker_id] += e.amount
    booking_ids = {w.booking_id for w in workers if w.booking_id}
    bookings = {b.id: b for b in (await session.execute(select(Booking).where(Booking.id.in_(booking_ids)))).scalars()} if booking_ids else {}

    rows: list[StaffPayRow] = []
    for w in workers:
        amount = w.pay_amount
        unit = w.pay_unit or ("per_month" if w.employment_type == "full_time" else "fixed")
        paid_till = None
        b = bookings.get(w.booking_id)
        if unit == "per_month":
            start = w.created_at.astimezone(zone).date().replace(day=1)
            # Salary for a month is due once the month is over.
            last_month = today.replace(day=1) - timedelta(days=1)
            units = _months_between(start, last_month) if last_month >= start else 0
            covered = int((paid[w.id] + adv[w.id]) // amount) if amount else 0
            if covered > 0:
                paid_till = _month_label(start, covered - 1)
        elif unit == "per_day":
            if b:
                units = (b.end_date - b.start_date).days + 1
            else:
                first = w.created_at.astimezone(zone).date()
                last = w.valid_until.astimezone(zone).date() if w.valid_until else today
                units = max((min(last, today) - first).days + 1, 1)
        else:  # per_event, fixed
            units = 1
        earned = amount * units
        due = earned - paid[w.id] - adv[w.id]
        rows.append(StaffPayRow(
            worker_id=w.id, name=w.name, employment_type=w.employment_type, department=w.department.name if w.department else None,
            has_photo=bool(w.photo_key), pay_amount=amount, pay_unit=unit, units=units, earned=earned, paid=paid[w.id],
            advance=adv[w.id], due=max(due, ZERO), paid_till=paid_till, booking_title=b.title if b else None,
        ))
    rows.sort(key=lambda r: (r.due <= 0, r.name))
    return rows
