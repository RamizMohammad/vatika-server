import uuid
from datetime import timedelta

from sqlalchemy import select, update
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import get_settings
from app.core.errors import unauthorized
from app.core.security import create_access_token, new_opaque_token, sha256, utcnow
from app.models import Device, RefreshSession
from app.schemas.auth import DeviceIn, TokenOut


async def bind_device(
    session: AsyncSession,
    *,
    subject_type: str,
    subject_id: uuid.UUID,
    tenant_id: uuid.UUID | None,
    device: DeviceIn,
    exclusive: bool = False,
) -> Device:
    """Remember the phone. With exclusive=True (workers) every other phone is signed out."""
    now = utcnow()
    if exclusive:
        await session.execute(
            update(Device)
            .where(
                Device.subject_type == subject_type,
                Device.subject_id == subject_id,
                Device.device_id != device.device_id,
                Device.revoked_at.is_(None),
            )
            .values(revoked_at=now)
        )
        await session.execute(
            update(RefreshSession)
            .where(
                RefreshSession.subject_type == subject_type,
                RefreshSession.subject_id == subject_id,
                RefreshSession.device_id != device.device_id,
                RefreshSession.revoked_at.is_(None),
            )
            .values(revoked_at=now)
        )
    existing = (
        await session.execute(
            select(Device).where(
                Device.subject_type == subject_type,
                Device.subject_id == subject_id,
                Device.device_id == device.device_id,
            )
        )
    ).scalar_one_or_none()
    if existing:
        existing.revoked_at = None
        existing.last_seen_at = now
        existing.platform = device.platform
        existing.name = device.name
        return existing
    d = Device(
        tenant_id=tenant_id,
        subject_type=subject_type,
        subject_id=subject_id,
        device_id=device.device_id,
        platform=device.platform,
        name=device.name,
        last_seen_at=now,
    )
    session.add(d)
    return d


async def has_active_device(session: AsyncSession, subject_type: str, subject_id: uuid.UUID, device_id: str) -> bool:
    row = (
        await session.execute(
            select(Device.id).where(
                Device.subject_type == subject_type,
                Device.subject_id == subject_id,
                Device.device_id == device_id,
                Device.revoked_at.is_(None),
            )
        )
    ).first()
    return row is not None


def _claims(
    subject_type: str,
    subject_id: uuid.UUID,
    tenant_id: uuid.UUID | None,
    role: str | None,
    scope: str,
    sid: uuid.UUID | None,
    device_id: str | None,
    contact_id: uuid.UUID | None,
) -> dict:
    c = {"sub": str(subject_id), "typ": subject_type, "scope": scope}
    if tenant_id:
        c["tid"] = str(tenant_id)
    if role:
        c["role"] = role
    if sid:
        c["sid"] = str(sid)
    if device_id:
        c["dev"] = device_id
    if contact_id:
        c["cid"] = str(contact_id)
    return c


async def issue_session(
    session: AsyncSession,
    *,
    subject_type: str,
    subject_id: uuid.UUID,
    tenant_id: uuid.UUID | None,
    role: str | None = None,
    device_id: str | None = None,
    contact_id: uuid.UUID | None = None,
) -> TokenOut:
    s = get_settings()
    refresh = new_opaque_token()
    rs = RefreshSession(
        id=uuid.uuid4(),
        tenant_id=tenant_id,
        subject_type=subject_type,
        subject_id=subject_id,
        device_id=device_id,
        contact_id=contact_id,
        token_hash=sha256(refresh),
        expires_at=utcnow() + timedelta(days=s.refresh_token_days),
    )
    session.add(rs)
    access = create_access_token(_claims(subject_type, subject_id, tenant_id, role, "full", rs.id, device_id, contact_id))
    return TokenOut(
        access_token=access,
        refresh_token=refresh,
        expires_in=s.access_token_minutes * 60,
        scope="full",
    )


def issue_setup_token(subject_id: uuid.UUID, tenant_id: uuid.UUID, role: str, device_id: str | None) -> TokenOut:
    """Short token for an invited admin who still has to set name and password (screens 50-51)."""
    s = get_settings()
    access = create_access_token(
        _claims("admin", subject_id, tenant_id, role, "setup", None, device_id, None), minutes=s.setup_token_minutes
    )
    return TokenOut(access_token=access, refresh_token=None, expires_in=s.setup_token_minutes * 60, scope="setup")


async def rotate_refresh(session: AsyncSession, refresh_token: str, device_id: str | None) -> tuple[RefreshSession, str]:
    rs = (
        await session.execute(
            select(RefreshSession).where(RefreshSession.token_hash == sha256(refresh_token)).with_for_update()
        )
    ).scalar_one_or_none()
    now = utcnow()
    if rs is None or rs.revoked_at is not None or rs.expires_at < now:
        raise unauthorized("session_ended", "Please sign in again.")
    if rs.device_id and rs.device_id != device_id:
        raise unauthorized("wrong_device", "Please sign in again on this phone.")
    new_token = new_opaque_token()
    rs.token_hash = sha256(new_token)
    rs.last_used_at = now
    return rs, new_token


def access_for(rs: RefreshSession, role: str | None) -> str:
    return create_access_token(
        _claims(rs.subject_type, rs.subject_id, rs.tenant_id, role, "full", rs.id, rs.device_id, rs.contact_id)
    )


async def revoke_session(session: AsyncSession, sid: uuid.UUID) -> None:
    rs = await session.get(RefreshSession, sid)
    if rs and rs.revoked_at is None:
        rs.revoked_at = utcnow()


async def is_session_active(session: AsyncSession, sid: uuid.UUID) -> bool:
    rs = await session.get(RefreshSession, sid)
    return bool(rs and rs.revoked_at is None and rs.expires_at > utcnow())


async def revoke_all_for(session: AsyncSession, subject_type: str, subject_id: uuid.UUID) -> None:
    """Sign a person out everywhere (account turned off, new code made)."""
    now = utcnow()
    await session.execute(
        update(RefreshSession)
        .where(
            RefreshSession.subject_type == subject_type,
            RefreshSession.subject_id == subject_id,
            RefreshSession.revoked_at.is_(None),
        )
        .values(revoked_at=now)
    )
    await session.execute(
        update(Device)
        .where(Device.subject_type == subject_type, Device.subject_id == subject_id, Device.revoked_at.is_(None))
        .values(revoked_at=now)
    )
