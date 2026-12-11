"""Stops password guessing: wrong passwords are counted per account (in the audit log, so the
count is shared by every worker process), and sign-in pauses after too many in 15 minutes.

The failure is written in its OWN transaction, because the sign-in route then raises an error,
which rolls back the request's transaction.
"""

from datetime import timedelta

from sqlalchemy import func, select

from app.core.config import get_settings
from app.core.db import scoped_session
from app.core.errors import too_many
from app.core.security import utcnow
from app.models import AuditLog
from app.services import audit

WINDOW = timedelta(minutes=15)


async def check_not_locked(kind: str, identifier: str) -> None:
    """Raise 429 when this account had too many wrong passwords recently."""
    async with scoped_session(system=True) as session:
        fails = (
            await session.execute(
                select(func.count())
                .select_from(AuditLog)
                .where(
                    AuditLog.action == f"{kind}.login_failed",
                    AuditLog.created_at > utcnow() - WINDOW,
                    AuditLog.data["id"].astext == identifier,
                )
            )
        ).scalar_one()
    if fails >= get_settings().login_max_failures:
        raise too_many("login_locked", "Too many wrong tries. Please wait 15 minutes, or sign in with OTP.", retry_after=int(WINDOW.total_seconds()))


async def record_failure(kind: str, identifier: str, ip: str | None) -> None:
    async with scoped_session(system=True) as session:
        audit.record(session, actor_type=kind, actor_id=None, action=f"{kind}.login_failed", data={"id": identifier, "ip": ip})
