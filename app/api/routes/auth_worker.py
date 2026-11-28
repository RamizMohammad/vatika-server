"""Worker mode sign-in (screens 77-80): employee code + phone OTP, then photo and PIN."""

from fastapi import APIRouter
from sqlalchemy import select

from app.api.deps import worker_is_expired
from app.core.config import get_settings
from app.core.db import scoped_session
from app.core.errors import bad_request, forbidden, not_found, too_many, unauthorized
from app.core.security import utcnow, verify_secret
from app.core.text import mask_phone, normalize_phone
from app.models import Tenant, Worker
from app.schemas.auth import LoginOut, OtpSentOut, WorkerOtpRequest, WorkerOtpVerify, WorkerPinLogin
from app.services import audit
from app.services.branding import venue_brief
from app.services.codes import normalize_code
from app.services.otp import consume_otp, issue_otp
from app.services.sessions import bind_device, has_active_device, issue_session

router = APIRouter(prefix="/auth/worker", tags=["auth: worker"])


def next_step(w: Worker) -> str:
    if w.employment_type == "full_time" and not w.photo_key:
        return "register_photo"
    if not w.pin_hash:
        return "set_pin"
    return "home"


async def _usable_worker(session, code: str) -> tuple[Worker, Tenant]:
    row = (
        await session.execute(
            select(Worker, Tenant).join(Tenant, Tenant.id == Worker.tenant_id).where(Worker.code == normalize_code(code))
        )
    ).first()
    if row is None:
        raise not_found("code_not_found", "This code is not right. Check the WhatsApp message.")
    worker, tenant = row
    if tenant.status != "active":
        raise forbidden("venue_paused", "This venue is paused. Ask your manager.")
    if worker.status == "disabled":
        raise forbidden("account_disabled", "Your account is turned off. Ask your manager.")
    if worker_is_expired(worker):
        raise forbidden("code_ended", "This code has ended. Ask your manager.")
    return worker, tenant


@router.post("/otp/request", response_model=OtpSentOut)
async def request_otp(body: WorkerOtpRequest):
    s = get_settings()
    phone = normalize_phone(body.phone)
    async with scoped_session(system=True) as session:
        worker, tenant = await _usable_worker(session, body.code)
        if worker.phone != phone:
            raise bad_request("phone_mismatch", "This code belongs to another phone number.")
        issued = await issue_otp(
            session,
            purpose="worker_login",
            channel="whatsapp",
            destination=phone,
            subject_type="worker",
            subject_id=worker.id,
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
async def verify_otp(body: WorkerOtpVerify):
    otp = await consume_otp(body.challenge_id, body.code, "worker_login")
    async with scoped_session(tenant_id=otp.tenant_id) as session:
        worker = await session.get(Worker, otp.subject_id)
        tenant = await session.get(Tenant, otp.tenant_id)
        if worker is None or tenant is None or worker.status == "disabled":
            raise unauthorized()
        if worker_is_expired(worker):
            raise forbidden("code_ended", "This code has ended. Ask your manager.")
        if worker.status == "invited":
            worker.status = "active"
        worker.last_login_at = utcnow()
        worker.pin_failed_count = 0
        # One phone per worker: logging in here signs out any other phone.
        await bind_device(
            session, subject_type="worker", subject_id=worker.id, tenant_id=tenant.id, device=body.device, exclusive=True
        )
        audit.record(session, actor_type="worker", actor_id=worker.id, action="worker.login.otp", tenant_id=tenant.id)
        tokens = await issue_session(
            session, subject_type="worker", subject_id=worker.id, tenant_id=tenant.id, device_id=body.device.device_id
        )
        return LoginOut(tokens=tokens, next_step=next_step(worker), venue=venue_brief(tenant), role=worker.employment_type, name=worker.name)


@router.post("/pin-login", response_model=LoginOut)
async def pin_login(body: WorkerPinLogin):
    """Quick sign-in on the phone the worker already verified with OTP."""
    s = get_settings()
    error = None
    async with scoped_session(system=True) as session:
        worker, tenant = await _usable_worker(session, body.code)
        if not await has_active_device(session, "worker", worker.id, body.device_id):
            error = unauthorized("new_phone", "New phone. Please sign in with OTP.")
        elif worker.pin_failed_count >= s.worker_pin_max_failures:
            error = too_many("pin_locked", "Too many wrong PINs. Please sign in with OTP.")
        elif not verify_secret(worker.pin_hash, body.pin):
            worker.pin_failed_count += 1  # committed, then we raise below
            left = max(0, s.worker_pin_max_failures - worker.pin_failed_count)
            error = unauthorized("wrong_pin", "This PIN is not right.") if left else too_many(
                "pin_locked", "Too many wrong PINs. Please sign in with OTP."
            )
        else:
            worker.pin_failed_count = 0
            worker.last_login_at = utcnow()
            tokens = await issue_session(
                session, subject_type="worker", subject_id=worker.id, tenant_id=tenant.id, device_id=body.device_id
            )
            result = LoginOut(
                tokens=tokens, next_step=next_step(worker), venue=venue_brief(tenant), role=worker.employment_type, name=worker.name
            )
    if error:
        raise error
    return result
