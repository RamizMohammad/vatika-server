"""In-app updates (Phase 9): the venue team's bell (A10) and the family's Updates (C08).

Push notifications (FCM) can later read the same rows; for now the apps show them when opened.
"""

import uuid
from datetime import timedelta

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.security import utcnow
from app.models import Booking, Notification, Task, Tenant


def admin(session: AsyncSession, tenant_id: uuid.UUID, kind: str, title: str, line: str | None = None, *,
          booking_id: uuid.UUID | None = None, ref_type: str | None = None, ref_id: uuid.UUID | None = None,
          perm: str | None = None, actor_id: uuid.UUID | None = None) -> None:
    """For the venue team. The person who did it has already seen it (marked read for them)."""
    session.add(Notification(
        tenant_id=tenant_id, audience="admin", kind=kind, title=title[:160], line=(line or "")[:300] or None,
        booking_id=booking_id, ref_type=ref_type, ref_id=ref_id, perm=perm, read_by=[str(actor_id)] if actor_id else [],
    ))


def client(session: AsyncSession, tenant_id: uuid.UUID, booking_id: uuid.UUID, kind: str, title: str, line: str | None = None, *,
           ref_type: str | None = None, ref_id: uuid.UUID | None = None) -> None:
    session.add(Notification(
        tenant_id=tenant_id, audience="client", kind=kind, title=title[:160], line=(line or "")[:300] or None,
        booking_id=booking_id, ref_type=ref_type, ref_id=ref_id, read_by=[],
    ))


async def task_stuck(session: AsyncSession, tenant: Tenant, task: Task, reason: str | None, by: str | None) -> None:
    from app.services.tasks import task_rules

    if not task_rules(tenant)["notify_stuck"]:
        return
    admin(session, tenant.id, "task_stuck", f"Task stuck · {task.title}", " · ".join(x for x in (reason, by) if x),
          booking_id=task.booking_id, ref_type="task", ref_id=task.id)


async def photos_ready(session: AsyncSession, task: Task) -> None:
    """Tell the family about new setup photos of a family-visible task (one line per task per hour)."""
    if not (task.family_visible and task.booking_id):
        return
    b = await session.get(Booking, task.booking_id)
    if b is None or not b.show_photos_to_client:
        return
    recent = (await session.execute(
        select(Notification.id).where(Notification.audience == "client", Notification.kind == "photos", Notification.ref_id == task.id,
                                      Notification.created_at > utcnow() - timedelta(hours=1)).limit(1)
    )).scalar()
    if recent is None:
        client(session, task.tenant_id, task.booking_id, "photos", f"New photos: {task.title}", ref_type="task", ref_id=task.id)
