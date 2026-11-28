"""Client mode: the family's view of their booking. Phase 6 adds progress, photos and payments."""

import uuid
from datetime import date, datetime

from fastapi import APIRouter, Depends
from pydantic import BaseModel

from app.api.deps import Ctx, client_ctx
from app.core.errors import forbidden
from app.schemas.bookings import ClientBillOut
from app.schemas.platform import BrandingOut
from app.services.billing import load_bill_parts, payment_out, totals
from app.services.branding import branding
from app.services.doclinks import make_link

router = APIRouter(prefix="/client", tags=["client"])


class ClientMeOut(BaseModel):
    booking_id: uuid.UUID
    ref: str
    title: str
    status: str
    start_date: date
    end_date: date
    code_valid_until: datetime
    my_name: str
    show_photos: bool
    show_payments: bool
    venue: BrandingOut


@router.get("/me", response_model=ClientMeOut)
async def me(ctx: Ctx = Depends(client_ctx)):
    b = ctx.booking
    return ClientMeOut(
        booking_id=b.id,
        ref=b.ref,
        title=b.title,
        status=b.status,
        start_date=b.start_date,
        end_date=b.end_date,
        code_valid_until=b.client_code_expires_at,
        my_name=ctx.contact.name,
        show_photos=b.show_photos_to_client,
        show_payments=b.show_payments_to_client,
        venue=branding(ctx.tenant),
    )


@router.get("/bill", response_model=ClientBillOut)
async def my_bill(ctx: Ctx = Depends(client_ctx)):
    """What the family has paid and still owes, with receipt links (only if the venue allows it)."""
    b = ctx.booking
    if not b.show_payments_to_client:
        raise forbidden("not_shared", "The venue has not shared payment details in the app.")
    items, payments = await load_bill_parts(ctx.session, b.id)
    live = [p for p in payments if p.voided_at is None]
    return ClientBillOut(
        totals=totals(b, items, payments),
        payments=[payment_out(p) for p in live],
        invoice_url=make_link(ctx.tenant_id, b.id, "invoice"),
        receipt_urls={str(p.id): make_link(ctx.tenant_id, b.id, "receipt", p.id) for p in live},
    )
