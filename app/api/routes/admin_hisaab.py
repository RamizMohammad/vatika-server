"""Phase 6 Hisaab: day book, customer dues, vendors, staff pay (A39-A45). Reports are in admin_reports."""

import uuid
from datetime import date, timedelta

from fastapi import APIRouter, Depends, File, Query, Response, UploadFile
from sqlalchemy import select

from app.api.deps import Ctx, admin_ctx
from app.core.errors import bad_request, conflict, not_found
from app.core.permissions import Perm
from app.core.security import utcnow
from app.core.storage import clean_photo, get_storage
from app.core.text import normalize_phone
from app.models import Booking, MoneyEntry, Vendor, VendorBill, Worker
from app.schemas.hisaab import (
    DuesOut,
    EntryIn,
    EntryOut,
    HisaabOut,
    StaffPayIn,
    StaffPayOut,
    VendorAccountOut,
    VendorBillIn,
    VendorIn,
    VendorOut,
    VendorPaid,
    VendorPatch,
    VendorPayIn,
    VoidIn,
)
from app.schemas.venue import ShareOut
from app.services import audit, hisaab, messages
from app.services.billing import inr

router = APIRouter(prefix="/admin/hisaab", tags=["admin: hisaab"])

PHOTO_PX = 1600


def entry_out(e: MoneyEntry) -> EntryOut:
    out = EntryOut.model_validate(e)
    out.has_photo = bool(e.photo_key)
    out.voided = e.voided_at is not None
    return out


async def _photo_response(key: str | None) -> Response:
    data = await get_storage().aget(key) if key else None
    if data is None:
        raise not_found("no_photo", "No photo yet.")
    return Response(content=data, media_type="image/jpeg", headers={"Cache-Control": "private, no-store"})


async def _check_links(ctx: Ctx, booking_id: uuid.UUID | None, vendor_id: uuid.UUID | None = None, worker_id: uuid.UUID | None = None) -> None:
    if booking_id and await ctx.session.get(Booking, booking_id) is None:
        raise not_found("booking_not_found", "Booking not found.")
    if vendor_id and await ctx.session.get(Vendor, vendor_id) is None:
        raise not_found("vendor_not_found", "Vendor not found.")
    if worker_id and await ctx.session.get(Worker, worker_id) is None:
        raise not_found("worker_not_found", "Worker not found.")


# ---------------------------------------------------------------- A39 Hisaab home


@router.get("/summary", response_model=HisaabOut)
async def summary(
    day: date | None = None,
    period: str = Query(default="day", pattern="^(day|month)$"),
    ctx: Ctx = Depends(admin_ctx(Perm.money_view)),
):
    d = day or hisaab.today_for(ctx.tenant)
    if period == "month":
        start = d.replace(day=1)
        end = (start + timedelta(days=32)).replace(day=1) - timedelta(days=1)
    else:
        start = end = d
    rows = await hisaab.day_rows(ctx.session, start, end)
    came_in, went_out = hisaab.totals_of(rows)
    dues = await hisaab.customer_dues(ctx.session, ctx.tenant)
    sums = await hisaab.vendor_sums(ctx.session)
    staff = await hisaab.staff_pay(ctx.session, ctx.tenant)
    return HisaabOut(
        start=start, end=end, came_in=came_in, went_out=went_out,
        cash_in_hand=await hisaab.cash_in_hand(ctx.session, end),
        customers_to_receive=dues.total,
        vendors_to_pay=sum((max(b - p, hisaab.ZERO) for b, p in sums.values()), hisaab.ZERO),
        staff_to_pay=sum((r.due for r in staff), hisaab.ZERO),
        entries=rows,
    )


# ---------------------------------------------------------------- A40 entries


@router.post("/entries", response_model=EntryOut, status_code=201)
async def add_entry(body: EntryIn, ctx: Ctx = Depends(admin_ctx(Perm.money_view))):
    # Money in needs 'add costs and payments'; money out needs 'pay vendors and staff'.
    ctx.require(Perm.money_edit if body.direction == "in" else Perm.money_pay)
    await _check_links(ctx, body.booking_id, body.vendor_id, body.worker_id)
    if body.method == "cheque" and not body.reference:
        raise bad_request("reference_needed", "Write the cheque number.")
    e = MoneyEntry(
        tenant_id=ctx.tenant_id, created_by_id=ctx.id,
        entry_date=body.entry_date or hisaab.today_for(ctx.tenant),
        **body.model_dump(exclude={"entry_date"}),
    )
    ctx.session.add(e)
    await ctx.session.flush()
    await ctx.session.refresh(e)
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="hisaab.entry", tenant_id=ctx.tenant_id, entity="money_entry", entity_id=e.id,
                 data={"direction": e.direction, "category": e.category, "amount": str(e.amount)})
    return entry_out(e)


async def _entry(ctx: Ctx, entry_id: uuid.UUID) -> MoneyEntry:
    e = await ctx.session.get(MoneyEntry, entry_id)
    if e is None:
        raise not_found()
    return e


@router.get("/entries/{entry_id}", response_model=EntryOut)
async def get_entry(entry_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.money_view))):
    return entry_out(await _entry(ctx, entry_id))


@router.post("/entries/{entry_id}/void", response_model=EntryOut)
async def void_entry(entry_id: uuid.UUID, body: VoidIn, ctx: Ctx = Depends(admin_ctx(Perm.money_view))):
    e = await _entry(ctx, entry_id)
    ctx.require(Perm.money_edit if e.direction == "in" else Perm.money_pay)
    if e.voided_at is None:
        e.voided_at = utcnow()
        e.void_reason = body.reason
        audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="hisaab.void", tenant_id=ctx.tenant_id, entity="money_entry", entity_id=e.id, data={"reason": body.reason})
    return entry_out(e)


@router.put("/entries/{entry_id}/photo", response_model=EntryOut)
async def entry_photo_upload(entry_id: uuid.UUID, file: UploadFile = File(...), ctx: Ctx = Depends(admin_ctx(Perm.money_view))):
    e = await _entry(ctx, entry_id)
    ctx.require(Perm.money_edit if e.direction == "in" else Perm.money_pay)
    e.photo_key = await get_storage().aput(f"tenants/{ctx.tenant_id}/hisaab/entries/{e.id}.jpg", clean_photo(await file.read(), PHOTO_PX))
    return entry_out(e)


@router.get("/entries/{entry_id}/photo")
async def entry_photo(entry_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.money_view))):
    return await _photo_response((await _entry(ctx, entry_id)).photo_key)


# ---------------------------------------------------------------- A41 customers to receive from


@router.get("/dues", response_model=DuesOut)
async def dues(ctx: Ctx = Depends(admin_ctx(Perm.money_view))):
    return await hisaab.customer_dues(ctx.session, ctx.tenant)


# ---------------------------------------------------------------- A42-A44 vendors


@router.get("/vendors", response_model=list[VendorOut])
async def list_vendors(ctx: Ctx = Depends(admin_ctx(Perm.money_view))):
    vendors = list((await ctx.session.execute(select(Vendor).order_by(Vendor.name))).scalars())
    sums = await hisaab.vendor_sums(ctx.session)
    return [hisaab.vendor_out(v, sums) for v in vendors]


@router.post("/vendors", response_model=VendorOut, status_code=201)
async def add_vendor(body: VendorIn, ctx: Ctx = Depends(admin_ctx(Perm.money_pay))):
    if (await ctx.session.execute(select(Vendor.id).where(Vendor.name == body.name.strip()))).first():
        raise conflict("vendor_exists", "A vendor with this name already exists.")
    v = Vendor(tenant_id=ctx.tenant_id, name=body.name.strip(), work=body.work, notes=body.notes,
               phone=normalize_phone(body.phone) if body.phone else None)
    ctx.session.add(v)
    await ctx.session.flush()
    await ctx.session.refresh(v)
    return hisaab.vendor_out(v, {})


async def _vendor(ctx: Ctx, vendor_id: uuid.UUID) -> Vendor:
    v = await ctx.session.get(Vendor, vendor_id)
    if v is None:
        raise not_found("vendor_not_found", "Vendor not found.")
    return v


async def _account(ctx: Ctx, v: Vendor) -> VendorAccountOut:
    sums = await hisaab.vendor_sums(ctx.session, [v.id])
    bills, ledger = await hisaab.vendor_account(ctx.session, v)
    return VendorAccountOut(vendor=hisaab.vendor_out(v, sums), bills=bills, ledger=ledger)


@router.get("/vendors/{vendor_id}", response_model=VendorAccountOut)
async def vendor_account(vendor_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.money_view))):
    return await _account(ctx, await _vendor(ctx, vendor_id))


@router.patch("/vendors/{vendor_id}", response_model=VendorOut)
async def edit_vendor(vendor_id: uuid.UUID, body: VendorPatch, ctx: Ctx = Depends(admin_ctx(Perm.money_pay))):
    v = await _vendor(ctx, vendor_id)
    data = body.model_dump(exclude_unset=True)
    if "phone" in data:
        data["phone"] = normalize_phone(data["phone"]) if data["phone"] else None
    for k, val in data.items():
        setattr(v, k, val)
    await ctx.session.flush()
    return hisaab.vendor_out(v, await hisaab.vendor_sums(ctx.session, [v.id]))


@router.post("/vendors/{vendor_id}/bills", response_model=VendorAccountOut, status_code=201)
async def add_vendor_bill(vendor_id: uuid.UUID, body: VendorBillIn, ctx: Ctx = Depends(admin_ctx(Perm.money_pay))):
    v = await _vendor(ctx, vendor_id)
    await _check_links(ctx, body.booking_id)
    b = VendorBill(tenant_id=ctx.tenant_id, vendor_id=v.id, created_by_id=ctx.id, bill_date=body.bill_date or hisaab.today_for(ctx.tenant),
                   description=body.description, amount=body.amount, booking_id=body.booking_id)
    ctx.session.add(b)
    await ctx.session.flush()
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="vendor.bill", tenant_id=ctx.tenant_id, entity="vendor_bill", entity_id=b.id, data={"amount": str(b.amount)})
    return await _account(ctx, v)


async def _bill(ctx: Ctx, vendor_id: uuid.UUID, bill_id: uuid.UUID) -> VendorBill:
    b = await ctx.session.get(VendorBill, bill_id)
    if b is None or b.vendor_id != vendor_id:
        raise not_found()
    return b


@router.post("/vendors/{vendor_id}/bills/{bill_id}/void", response_model=VendorAccountOut)
async def void_vendor_bill(vendor_id: uuid.UUID, bill_id: uuid.UUID, body: VoidIn, ctx: Ctx = Depends(admin_ctx(Perm.money_pay))):
    b = await _bill(ctx, vendor_id, bill_id)
    if b.voided_at is None:
        b.voided_at = utcnow()
        b.void_reason = body.reason
    return await _account(ctx, await _vendor(ctx, vendor_id))


@router.put("/vendors/{vendor_id}/bills/{bill_id}/photo", response_model=VendorAccountOut)
async def vendor_bill_photo_upload(vendor_id: uuid.UUID, bill_id: uuid.UUID, file: UploadFile = File(...), ctx: Ctx = Depends(admin_ctx(Perm.money_pay))):
    b = await _bill(ctx, vendor_id, bill_id)
    b.photo_key = await get_storage().aput(f"tenants/{ctx.tenant_id}/hisaab/bills/{b.id}.jpg", clean_photo(await file.read(), PHOTO_PX))
    return await _account(ctx, await _vendor(ctx, vendor_id))


@router.get("/vendors/{vendor_id}/bills/{bill_id}/photo")
async def vendor_bill_photo(vendor_id: uuid.UUID, bill_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.money_view))):
    return await _photo_response((await _bill(ctx, vendor_id, bill_id)).photo_key)


@router.post("/vendors/{vendor_id}/payments", response_model=VendorPaid, status_code=201)
async def pay_vendor(vendor_id: uuid.UUID, body: VendorPayIn, ctx: Ctx = Depends(admin_ctx(Perm.money_pay))):
    """A44. Saved as a money-out entry; the oldest unpaid bills are settled first."""
    v = await _vendor(ctx, vendor_id)
    if body.method == "cheque" and not body.reference:
        raise bad_request("reference_needed", "Write the cheque number.")
    note = body.note
    if body.bill_ids:
        rows = (await ctx.session.execute(select(VendorBill).where(VendorBill.id.in_(body.bill_ids), VendorBill.vendor_id == v.id))).scalars().all()
        names = ", ".join(r.description for r in rows)[:300]
        note = f"{note} · {names}" if note else names
    e = MoneyEntry(
        tenant_id=ctx.tenant_id, created_by_id=ctx.id, direction="out", category="vendor_payment", vendor_id=v.id,
        amount=body.amount, method=body.method, reference=body.reference, note=note,
        entry_date=body.paid_on or hisaab.today_for(ctx.tenant),
    )
    ctx.session.add(e)
    await ctx.session.flush()
    await ctx.session.refresh(e)
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="vendor.pay", tenant_id=ctx.tenant_id, entity="money_entry", entity_id=e.id, data={"amount": str(e.amount)})
    vo = hisaab.vendor_out(v, await hisaab.vendor_sums(ctx.session, [v.id]))
    left = "Nothing left to pay." if vo.to_pay <= 0 else f"Still to pay {inr(vo.to_pay)}."
    text = f"Namaste {v.name} ji, {ctx.tenant.name} paid you {inr(e.amount)} on {e.entry_date.strftime('%d %b %Y')} by {e.method.upper()}" \
           f"{f' (ref {e.reference})' if e.reference else ''}. {left} Thank you!"
    return VendorPaid(entry=entry_out(e), vendor=vo, share=ShareOut(**messages.share(v.phone, text, any_chat=True)))


# ---------------------------------------------------------------- A45 staff pay


@router.get("/staff", response_model=StaffPayOut)
async def staff_pay(
    employment_type: str | None = Query(default=None, pattern="^(full_time|one_time)$"),
    ctx: Ctx = Depends(admin_ctx(Perm.money_view)),
):
    rows = await hisaab.staff_pay(ctx.session, ctx.tenant)
    if employment_type:
        rows = [r for r in rows if r.employment_type == employment_type]
    return StaffPayOut(to_pay=sum((r.due for r in rows), hisaab.ZERO), rows=rows)


@router.post("/staff", response_model=EntryOut, status_code=201)
async def pay_staff(body: StaffPayIn, ctx: Ctx = Depends(admin_ctx(Perm.money_pay))):
    w = await ctx.session.get(Worker, body.worker_id)
    if w is None:
        raise not_found("worker_not_found", "Worker not found.")
    e = MoneyEntry(
        tenant_id=ctx.tenant_id, created_by_id=ctx.id, direction="out",
        category="staff_advance" if body.kind == "advance" else "staff_pay",
        worker_id=w.id, booking_id=w.booking_id, amount=body.amount, method=body.method, reference=body.reference,
        note=body.note, entry_date=body.paid_on or hisaab.today_for(ctx.tenant),
    )
    ctx.session.add(e)
    await ctx.session.flush()
    await ctx.session.refresh(e)
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="staff.pay", tenant_id=ctx.tenant_id, entity="money_entry", entity_id=e.id, data={"amount": str(e.amount), "kind": body.kind})
    return entry_out(e)


@router.get("/staff/{worker_id}/share", response_model=ShareOut)
async def staff_pay_share(worker_id: uuid.UUID, entry_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.money_view))):
    """WhatsApp line for the worker after a payment."""
    w = await ctx.session.get(Worker, worker_id)
    e = await ctx.session.get(MoneyEntry, entry_id)
    if w is None or e is None or e.worker_id != w.id:
        raise not_found()
    what = "an advance of" if e.category == "staff_advance" else "your pay"
    text = f"Namaste {w.name} ji, {ctx.tenant.name} has given {what} {inr(e.amount)} on {e.entry_date.strftime('%d %b %Y')}. Thank you!"
    return ShareOut(**messages.share(w.phone, text, any_chat=True))


@router.get("/vendors/{vendor_id}/statement.pdf")
async def vendor_statement(vendor_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.money_view))):
    """A43 'Download statement': the ledger as a PDF."""
    from app.services.pdf import VenuePDF

    v = await _vendor(ctx, vendor_id)
    acc = await _account(ctx, v)
    doc = VenuePDF(ctx.tenant, "Vendor statement")
    doc.kv([("Vendor", v.name), ("Work", v.work or "-"), ("Bills", inr(acc.vendor.bills)), ("Paid", inr(acc.vendor.paid)), ("To pay", inr(acc.vendor.to_pay))])
    doc.section("Statement")
    usable = doc.w - doc.l_margin - doc.r_margin
    widths = [26, usable - 26 - 3 * 30, 30, 30, 30]
    rows = []
    for row in reversed(acc.ledger):
        line = row.line if len(row.line) < 48 else row.line[:47] + "…"
        if row.voided:
            line = f"(cancelled) {line}"
        rows.append([row.entry_date.strftime("%d %b %Y"), line,
                     inr(row.amount) if row.kind == "bill" else "", inr(row.amount) if row.kind == "payment" else "", inr(row.balance)])
    doc.table(["Date", "Details", "Bill", "Paid", "Balance"], rows, widths, ["L", "L", "R", "R", "R"])
    name = "".join(c for c in v.name if c.isalnum()) or "vendor"
    return Response(doc.render(), media_type="application/pdf", headers={"Content-Disposition": f'inline; filename="statement-{name}.pdf"', "Cache-Control": "no-store"})
