"""Bill maths, running document numbers, Indian money formatting."""

import uuid
from datetime import date, datetime
from decimal import ROUND_HALF_UP, Decimal
from zoneinfo import ZoneInfo

from sqlalchemy import select, text
from sqlalchemy.ext.asyncio import AsyncSession

from app.models import Booking, BookingEvent, LineItem, Payment, Tenant
from app.schemas.bookings import BillGroup, BillOut, LineItemOut, PaymentOut, Totals

CENT = Decimal("0.01")
ZERO = Decimal("0.00")


def q2(d: Decimal) -> Decimal:
    return Decimal(d).quantize(CENT, rounding=ROUND_HALF_UP)


def line_amount(item: LineItem) -> Decimal:
    return q2(item.quantity * item.unit_price)


def line_tax(item: LineItem) -> Decimal:
    return q2(line_amount(item) * item.tax_rate / 100)


def item_out(item: LineItem) -> LineItemOut:
    return LineItemOut(
        id=item.id,
        event_id=item.event_id,
        category=item.category,
        description=item.description,
        quantity=item.quantity,
        unit=item.unit,
        unit_price=item.unit_price,
        tax_rate=item.tax_rate,
        amount=line_amount(item),
        tax=line_tax(item),
    )


def payment_out(p: Payment) -> PaymentOut:
    return PaymentOut(
        id=p.id,
        kind=p.kind,
        amount=p.amount,
        method=p.method,
        reference=p.reference,
        paid_on=p.paid_on,
        note=p.note,
        receipt_no=p.receipt_no,
        voided=p.voided_at is not None,
        void_reason=p.void_reason,
        created_at=p.created_at,
    )


def totals(booking: Booking, items: list[LineItem], payments: list[Payment]) -> Totals:
    subtotal = sum((line_amount(i) for i in items), ZERO)
    tax = sum((line_tax(i) for i in items), ZERO)
    discount = q2(booking.discount_amount or ZERO)
    total = q2(subtotal + tax - discount)
    received = ZERO
    for p in payments:
        if p.voided_at is None:
            received += -p.amount if p.kind == "refund" else p.amount
    received = q2(received)
    return Totals(subtotal=q2(subtotal), tax_total=q2(tax), discount=discount, total=total, received=received, balance=q2(total - received))


async def load_bill_parts(session: AsyncSession, booking_id: uuid.UUID) -> tuple[list[LineItem], list[Payment]]:
    items = (
        await session.execute(select(LineItem).where(LineItem.booking_id == booking_id).order_by(LineItem.sort_order, LineItem.created_at))
    ).scalars().all()
    payments = (
        await session.execute(select(Payment).where(Payment.booking_id == booking_id).order_by(Payment.paid_on, Payment.created_at))
    ).scalars().all()
    return list(items), list(payments)


def build_bill(tenant: Tenant, booking: Booking, items: list[LineItem], payments: list[Payment]) -> BillOut:
    events: dict[uuid.UUID, BookingEvent] = {e.id: e for e in booking.events}
    groups: list[BillGroup] = []
    for ev in booking.events:
        mine = [i for i in items if i.event_id == ev.id]
        if mine:
            groups.append(BillGroup(event_id=ev.id, title=ev.title, event_date=ev.event_date, items=[item_out(i) for i in mine], subtotal=sum((line_amount(i) for i in mine), ZERO)))
    general = [i for i in items if i.event_id is None or i.event_id not in events]
    if general:
        groups.append(BillGroup(event_id=None, title="General", event_date=None, items=[item_out(i) for i in general], subtotal=sum((line_amount(i) for i in general), ZERO)))
    return BillOut(
        booking_id=booking.id,
        ref=booking.ref,
        title=booking.title,
        customer_name=booking.customer_name,
        invoice_no=booking.invoice_no,
        gst_enabled=bool((tenant.settings or {}).get("gst_enabled", False)),
        groups=groups,
        totals=totals(booking, items, payments),
        payments=[payment_out(p) for p in payments],
    )


# ---------------------------------------------------------------- numbering


def financial_year(day: date) -> str:
    """Indian financial year, April to March: 2026-27."""
    start = day.year if day.month >= 4 else day.year - 1
    return f"{start}-{str(start + 1)[-2:]}"


async def next_number(session: AsyncSession, tenant: Tenant, kind: str) -> str:
    """VV/INV/2026-27/001. Atomic per venue, kind and year (safe with parallel requests)."""
    today = datetime.now(ZoneInfo(tenant.timezone)).date()
    period = financial_year(today)
    n = (
        await session.execute(
            text(
                "insert into doc_counters (tenant_id, kind, period, last) values (:t, :k, :p, 1) "
                "on conflict (tenant_id, kind, period) do update set last = doc_counters.last + 1 returning last"
            ),
            {"t": tenant.id, "k": kind, "p": period},
        )
    ).scalar_one()
    return f"{tenant.code_prefix}/{kind}/{period}/{n:03d}"


# ---------------------------------------------------------------- formatting


def inr(amount: Decimal, symbol: str = "₹") -> str:
    """Indian grouping: 1850000 -> ₹18,50,000 ; paise shown only when not zero."""
    amount = q2(amount)
    sign = "-" if amount < 0 else ""
    whole, _, paise = f"{abs(amount):.2f}".partition(".")
    if len(whole) > 3:
        head, tail = whole[:-3], whole[-3:]
        parts = []
        while len(head) > 2:
            parts.insert(0, head[-2:])
            head = head[:-2]
        if head:
            parts.insert(0, head)
        whole = ",".join(parts + [tail])
    return f"{sign}{symbol}{whole}" + (f".{paise}" if paise != "00" else "")


_ONES = "Zero One Two Three Four Five Six Seven Eight Nine Ten Eleven Twelve Thirteen Fourteen Fifteen Sixteen Seventeen Eighteen Nineteen".split()
_TENS = "_ _ Twenty Thirty Forty Fifty Sixty Seventy Eighty Ninety".split()


def _two(n: int) -> str:
    if n < 20:
        return _ONES[n]
    return _TENS[n // 10] + ("" if n % 10 == 0 else " " + _ONES[n % 10])


def _three(n: int) -> str:
    h, r = divmod(n, 100)
    out = []
    if h:
        out.append(_ONES[h] + " Hundred")
    if r:
        out.append(_two(r))
    return " ".join(out)


def amount_in_words(amount: Decimal) -> str:
    """₹2,05,000.50 -> 'Rupees Two Lakh Five Thousand and Fifty Paise Only' (Indian system)."""
    amount = q2(abs(amount))
    rupees = int(amount)
    paise = int((amount - rupees) * 100)
    parts = []
    crore, rest = divmod(rupees, 10_000_000)
    lakh, rest = divmod(rest, 100_000)
    thousand, rest = divmod(rest, 1000)
    if crore:
        parts.append(amount_in_words(Decimal(crore)).removeprefix("Rupees ").removesuffix(" Only") + " Crore")
    if lakh:
        parts.append(_two(lakh) + " Lakh")
    if thousand:
        parts.append(_two(thousand) + " Thousand")
    if rest:
        parts.append(_three(rest))
    words = " ".join(parts) or "Zero"
    text_ = f"Rupees {words}"
    if paise:
        text_ += f" and {_two(paise)} Paise"
    return text_ + " Only"
