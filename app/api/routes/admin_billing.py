"""Booking bill (screen 62), payments (63), invoice / receipt / confirmation letter (64)."""

import uuid
from datetime import datetime
from decimal import Decimal
from typing import Literal
from zoneinfo import ZoneInfo

from fastapi import APIRouter, Depends, Response

from app.api.deps import Ctx, admin_ctx
from app.core.errors import bad_request, not_found
from app.core.permissions import Perm
from app.core.security import utcnow
from app.models import Booking, LineItem, Payment
from app.schemas.bookings import (
    BillOut,
    DiscountIn,
    LineItemIn,
    LineItemOut,
    LineItemPatch,
    PaymentCreated,
    PaymentIn,
    VoidIn,
)
from app.schemas.venue import ShareOut
from app.services import audit, documents, messages, notify
from app.services.billing import build_bill, inr, item_out, load_bill_parts, next_number, payment_out, totals
from app.services.doclinks import make_link

router = APIRouter(prefix="/admin/bookings", tags=["admin: bill & payments"])


async def _booking(ctx: Ctx, booking_id: uuid.UUID) -> Booking:
    b = await ctx.session.get(Booking, booking_id)
    if b is None:
        raise not_found()
    return b


def _default_tax(ctx: Ctx) -> Decimal:
    s = ctx.tenant.settings or {}
    return Decimal(str(s.get("default_tax_rate", 18))) if s.get("gst_enabled") else Decimal(0)


def _pdf(data: bytes, name: str) -> Response:
    return Response(content=data, media_type="application/pdf", headers={"Content-Disposition": f'inline; filename="{name}"', "Cache-Control": "no-store"})


def _primary_phone(b: Booking) -> str | None:
    p = next((c for c in b.contacts if c.is_primary), None)
    return p.phone if p else None


# ---------------------------------------------------------------- bill


@router.get("/{booking_id}/bill", response_model=BillOut)
async def get_bill(booking_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.money_view))):
    b = await _booking(ctx, booking_id)
    items, payments = await load_bill_parts(ctx.session, b.id)
    return build_bill(ctx.tenant, b, items, payments)


@router.post("/{booking_id}/items", response_model=LineItemOut, status_code=201)
async def add_item(booking_id: uuid.UUID, body: LineItemIn, ctx: Ctx = Depends(admin_ctx(Perm.money_edit))):
    b = await _booking(ctx, booking_id)
    if body.event_id and body.event_id not in {e.id for e in b.events}:
        raise not_found("event_not_found", "Event not found in this booking.")
    data = body.model_dump()
    data["tax_rate"] = body.tax_rate if body.tax_rate is not None else _default_tax(ctx)
    item = LineItem(tenant_id=ctx.tenant_id, booking_id=b.id, **data)
    ctx.session.add(item)
    await ctx.session.flush()
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="bill.item.add", tenant_id=ctx.tenant_id, entity="booking", entity_id=b.id, data={"amount": str(item.quantity * item.unit_price)})
    return item_out(item)


async def _item(ctx: Ctx, booking_id: uuid.UUID, item_id: uuid.UUID) -> LineItem:
    item = await ctx.session.get(LineItem, item_id)
    if item is None or item.booking_id != booking_id:
        raise not_found()
    return item


@router.patch("/{booking_id}/items/{item_id}", response_model=LineItemOut)
async def edit_item(booking_id: uuid.UUID, item_id: uuid.UUID, body: LineItemPatch, ctx: Ctx = Depends(admin_ctx(Perm.money_edit))):
    b = await _booking(ctx, booking_id)
    item = await _item(ctx, b.id, item_id)
    data = body.model_dump(exclude_unset=True)
    if data.get("event_id") and data["event_id"] not in {e.id for e in b.events}:
        raise not_found("event_not_found", "Event not found in this booking.")
    for k, v in data.items():
        setattr(item, k, v)
    await ctx.session.flush()
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="bill.item.edit", tenant_id=ctx.tenant_id, entity="booking", entity_id=b.id)
    return item_out(item)


@router.delete("/{booking_id}/items/{item_id}", status_code=204)
async def delete_item(booking_id: uuid.UUID, item_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.money_edit))):
    item = await _item(ctx, booking_id, item_id)
    await ctx.session.delete(item)
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="bill.item.delete", tenant_id=ctx.tenant_id, entity="booking", entity_id=booking_id, data={"description": item.description})


@router.put("/{booking_id}/discount", response_model=BillOut)
async def set_discount(booking_id: uuid.UUID, body: DiscountIn, ctx: Ctx = Depends(admin_ctx(Perm.money_edit))):
    b = await _booking(ctx, booking_id)
    b.discount_amount = body.discount_amount
    await ctx.session.flush()
    items, payments = await load_bill_parts(ctx.session, b.id)
    return build_bill(ctx.tenant, b, items, payments)


# ---------------------------------------------------------------- payments


def _receipt_share(ctx: Ctx, b: Booking, p: Payment) -> ShareOut:
    link = make_link(ctx.tenant_id, b.id, "receipt", p.id)
    text = messages.receipt_message(b.customer_name, ctx.tenant.name, p.amount, p.receipt_no, link)
    return ShareOut(**messages.share(_primary_phone(b), text))


@router.post("/{booking_id}/payments", response_model=PaymentCreated, status_code=201)
async def add_payment(booking_id: uuid.UUID, body: PaymentIn, ctx: Ctx = Depends(admin_ctx(Perm.money_edit))):
    b = await _booking(ctx, booking_id)
    if body.method in ("upi", "bank", "cheque") and not body.reference:
        raise bad_request("reference_needed", "Add the UPI / bank / cheque reference number.")
    items, payments = await load_bill_parts(ctx.session, b.id)
    before = totals(b, items, payments)
    if body.kind == "refund" and body.amount > before.received:
        raise bad_request("refund_too_big", "Refund is more than the money received.")
    p = Payment(
        tenant_id=ctx.tenant_id,
        booking_id=b.id,
        kind=body.kind,
        amount=body.amount,
        method=body.method,
        reference=body.reference,
        paid_on=body.paid_on or datetime.now(ZoneInfo(ctx.tenant.timezone)).date(),
        note=body.note,
        receipt_no=await next_number(ctx.session, ctx.tenant, "RCP"),
        created_by_id=ctx.id,
    )
    ctx.session.add(p)
    await ctx.session.flush()
    after = totals(b, items, payments + [p])
    if p.kind != "refund":
        notify.admin(ctx.session, ctx.tenant_id, "payment", f"Payment received · {b.customer_name} paid {inr(p.amount)}", b.title,
                     booking_id=b.id, ref_type="booking", ref_id=b.id, perm="money.view", actor_id=ctx.id)
        if b.show_payments_to_client:
            notify.client(ctx.session, ctx.tenant_id, b.id, "payment", f"Payment received: {inr(p.amount)}", f"Receipt {p.receipt_no}", ref_type="payment", ref_id=p.id)
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="payment.add", tenant_id=ctx.tenant_id, entity="booking", entity_id=b.id, data={"amount": str(p.amount), "receipt": p.receipt_no})
    return PaymentCreated(
        payment=payment_out(p),
        totals=after,
        overpaid=bool(items) and after.balance < 0,
        receipt=_receipt_share(ctx, b, p),
    )


@router.post("/{booking_id}/payments/{payment_id}/void", response_model=BillOut)
async def void_payment(booking_id: uuid.UUID, payment_id: uuid.UUID, body: VoidIn, ctx: Ctx = Depends(admin_ctx(Perm.money_edit))):
    """A wrong entry is cancelled with a reason, never deleted (the receipt number stays used)."""
    b = await _booking(ctx, booking_id)
    p = await ctx.session.get(Payment, payment_id)
    if p is None or p.booking_id != b.id:
        raise not_found()
    if p.voided_at:
        raise bad_request("already_voided", "This payment is already cancelled.")
    p.voided_at, p.void_reason = utcnow(), body.reason
    await ctx.session.flush()
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="payment.void", tenant_id=ctx.tenant_id, entity="booking", entity_id=b.id, data={"receipt": p.receipt_no, "reason": body.reason})
    items, payments = await load_bill_parts(ctx.session, b.id)
    return build_bill(ctx.tenant, b, items, payments)


# ---------------------------------------------------------------- documents


@router.get("/{booking_id}/invoice.pdf")
async def invoice_pdf(booking_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.money_view))):
    b = await _booking(ctx, booking_id)
    return _pdf(await documents.invoice(ctx.session, ctx.tenant, b), f"invoice-{b.ref}.pdf")


@router.get("/{booking_id}/payments/{payment_id}/receipt.pdf")
async def receipt_pdf(booking_id: uuid.UUID, payment_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.money_view))):
    b = await _booking(ctx, booking_id)
    return _pdf(await documents.receipt(ctx.session, ctx.tenant, b, payment_id), f"receipt-{b.ref}.pdf")


@router.get("/{booking_id}/confirmation.pdf")
async def confirmation_pdf(booking_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.bookings_view))):
    b = await _booking(ctx, booking_id)
    data = await documents.confirmation(ctx.session, ctx.tenant, b, with_money=Perm.money_view in ctx.perms)
    return _pdf(data, f"booking-{b.ref}.pdf")


@router.get("/{booking_id}/share/{kind}", response_model=ShareOut)
async def share_document(
    booking_id: uuid.UUID,
    kind: Literal["invoice", "receipt", "confirmation"],
    payment_id: uuid.UUID | None = None,
    ctx: Ctx = Depends(admin_ctx(Perm.bookings_view)),
):
    """WhatsApp message with a 15-day link to the PDF, addressed to the main family number."""
    b = await _booking(ctx, booking_id)
    money = Perm.money_view in ctx.perms
    if kind in ("invoice", "receipt") and not money:
        ctx.require(Perm.money_view)
    if kind == "receipt":
        if not payment_id:
            raise bad_request("payment_needed", "Choose which payment.")
        p = await ctx.session.get(Payment, payment_id)
        if p is None or p.booking_id != b.id:
            raise not_found()
        return _receipt_share(ctx, b, p)
    if kind == "invoice":
        await documents.ensure_invoice_no(ctx.session, ctx.tenant, b)
    link = make_link(ctx.tenant_id, b.id, kind, money=money)
    text = messages.document_message(b.customer_name, ctx.tenant.name, kind, b.title, link)
    return ShareOut(**messages.share(_primary_phone(b), text))

