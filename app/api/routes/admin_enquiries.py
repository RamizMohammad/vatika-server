"""Enquiries inbox (screens 71-72): leads from the website, WhatsApp, phone and walk-ins."""

import uuid

from fastapi import APIRouter, Depends, Query
from sqlalchemy import func, or_, select

from app.api.deps import Ctx, admin_ctx
from app.api.routes.admin_bookings import create_booking
from app.core.errors import bad_request, not_found
from app.core.permissions import Perm
from app.core.text import normalize_phone, whatsapp_link
from app.models import Enquiry, EnquiryNote
from app.schemas.bookings import (
    BookingCreateV2,
    BookingDetailOut,
    EnquiryConvert,
    EnquiryIn,
    EnquiryOut,
    EnquiryPatch,
    EnquirySummary,
    NoteIn,
    NoteOut,
)
from app.services import audit, messages
from app.services.scheduling import free_and_booked_on

router = APIRouter(prefix="/admin/enquiries", tags=["admin: enquiries"])


async def enquiry_out(ctx: Ctx, e: Enquiry, with_dates: bool = True) -> EnquiryOut:
    free, booked = (await free_and_booked_on(ctx.session, e.event_date, ctx.tenant.timezone)) if (e.event_date and with_dates) else ([], [])
    return EnquiryOut(
        id=e.id,
        source=e.source,
        status=e.status,
        name=e.name,
        phone=e.phone,
        email=e.email,
        occasion=e.occasion,
        event_date=e.event_date,
        guests=e.guests,
        space_pref=e.space_pref,
        message=e.message,
        lost_reason=e.lost_reason,
        booking_id=e.booking_id,
        created_at=e.created_at,
        notes=[NoteOut(id=n.id, text=n.text, author_name=n.author_name, created_at=n.created_at) for n in e.notes],
        free_spaces=free,
        booked_spaces=booked,
        whatsapp_url=whatsapp_link(e.phone, messages.enquiry_reply(e.name, ctx.tenant.name)),
    )


@router.get("/summary", response_model=EnquirySummary)
async def summary(ctx: Ctx = Depends(admin_ctx(Perm.bookings_view))):
    rows = dict((await ctx.session.execute(select(Enquiry.status, func.count()).group_by(Enquiry.status))).all())
    return EnquirySummary(**{k: rows.get(k, 0) for k in EnquirySummary.model_fields})


@router.get("", response_model=list[EnquiryOut])
async def list_enquiries(
    ctx: Ctx = Depends(admin_ctx(Perm.bookings_view)),
    status: str | None = Query(default=None, pattern="^(new|called|visit_planned|booked|lost)$"),
    q: str | None = Query(default=None, max_length=60, description="Search name or phone"),
    limit: int = Query(default=50, le=200),
):
    stmt = select(Enquiry).order_by(Enquiry.created_at.desc()).limit(limit)
    if status:
        stmt = stmt.where(Enquiry.status == status)
    if q:
        like = f"%{q.strip()}%"
        stmt = stmt.where(or_(Enquiry.name.ilike(like), Enquiry.phone.ilike(like)))
    return [await enquiry_out(ctx, e) for e in (await ctx.session.execute(stmt)).scalars().all()]


@router.post("", response_model=EnquiryOut, status_code=201)
async def add_enquiry(body: EnquiryIn, ctx: Ctx = Depends(admin_ctx(Perm.bookings_create))):
    """Phone calls and walk-ins typed in by staff."""
    e = Enquiry(tenant_id=ctx.tenant_id, **body.model_dump(exclude={"phone"}), phone=normalize_phone(body.phone), notes=[])
    ctx.session.add(e)
    await ctx.session.flush()
    return await enquiry_out(ctx, e)


async def _get(ctx: Ctx, enquiry_id: uuid.UUID) -> Enquiry:
    e = await ctx.session.get(Enquiry, enquiry_id)
    if e is None:
        raise not_found()
    return e


@router.get("/{enquiry_id}", response_model=EnquiryOut)
async def get_enquiry(enquiry_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.bookings_view))):
    return await enquiry_out(ctx, await _get(ctx, enquiry_id))


@router.patch("/{enquiry_id}", response_model=EnquiryOut)
async def edit_enquiry(enquiry_id: uuid.UUID, body: EnquiryPatch, ctx: Ctx = Depends(admin_ctx(Perm.bookings_create))):
    e = await _get(ctx, enquiry_id)
    data = body.model_dump(exclude_unset=True)
    if data.get("status") == "lost" and not (data.get("lost_reason") or e.lost_reason):
        raise bad_request("reason_needed", "Why was it lost? Add a short reason.")
    if data.get("status") == "booked" and not e.booking_id:
        raise bad_request("use_make_booking", "Use 'Make Booking' to turn this enquiry into a booking.")
    for k, v in data.items():
        setattr(e, k, v)
    await ctx.session.flush()
    return await enquiry_out(ctx, e)


@router.post("/{enquiry_id}/notes", response_model=EnquiryOut, status_code=201)
async def add_note(enquiry_id: uuid.UUID, body: NoteIn, ctx: Ctx = Depends(admin_ctx(Perm.bookings_view))):
    e = await _get(ctx, enquiry_id)
    e.notes.append(EnquiryNote(tenant_id=ctx.tenant_id, text=body.text, author_id=ctx.id, author_name=ctx.user.display_name or ctx.user.name))
    await ctx.session.flush()
    return await enquiry_out(ctx, e)


@router.post("/{enquiry_id}/convert", response_model=BookingDetailOut, status_code=201)
async def make_booking(enquiry_id: uuid.UUID, body: EnquiryConvert, ctx: Ctx = Depends(admin_ctx(Perm.bookings_create))):
    """'Make Booking': a booking with the enquiry's name, phone and date. Events are added next."""
    e = await _get(ctx, enquiry_id)
    if e.booking_id:
        raise bad_request("already_booked", "This enquiry already has a booking.")
    if not e.event_date:
        raise bad_request("date_needed", "Add the event date to the enquiry first.")
    detail = await create_booking(
        BookingCreateV2(
            title=body.title or f"{e.name} {e.occasion or 'Booking'}".strip(),
            customer_name=e.name,
            customer_phone=e.phone,
            status=body.status,
            start_date=e.event_date,
            end_date=e.event_date,
            notes=e.message,
            enquiry_id=e.id,
        ),
        ctx,
    )
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="enquiry.convert", tenant_id=ctx.tenant_id, entity="enquiry", entity_id=e.id)
    return detail
