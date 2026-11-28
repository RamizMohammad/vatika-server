"""Who is calling, and a database session scoped to their venue.

Each protected route takes ONE context dependency (platform_ctx, admin_ctx(...), worker_ctx,
client_ctx). It decodes the token, opens a transaction with the right row-level-security
context, re-checks that the account, venue and session are still active, and checks permissions.
"""

import uuid
from collections.abc import AsyncIterator, Callable
from dataclasses import dataclass, field

import jwt
from fastapi import Depends
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.db import scoped_session
from app.core.errors import forbidden, unauthorized
from app.core.permissions import Perm, effective_permissions
from app.core.security import decode_access_token, utcnow
from app.models import Booking, BookingContact, SuperAdmin, Tenant, User, Worker
from app.services.sessions import is_session_active

_bearer = HTTPBearer(auto_error=False)


@dataclass
class Ctx:
    session: AsyncSession
    type: str
    id: uuid.UUID
    tenant: Tenant | None = None
    role: str | None = None
    scope: str = "full"
    sid: uuid.UUID | None = None
    device_id: str | None = None
    perms: set[Perm] = field(default_factory=set)
    user: User | None = None
    worker: Worker | None = None
    booking: Booking | None = None
    contact: BookingContact | None = None
    super_admin: SuperAdmin | None = None

    @property
    def tenant_id(self) -> uuid.UUID | None:
        return self.tenant.id if self.tenant else None

    def require(self, *perms: Perm) -> None:
        missing = [p for p in perms if p not in self.perms]
        if missing:
            raise forbidden()


def _claims(creds: HTTPAuthorizationCredentials | None) -> dict:
    if creds is None or creds.scheme.lower() != "bearer":
        raise unauthorized()
    try:
        return decode_access_token(creds.credentials)
    except jwt.ExpiredSignatureError as e:
        raise unauthorized("token_expired", "Session expired. Refreshing...") from e
    except jwt.PyJWTError as e:
        raise unauthorized() from e


async def _check_sid(session: AsyncSession, claims: dict) -> uuid.UUID | None:
    sid = uuid.UUID(claims["sid"]) if claims.get("sid") else None
    if sid and not await is_session_active(session, sid):
        raise unauthorized("session_ended", "Please sign in again.")
    return sid


async def _tenant(session: AsyncSession, claims: dict) -> Tenant:
    tenant = await session.get(Tenant, uuid.UUID(claims["tid"]))
    if tenant is None:
        raise unauthorized()
    if tenant.status != "active":
        raise forbidden("venue_paused", "This venue is paused. Please contact EventFlow.")
    return tenant


# ---------------------------------------------------------------- platform


async def platform_ctx(creds: HTTPAuthorizationCredentials | None = Depends(_bearer)) -> AsyncIterator[Ctx]:
    claims = _claims(creds)
    if claims.get("typ") != "platform":
        raise forbidden()
    async with scoped_session(system=True) as session:
        admin = await session.get(SuperAdmin, uuid.UUID(claims["sub"]))
        if admin is None or not admin.is_active:
            raise unauthorized()
        sid = await _check_sid(session, claims)
        yield Ctx(session=session, type="platform", id=admin.id, sid=sid, super_admin=admin)


# ---------------------------------------------------------------- admin mode


def admin_ctx(*perms: Perm, allow_setup: bool = False) -> Callable[..., AsyncIterator[Ctx]]:
    async def dep(creds: HTTPAuthorizationCredentials | None = Depends(_bearer)) -> AsyncIterator[Ctx]:
        claims = _claims(creds)
        if claims.get("typ") != "admin":
            raise forbidden()
        scope = claims.get("scope", "full")
        if scope == "setup" and not allow_setup:
            raise forbidden("finish_setup", "Please finish setting up your profile first.")
        tid = uuid.UUID(claims["tid"])
        async with scoped_session(tenant_id=tid) as session:
            tenant = await _tenant(session, claims)
            user = await session.get(User, uuid.UUID(claims["sub"]))
            if user is None or user.status == "disabled":
                raise unauthorized("account_disabled", "Your account is turned off. Ask the owner.")
            if scope == "full" and user.status != "active":
                raise unauthorized()
            sid = await _check_sid(session, claims)
            ctx = Ctx(
                session=session,
                type="admin",
                id=user.id,
                tenant=tenant,
                role=user.role,
                scope=scope,
                sid=sid,
                device_id=claims.get("dev"),
                perms=effective_permissions(user.role, tenant.settings, user.permission_overrides),
                user=user,
            )
            if perms:
                ctx.require(*perms)
            yield ctx

    return dep


# ---------------------------------------------------------------- worker mode


def worker_is_expired(w: Worker) -> bool:
    return w.employment_type == "one_time" and w.valid_until is not None and w.valid_until < utcnow()


async def worker_ctx(creds: HTTPAuthorizationCredentials | None = Depends(_bearer)) -> AsyncIterator[Ctx]:
    claims = _claims(creds)
    if claims.get("typ") != "worker":
        raise forbidden()
    async with scoped_session(tenant_id=uuid.UUID(claims["tid"])) as session:
        tenant = await _tenant(session, claims)
        worker = await session.get(Worker, uuid.UUID(claims["sub"]))
        if worker is None or worker.status == "disabled":
            raise unauthorized("account_disabled", "Your account is turned off. Ask your manager.")
        if worker_is_expired(worker):
            raise unauthorized("code_ended", "This code has ended. Ask your manager.")
        sid = await _check_sid(session, claims)
        yield Ctx(
            session=session,
            type="worker",
            id=worker.id,
            tenant=tenant,
            sid=sid,
            device_id=claims.get("dev"),
            worker=worker,
        )


# ---------------------------------------------------------------- client mode


async def client_ctx(creds: HTTPAuthorizationCredentials | None = Depends(_bearer)) -> AsyncIterator[Ctx]:
    claims = _claims(creds)
    if claims.get("typ") != "client":
        raise forbidden()
    async with scoped_session(tenant_id=uuid.UUID(claims["tid"])) as session:
        tenant = await _tenant(session, claims)
        booking = await session.get(Booking, uuid.UUID(claims["sub"]))
        contact = await session.get(BookingContact, uuid.UUID(claims["cid"])) if claims.get("cid") else None
        if booking is None or contact is None or contact.booking_id != booking.id:
            raise unauthorized()
        if booking.client_code_expires_at < utcnow() or booking.status == "cancelled":
            raise unauthorized("code_ended", "This booking code has ended.")
        sid = await _check_sid(session, claims)
        yield Ctx(
            session=session,
            type="client",
            id=booking.id,
            tenant=tenant,
            sid=sid,
            device_id=claims.get("dev"),
            booking=booking,
            contact=contact,
        )
