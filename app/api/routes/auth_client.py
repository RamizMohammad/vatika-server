"""Client mode sign-in (screen 81): booking code + a family phone number + OTP."""

from fastapi import APIRouter
from sqlalchemy import select

from app.core.config import get_settings
from app.core.db import scoped_session
from app.core.errors import forbidden, not_found, unauthorized
from app.core.security import utcnow
from app.core.text import mask_phone, normalize_phone
from app.models import Booking, BookingContact, Tenant
from app.schemas.auth import ClientOtpRequest, ClientOtpVerify, LoginOut, OtpSentOut
from app.services.branding import venue_brief
from app.services.codes import normalize_code
from app.services.otp import consume_otp, issue_otp
from app.services.sessions import bind_device, issue_session

router = APIRouter(prefix="/auth/client", tags=["auth: client"])


def _check_booking(booking: Booking, tenant: Tenant) -> None:
    if tenant.status != "active":
        raise forbidden("venue_paused", "This venue is paused. Please call the venue.")
    if booking.status == "cancelled" or booking.client_code_expires_at < utcnow():
        raise forbidden("code_ended", "This booking code has ended.")


@router.post("/otp/request", response_model=OtpSentOut)
async def request_otp(body: ClientOtpRequest):
    s = get_settings()
    phone = normalize_phone(body.phone)
    async with scoped_session(system=True) as session:
        row = (
            await session.execute(
                select(Booking, Tenant)
                .join(Tenant, Tenant.id == Booking.tenant_id)
                .where(Booking.client_code == normalize_code(body.code))
            )
        ).first()
        if row is None:
            raise not_found("code_not_found", "This booking code is not right. Check the WhatsApp message.")
        booking, tenant = row
        _check_booking(booking, tenant)
        contact = next((c for c in booking.contacts if c.phone == phone), None)
        if contact is None:
            raise forbidden("phone_not_on_booking", "This number is not added to this booking. Ask the venue to add it.")
        issued = await issue_otp(
            session,
            purpose="client_login",
            channel="whatsapp",
            destination=phone,
            subject_type="client",
            subject_id=contact.id,
            tenant_id=tenant.id,
        )
    return OtpSentOut(
        challenge_id=issued.challenge.id,
        sent_to=mask_phone(phone),
        channel=issued.channel_used,
        expires_in=s.otp_ttl_seconds,
        resend_after=s.otp_resend_cooldown_seconds,
        dev_code=issued.code if s.otp_debug_echo else None,
    )


@router.post("/otp/verify", response_model=LoginOut)
async def verify_otp(body: ClientOtpVerify):
    otp = await consume_otp(body.challenge_id, body.code, "client_login")
    async with scoped_session(tenant_id=otp.tenant_id) as session:
        contact = await session.get(BookingContact, otp.subject_id)
        if contact is None:
            raise unauthorized()
        booking = await session.get(Booking, contact.booking_id)
        tenant = await session.get(Tenant, otp.tenant_id)
        _check_booking(booking, tenant)
        contact.last_login_at = utcnow()
        await bind_device(session, subject_type="client", subject_id=contact.id, tenant_id=tenant.id, device=body.device)
        tokens = await issue_session(
            session,
            subject_type="client",
            subject_id=booking.id,
            tenant_id=tenant.id,
            device_id=body.device.device_id,
            contact_id=contact.id,
        )
        return LoginOut(tokens=tokens, next_step="home", venue=venue_brief(tenant), role="client", name=contact.name)
