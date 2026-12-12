"""Token refresh, sign out, and the Loopax platform login."""

from fastapi import APIRouter, Request
from sqlalchemy import select

from app.api.deps import worker_is_expired
from app.core.config import get_settings
from app.core.db import scoped_session
from app.core.errors import not_found, unauthorized
from app.core.security import sha256, utcnow, verify_secret
from app.core.text import normalize_email
from app.models import Booking, RefreshSession, SuperAdmin, Tenant, User, Worker
from app.schemas.auth import PlatformLogin, RefreshIn, TokenOut
from app.services import audit, login_guard
from app.services.sessions import access_for, issue_session, rotate_refresh

router = APIRouter(prefix="/auth", tags=["auth"])


@router.post("/refresh", response_model=TokenOut)
async def refresh(body: RefreshIn):
    """Swap a refresh token for a new pair. The old refresh token stops working."""
    async with scoped_session(system=True) as session:
        rs, new_refresh = await rotate_refresh(session, body.refresh_token, body.device_id)
        role = None
        if rs.tenant_id:
            tenant = await session.get(Tenant, rs.tenant_id)
            if tenant is None or tenant.status != "active":
                rs.revoked_at = utcnow()
                raise unauthorized("venue_paused", "This venue is paused.")
        if rs.subject_type == "admin":
            user = await session.get(User, rs.subject_id)
            if user is None or user.status != "active":
                raise unauthorized("account_disabled", "Your account is turned off.")
            role = user.role
        elif rs.subject_type == "worker":
            w = await session.get(Worker, rs.subject_id)
            if w is None or w.status == "disabled" or worker_is_expired(w):
                raise unauthorized("code_ended", "This code has ended. Ask your manager.")
        elif rs.subject_type == "client":
            b = await session.get(Booking, rs.subject_id)
            if b is None or b.status == "cancelled" or b.client_code_expires_at < utcnow():
                raise unauthorized("code_ended", "This booking code has ended.")
        elif rs.subject_type == "platform":
            a = await session.get(SuperAdmin, rs.subject_id)
            if a is None or not a.is_active:
                raise unauthorized()
        return TokenOut(
            access_token=access_for(rs, role),
            refresh_token=new_refresh,
            expires_in=get_settings().access_token_minutes * 60,
            scope="full",
        )


@router.post("/logout", status_code=204)
async def logout(body: RefreshIn):
    async with scoped_session(system=True) as session:
        rs = (
            await session.execute(select(RefreshSession).where(RefreshSession.token_hash == sha256(body.refresh_token)))
        ).scalar_one_or_none()
        if rs and rs.revoked_at is None:
            rs.revoked_at = utcnow()


@router.post("/platform/login", response_model=TokenOut, tags=["platform"])
async def platform_login(body: PlatformLogin, request: Request):
    """Password-only Super Admin sign-in for scripts and tests. It skips the console's email code,
    so it is turned off in staging/prod unless PLATFORM_API_LOGIN=true."""
    if not get_settings().platform_login_allowed:
        raise not_found()
    email = normalize_email(body.email)
    await login_guard.check_not_locked("platform", email)
    async with scoped_session(system=True) as session:
        admin = (await session.execute(select(SuperAdmin).where(SuperAdmin.email == email))).scalar_one_or_none()
        if admin is None or not admin.is_active or not verify_secret(admin.password_hash, body.password):
            await login_guard.record_failure("platform", email, request.client.host if request.client else None)
            raise unauthorized("wrong_password", "Email or password is not right.")
        audit.record(session, actor_type="platform", actor_id=admin.id, action="platform.login")
        return await issue_session(session, subject_type="platform", subject_id=admin.id, tenant_id=None)
