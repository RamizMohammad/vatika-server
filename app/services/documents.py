"""Builds the three PDFs for a booking; shared by admin downloads, client links and public links."""

import uuid

from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import not_found
from app.models import Booking, Payment, Tenant
from app.services import pdf
from app.services.billing import load_bill_parts, next_number, totals
from app.services.booking_view import booking_detail


async def ensure_invoice_no(session: AsyncSession, tenant: Tenant, b: Booking) -> str:
    """Invoice number is given the first time an invoice is made, then stays the same."""
    if not b.invoice_no:
        b.invoice_no = await next_number(session, tenant, "INV")
        await session.flush()
    return b.invoice_no


async def invoice(session: AsyncSession, tenant: Tenant, b: Booking) -> bytes:
    await ensure_invoice_no(session, tenant, b)
    items, payments = await load_bill_parts(session, b.id)
    detail = await booking_detail(session, b)
    return pdf.invoice_pdf(tenant, b, detail, items, payments, totals(b, items, payments))


async def receipt(session: AsyncSession, tenant: Tenant, b: Booking, payment_id: uuid.UUID) -> bytes:
    items, payments = await load_bill_parts(session, b.id)
    p = next((x for x in payments if x.id == payment_id), None)
    if p is None:
        raise not_found("payment_not_found", "Payment not found.")
    # Balance as it stood right after this payment (later payments ignored).
    upto: list[Payment] = []
    for x in payments:
        upto.append(x)
        if x.id == p.id:
            break
    return pdf.receipt_pdf(tenant, b, p, totals(b, items, upto).balance)


async def confirmation(session: AsyncSession, tenant: Tenant, b: Booking, with_money: bool) -> bytes:
    detail = await booking_detail(session, b)
    t = None
    if with_money:
        items, payments = await load_bill_parts(session, b.id)
        t = totals(b, items, payments) if items else None
    return pdf.confirmation_pdf(tenant, b, detail, t)
