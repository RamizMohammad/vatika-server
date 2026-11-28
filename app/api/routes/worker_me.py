"""Worker mode: profile, live photo (screen 78) and PIN (screen 80)."""

import uuid
from datetime import date, datetime
from decimal import Decimal

from fastapi import APIRouter, Depends, File, Form, Response, UploadFile
from pydantic import BaseModel

from app.api.deps import Ctx, worker_ctx
from app.api.routes.auth_worker import next_step
from app.core.errors import bad_request, not_found
from app.core.security import hash_secret, utcnow
from app.core.storage import clean_photo, get_storage
from app.models import Booking
from app.schemas.auth import PinIn
from app.schemas.platform import BrandingOut
from app.services import audit
from app.services.branding import branding

router = APIRouter(prefix="/worker", tags=["worker"])


class WorkerMeOut(BaseModel):
    id: uuid.UUID
    code: str
    name: str
    phone: str
    employment_type: str
    department_name: str | None
    job_title: str | None
    is_outside_vendor: bool
    valid_until: datetime | None
    has_photo: bool
    has_pin: bool
    next_step: str
    venue: BrandingOut
    # One-time workers (W05 welcome): the event they are hired for, and their pay
    booking_title: str | None = None
    booking_start: date | None = None
    booking_end: date | None = None
    pay_amount: Decimal | None = None
    pay_unit: str | None = None


async def _me(ctx: Ctx) -> WorkerMeOut:
    w = ctx.worker
    booking = await ctx.session.get(Booking, w.booking_id) if w.booking_id else None
    return WorkerMeOut(
        id=w.id,
        code=w.code,
        name=w.name,
        phone=w.phone,
        employment_type=w.employment_type,
        department_name=w.department.name if w.department else None,
        job_title=w.job_title,
        is_outside_vendor=w.is_outside_vendor,
        valid_until=w.valid_until,
        has_photo=bool(w.photo_key),
        has_pin=bool(w.pin_hash),
        next_step=next_step(w),
        venue=branding(ctx.tenant),
        booking_title=booking.title if booking else None,
        booking_start=booking.start_date if booking else None,
        booking_end=booking.end_date if booking else None,
        pay_amount=w.pay_amount,
        pay_unit=w.pay_unit,
    )


@router.get("/me", response_model=WorkerMeOut)
async def me(ctx: Ctx = Depends(worker_ctx)):
    return await _me(ctx)


@router.put("/me/photo", response_model=WorkerMeOut)
async def register_photo(
    file: UploadFile = File(...),
    consent: bool = Form(..., description="Worker ticked 'I agree' (photo is personal data)"),
    ctx: Ctx = Depends(worker_ctx),
):
    if not consent:
        raise bad_request("consent_needed", "Please tick 'I agree' to save your photo.")
    w = ctx.worker
    jpeg = clean_photo(await file.read())
    w.photo_key = get_storage().put(f"tenants/{ctx.tenant_id}/workers/{w.id}/photo.jpg", jpeg)
    w.photo_consent_at = utcnow()
    audit.record(ctx.session, actor_type="worker", actor_id=w.id, action="worker.photo", tenant_id=ctx.tenant_id)
    return await _me(ctx)


@router.get("/me/photo")
async def my_photo(ctx: Ctx = Depends(worker_ctx)):
    w = ctx.worker
    data = get_storage().get(w.photo_key) if w.photo_key else None
    if data is None:
        raise not_found("no_photo", "No photo yet.")
    return Response(content=data, media_type="image/jpeg", headers={"Cache-Control": "private, no-store"})


@router.put("/me/pin", response_model=WorkerMeOut)
async def set_pin(body: PinIn, ctx: Ctx = Depends(worker_ctx)):
    if body.pin in {"0000", "1111", "1234", "4321", "9999"}:
        raise bad_request("pin_too_easy", "This PIN is too easy. Choose another.")
    ctx.worker.pin_hash = hash_secret(body.pin)
    ctx.worker.pin_failed_count = 0
    return await _me(ctx)
