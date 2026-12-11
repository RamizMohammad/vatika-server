"""Admin mode sign-in: owner, manager, accountant (screens 48-51)."""

from fastapi import APIRouter, Depends, Request
from sqlalchemy import select

from app.api.deps import Ctx, admin_ctx
from app.core.config import get_settings
from app.core.db import scoped_session, set_tenant
from app.core.errors import ApiError, bad_request, conflict, forbidden, not_found, unauthorized
from app.core.security import hash_secret, utcnow, verify_secret
from app.core.text import mask_email, mask_phone, normalize_email, normalize_phone
from app.models import Tenant, User
from app.schemas.auth import (
    AdminOtpRequest,
    AdminOtpVerify,
    AdminPasswordLogin,
    AdminSetupIn,
    LoginOut,
    OtpSentOut,
)
from app.services import audit, login_guard
from app.services.branding import venue_brief
from app.services.otp import consume_otp, issue_otp
from app.services.sessions import bind_device, issue_session, issue_setup_token

router = APIRouter(prefix="/auth/admin", tags=["auth: admin"])


def _parse_identifier(raw: str) -> tuple[str, str]:
    raw = raw.strip()
    if "@" in raw:
        return "email", normalize_email(raw)
    return "phone", normalize_phone(raw)


async def _find_admin(session, kind: str, value: str, venue: str | None) -> tuple[User, Tenant]:
    col = User.email if kind == "email" else User.phone
    q = select(User, Tenant).join(Tenant, Tenant.id == User.tenant_id).where(col == value, User.status != "disabled")
    if venue:
        q = q.where(Tenant.slug == venue)
    rows = (await session.execute(q)).all()
    if not rows:
        raise not_found("account_not_found", "We could not find a venue with this. Ask the owner or EventFlow.")
    if len(rows) > 1:
        raise conflict(
            "choose_venue",
            "You work at more than one venue. Choose one.",
            venues=[venue_brief(t).model_dump() for _, t in rows],
        )
    user, tenant = rows[0]
    if tenant.status != "active":
        raise forbidden("venue_paused", "This venue is paused. Please contact EventFlow.")
    return user, tenant


@router.post("/otp/request", response_model=OtpSentOut)
async def request_otp(body: AdminOtpRequest):
    s = get_settings()
    kind, value = _parse_identifier(body.identifier)
    async with scoped_session(system=True) as session:
        user, tenant = await _find_admin(session, kind, value, body.venue)
        issued = await issue_otp(
            session,
            purpose="admin_login",
            channel="email" if kind == "email" else "whatsapp",
            destination=value,
            subject_type="admin",
            subject_id=user.id,
            tenant_id=tenant.id,
        )
    return OtpSentOut(
        challenge_id=issued.challenge.id,
        sent_to=mask_email(value) if kind == "email" else mask_phone(value),
        channel=issued.channel_used,
        expires_in=s.otp_ttl_seconds,
        resend_after=s.otp_resend_cooldown_seconds,
        dev_code=issued.code if s.otp_debug_echo else None,
    )


@router.post("/otp/verify", response_model=LoginOut)
async def verify_otp(body: AdminOtpVerify):
    otp = await consume_otp(body.challenge_id, body.code, "admin_login")
    async with scoped_session(tenant_id=otp.tenant_id) as session:
        user = await session.get(User, otp.subject_id)
        tenant = await session.get(Tenant, otp.tenant_id)
        if user is None or tenant is None or user.status == "disabled":
            raise unauthorized()
        if tenant.status != "active":
            raise forbidden("venue_paused", "This venue is paused. Please contact EventFlow.")
        user.last_login_at = utcnow()
        await bind_device(session, subject_type="admin", subject_id=user.id, tenant_id=tenant.id, device=body.device)
        audit.record(session, actor_type="admin", actor_id=user.id, action="admin.login.otp", tenant_id=tenant.id)
        if user.status == "invited" or not user.password_hash:
            tokens = issue_setup_token(user.id, tenant.id, user.role, body.device.device_id)
            step = "setup_profile"
        else:
            tokens = await issue_session(
                session,
                subject_type="admin",
                subject_id=user.id,
                tenant_id=tenant.id,
                role=user.role,
                device_id=body.device.device_id,
            )
            step = "home"
        return LoginOut(tokens=tokens, next_step=step, venue=venue_brief(tenant), role=user.role, name=user.display_name or user.name)


@router.post("/password-login", response_model=LoginOut)
async def password_login(body: AdminPasswordLogin, request: Request):
    kind, value = _parse_identifier(body.identifier)
    await login_guard.check_not_locked("admin", value)
    ip = request.client.host if request.client else None
    wrong = unauthorized("wrong_password", "Phone/email or password is not right.")
    async with scoped_session(system=True) as session:
        try:
            user, tenant = await _find_admin(session, kind, value, body.venue)
        except ApiError as e:
            if e.code == "account_not_found":
                await login_guard.record_failure("admin", value, ip)
                raise wrong from e
            raise
        if user.status != "active" or not verify_secret(user.password_hash, body.password):
            await login_guard.record_failure("admin", value, ip)
            raise wrong
        await set_tenant(session, tenant.id)
        user.last_login_at = utcnow()
        await bind_device(session, subject_type="admin", subject_id=user.id, tenant_id=tenant.id, device=body.device)
        audit.record(session, actor_type="admin", actor_id=user.id, action="admin.login.password", tenant_id=tenant.id)
        tokens = await issue_session(
            session, subject_type="admin", subject_id=user.id, tenant_id=tenant.id, role=user.role, device_id=body.device.device_id
        )
        return LoginOut(tokens=tokens, next_step="home", venue=venue_brief(tenant), role=user.role, name=user.display_name or user.name)


@router.post("/setup", response_model=LoginOut)
async def finish_setup(body: AdminSetupIn, ctx: Ctx = Depends(admin_ctx(allow_setup=True))):
    """Screen 50: name and password. Screen 51 (fingerprint / PIN lock) stays on the phone."""
    user = ctx.user
    if user.status == "active" and user.password_hash:
        raise bad_request("already_set_up", "Your profile is already set up.")
    if body.email:
        email = normalize_email(body.email)
        taken = (
            await ctx.session.execute(select(User.id).where(User.email == email, User.id != user.id))
        ).first()
        if taken:
            raise conflict("email_taken", "This email is already used by someone else at this venue.")
        user.email = email
    user.name = body.name
    user.display_name = body.display_name
    user.password_hash = hash_secret(body.password)
    user.status = "active"
    await bind_device(ctx.session, subject_type="admin", subject_id=user.id, tenant_id=ctx.tenant_id, device=body.device)
    audit.record(ctx.session, actor_type="admin", actor_id=user.id, action="admin.setup", tenant_id=ctx.tenant_id)
    tokens = await issue_session(
        ctx.session,
        subject_type="admin",
        subject_id=user.id,
        tenant_id=ctx.tenant_id,
        role=user.role,
        device_id=body.device.device_id,
    )
    return LoginOut(tokens=tokens, next_step="home", venue=venue_brief(ctx.tenant), role=user.role, name=user.display_name or user.name)

