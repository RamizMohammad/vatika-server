"""A46 reports: one JSON shape (figures, bars, table) shown in the app, and the same table as Excel / PDF."""

import io
from collections import defaultdict
from datetime import date, timedelta
from decimal import Decimal

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.models import Booking, MoneyEntry, Payment, Tenant, Vendor, VendorBill
from app.schemas.hisaab import Bar, Figure, ReportOut
from app.services import hisaab
from app.services.admin_cards import bill_totals
from app.services.billing import inr

ZERO = hisaab.ZERO
TITLES = {
    "income_expenses": "Income and expenses",
    "profit_per_event": "Profit per event",
    "customer_dues": "Customer dues",
    "vendor_dues": "Vendor dues",
    "staff_payments": "Staff payments",
    "bookings": "Bookings",
    "day_book": "Day book",
    "dg_diesel": "DG and diesel",
}
KIND_WORDS = {"advance": "Advance", "installment": "Part payment", "final": "Final", "refund": "Refund"}


def _d(d: date) -> str:
    return d.strftime("%d %b %Y")


def _buckets(start: date, end: date) -> tuple[str, list[tuple[str, date, date]]]:
    """Daily bars for up to a month, monthly bars for longer periods."""
    if (end - start).days <= 31:
        out, d = [], start
        while d <= end:
            out.append((d.strftime("%d"), d, d))
            d += timedelta(days=1)
        return "day", out
    out, d = [], start.replace(day=1)
    while d <= end:
        nxt = (d + timedelta(days=32)).replace(day=1)
        out.append((d.strftime("%b"), max(d, start), min(nxt - timedelta(days=1), end)))
        d = nxt
    return "month", out


async def build(session: AsyncSession, t: Tenant, kind: str, start: date, end: date) -> ReportOut:
    r = ReportOut(kind=kind, title=TITLES.get(kind, kind), start=start, end=end, figures=[], bars=[], columns=[], rows=[])

    if kind in ("income_expenses", "day_book", "dg_diesel"):
        rows = [x for x in await hisaab.day_rows(session, start, end) if not x.voided]
        if kind == "dg_diesel":
            rows = [x for x in rows if x.category == "diesel"]
        came_in, went_out = hisaab.totals_of(rows)
        if kind == "dg_diesel":
            r.figures = [Figure(label="Diesel bought", value=inr(went_out)), Figure(label="Entries", value=str(len(rows))),
                         Figure(label="Per day", value=inr(went_out / max((end - start).days + 1, 1)))]
        else:
            r.figures = [Figure(label="Came in", value=inr(came_in)), Figure(label="Went out", value=inr(went_out)), Figure(label="Left", value=inr(came_in - went_out))]
        _, buckets = _buckets(start, end)
        for label, a, b in buckets:
            inside = [x for x in rows if a <= x.entry_date <= b]
            i, o = hisaab.totals_of(inside)
            r.bars.append(Bar(label=label, value=i if kind != "dg_diesel" else o, value2=o if kind == "income_expenses" else None))
        r.columns = ["Date", "What", "For", "Paid by", "In", "Out"]
        for x in sorted(rows, key=lambda y: y.entry_date):
            what = KIND_WORDS.get(x.category) or hisaab.CATEGORY_TITLES.get(x.category, x.category)
            r.rows.append([_d(x.entry_date), f"{what} · {x.title}", x.booking_title or "", x.method.upper(),
                           inr(x.amount) if x.direction == "in" else "", inr(x.amount) if x.direction == "out" else ""])
        return r

    if kind == "profit_per_event":
        bookings = list((await session.execute(
            select(Booking).where(Booking.status.in_(("confirmed", "completed")), Booking.start_date <= end, Booking.end_date >= start).order_by(Booking.start_date)
        )).scalars())
        ids = [b.id for b in bookings]
        got: dict = defaultdict(lambda: ZERO)
        cost: dict = defaultdict(lambda: ZERO)
        if ids:
            for p in (await session.execute(select(Payment).where(Payment.booking_id.in_(ids), Payment.voided_at.is_(None)))).scalars():
                got[p.booking_id] += hisaab.signed_payment(p)
            for e in (await session.execute(select(MoneyEntry).where(MoneyEntry.booking_id.in_(ids), MoneyEntry.voided_at.is_(None), MoneyEntry.direction == "out"))).scalars():
                cost[e.booking_id] += e.amount
            # Vendor bills tied to a booking count as its cost even before they are paid; their payments are not counted twice.
            for vb in (await session.execute(select(VendorBill).where(VendorBill.booking_id.in_(ids), VendorBill.voided_at.is_(None)))).scalars():
                cost[vb.booking_id] += vb.amount
            for e in (await session.execute(select(MoneyEntry).where(MoneyEntry.booking_id.in_(ids), MoneyEntry.voided_at.is_(None), MoneyEntry.category == "vendor_payment"))).scalars():
                cost[e.booking_id] -= e.amount
        r.columns = ["Booking", "Dates", "Received", "Costs", "Profit"]
        total_p = ZERO
        for b in bookings:
            p = got[b.id] - cost[b.id]
            total_p += p
            r.rows.append([f"{b.ref} · {b.title}", f"{_d(b.start_date)}", inr(got[b.id]), inr(cost[b.id]), inr(p)])
            r.bars.append(Bar(label=b.title[:12], value=p))
        r.bars = sorted(r.bars, key=lambda x: x.value, reverse=True)[:8]
        r.figures = [Figure(label="Events", value=str(len(bookings))), Figure(label="Profit", value=inr(total_p)),
                     Figure(label="Per event", value=inr(total_p / len(bookings)) if bookings else inr(ZERO))]
        return r

    if kind == "customer_dues":
        dues = await hisaab.customer_dues(session, t)
        owing = [x for x in dues.rows if x.balance > 0]
        r.figures = [Figure(label="To receive", value=inr(dues.total)), Figure(label="Bookings", value=str(dues.bookings)),
                     Figure(label="Overdue", value=inr(sum((x.balance for x in owing if x.overdue_days > 0), ZERO)))]
        r.columns = ["Booking", "Customer", "First date", "Total", "Received", "Due"]
        for x in owing:
            r.rows.append([f"{x.ref} · {x.title}", x.customer_name, _d(x.start_date), inr(x.total), inr(x.received), inr(x.balance)])
            r.bars.append(Bar(label=x.customer_name[:12], value=x.balance))
        r.bars = r.bars[:8]
        return r

    if kind == "vendor_dues":
        vendors = list((await session.execute(select(Vendor).order_by(Vendor.name))).scalars())
        sums = await hisaab.vendor_sums(session)
        outs = [hisaab.vendor_out(v, sums) for v in vendors]
        r.figures = [Figure(label="To pay", value=inr(sum((max(v.to_pay, ZERO) for v in outs), ZERO))),
                     Figure(label="Bills", value=inr(sum((v.bills for v in outs), ZERO))), Figure(label="Paid", value=inr(sum((v.paid for v in outs), ZERO)))]
        r.columns = ["Vendor", "Work", "Bills", "Paid", "To pay"]
        for v in outs:
            r.rows.append([v.name, v.work or "", inr(v.bills), inr(v.paid), inr(v.to_pay)])
            if v.to_pay > 0:
                r.bars.append(Bar(label=v.name[:12], value=v.to_pay))
        return r

    if kind == "staff_payments":
        rows = await hisaab.staff_pay(session, t)
        paid_in_period = [x for x in await hisaab.day_rows(session, start, end) if not x.voided and x.category in ("staff_pay", "staff_advance")]
        _, out = hisaab.totals_of(paid_in_period)
        r.figures = [Figure(label="Paid in period", value=inr(out)), Figure(label="To pay now", value=inr(sum((x.due for x in rows), ZERO))),
                     Figure(label="People", value=str(len(rows)))]
        r.columns = ["Name", "Type", "Pay", "Earned", "Paid", "Advance", "Due"]
        for x in rows:
            r.rows.append([x.name, "Full-time" if x.employment_type == "full_time" else "One-time", f"{inr(x.pay_amount)} {x.pay_unit.replace('_', ' ')}",
                           inr(x.earned), inr(x.paid), inr(x.advance), inr(x.due)])
            if x.due > 0:
                r.bars.append(Bar(label=x.name[:12], value=x.due))
        r.bars = r.bars[:8]
        return r

    if kind == "bookings":
        bookings = list((await session.execute(
            select(Booking).where(Booking.start_date <= end, Booking.end_date >= start).order_by(Booking.start_date)
        )).scalars())
        money = await bill_totals(session, bookings)
        value = sum((money[b.id].total for b in bookings if b.status != "cancelled" and b.id in money), ZERO)
        r.figures = [Figure(label="Bookings", value=str(len([b for b in bookings if b.status != "cancelled"]))),
                     Figure(label="Confirmed", value=str(len([b for b in bookings if b.status in ("confirmed", "completed")]))),
                     Figure(label="Value", value=inr(value))]
        r.columns = ["Booking", "Customer", "Dates", "Status", "Total", "Balance"]
        counts: dict[str, int] = defaultdict(int)
        for b in bookings:
            m = money.get(b.id)
            r.rows.append([f"{b.ref} · {b.title}", b.customer_name, f"{_d(b.start_date)} – {_d(b.end_date)}", b.status.title(),
                           inr(m.total) if m else "", inr(m.balance) if m else ""])
            counts[b.status] += 1
        r.bars = [Bar(label=k.title(), value=Decimal(v)) for k, v in counts.items()]
        return r

    raise ValueError(kind)


# ---------------------------------------------------------------- export


def to_xlsx(t: Tenant, r: ReportOut) -> bytes:
    from openpyxl import Workbook
    from openpyxl.styles import Font

    wb = Workbook()
    ws = wb.active
    ws.title = r.title[:30]
    ws.append([f"{t.name} · {r.title}"])
    ws["A1"].font = Font(bold=True, size=13)
    ws.append([f"{_d(r.start)} to {_d(r.end)}"])
    ws.append([])
    for f in r.figures:
        ws.append([f.label, f.value])
    ws.append([])
    ws.append(r.columns)
    for c in ws[ws.max_row]:
        c.font = Font(bold=True)
    for row in r.rows:
        ws.append(row)
    for i, _ in enumerate(r.columns, 1):
        ws.column_dimensions[chr(64 + i)].width = 34 if i == 1 else 18
    out = io.BytesIO()
    wb.save(out)
    return out.getvalue()


def to_pdf(t: Tenant, r: ReportOut) -> bytes:
    from app.services.pdf import VenuePDF

    doc = VenuePDF(t, r.title)
    doc.kv([("Period", f"{_d(r.start)} to {_d(r.end)}")] + [(f.label, f.value) for f in r.figures])
    doc.section(r.title)
    usable = doc.w - doc.l_margin - doc.r_margin
    n = max(len(r.columns), 1)
    first = usable * (0.34 if n > 3 else 0.5)
    rest = (usable - first) / max(n - 1, 1)
    widths = [first] + [rest] * (n - 1)
    align = ["L"] + ["R" if any(v and (v[0] == "₹" or v[:2] == "-₹") for v in (row[i] for row in r.rows)) else "L" for i in range(1, n)]

    def cut(v: str, w: float) -> str:
        limit = int(w / 1.75)
        return v if len(v) <= limit else v[: max(limit - 1, 1)] + "…"

    rows = [[cut(v, widths[i]) for i, v in enumerate(row)] for row in r.rows]
    doc.table([cut(c, w) for c, w in zip(r.columns, widths)], rows, widths, align)
    return doc.render()
