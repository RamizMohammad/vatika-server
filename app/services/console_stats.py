"""Numbers for the EventFlow Console: dashboard (S02), venues list (S03), venue usage (S04)."""

import os
import shutil
import uuid
from dataclasses import dataclass, field
from datetime import UTC, date, datetime, timedelta
from pathlib import Path

from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.security import utcnow
from app.core.storage import get_storage
from app.models import AuditLog, Booking, Plan, Space, SuperAdmin, Tenant, User, Worker

GB = 1024**3


def month_start(d: datetime) -> datetime:
    return d.replace(day=1, hour=0, minute=0, second=0, microsecond=0)


def prev_month_start(d: datetime) -> datetime:
    return month_start(month_start(d) - timedelta(days=1))


def quarter_start(d: datetime) -> datetime:
    return month_start(d).replace(month=((d.month - 1) // 3) * 3 + 1)


def dir_bytes(path: Path) -> int:
    total = 0
    if not path.exists():
        return 0
    for root, _, files in os.walk(path):
        for f in files:
            try:
                total += (Path(root) / f).stat().st_size
            except OSError:
                pass
    return total


def tenant_storage_bytes(tenant_id: uuid.UUID) -> int:
    return dir_bytes(get_storage().root / "tenants" / str(tenant_id))


def fmt_bytes(n: int) -> str:
    if n >= GB:
        return f"{n / GB:.1f} GB"
    if n >= 1024**2:
        return f"{n / 1024**2:.0f} MB"
    return f"{max(n, 0) / 1024:.0f} KB"


async def plans_by_code(session: AsyncSession) -> dict[str, Plan]:
    return {p.code: p for p in (await session.execute(select(Plan).order_by(Plan.sort_order))).scalars().all()}


async def owners_by_tenant(session: AsyncSession) -> dict[uuid.UUID, User]:
    return {u.tenant_id: u for u in (await session.execute(select(User).where(User.role == "owner"))).scalars().all()}


def owner_state(t: Tenant, owner: User | None) -> str:
    """One word for the owner status pill: signed_in | invite_sent | paused | no_owner."""
    if t.status == "paused":
        return "paused"
    if owner is None:
        return "no_owner"
    return "signed_in" if owner.status == "active" else "invite_sent"


# ---------------------------------------------------------------- dashboard


@dataclass
class Attention:
    tenant: Tenant
    line: str
    action: str  # "resend" | "open"


@dataclass
class Dashboard:
    active_venues: int = 0
    added_this_quarter: int = 0
    owners_not_signed_in: int = 0
    oldest_invite_days: int | None = None
    bookings_this_month: int = 0
    bookings_change_pct: int | None = None
    storage_used_pct: int = 0
    storage_line: str = ""
    attention: list[Attention] = field(default_factory=list)
    activity: list[dict] = field(default_factory=list)


async def dashboard(session: AsyncSession) -> Dashboard:
    now = utcnow()
    d = Dashboard()
    tenants = (await session.execute(select(Tenant))).scalars().all()
    by_id = {t.id: t for t in tenants}
    owners = await owners_by_tenant(session)

    d.active_venues = sum(1 for t in tenants if t.status == "active")
    q = quarter_start(now)
    d.added_this_quarter = sum(1 for t in tenants if t.created_at and t.created_at >= q)

    waiting = [(t, owners[t.id]) for t in tenants if t.status == "active" and t.id in owners and owners[t.id].status != "active"]
    d.owners_not_signed_in = len(waiting)
    if waiting:
        d.oldest_invite_days = max((now - o.created_at).days for _, o in waiting)

    this_m, last_m = month_start(now), prev_month_start(now)
    d.bookings_this_month = (await session.execute(select(func.count()).select_from(Booking).where(Booking.created_at >= this_m))).scalar_one()
    # Compare with the same number of days of last month.
    same_point = last_m + (now - this_m)
    last = (
        await session.execute(
            select(func.count()).select_from(Booking).where(Booking.created_at >= last_m, Booking.created_at < same_point)
        )
    ).scalar_one()
    if last:
        d.bookings_change_pct = round((d.bookings_this_month - last) * 100 / last)

    root = get_storage().root
    usage = shutil.disk_usage(root)
    d.storage_used_pct = round(usage.used * 100 / usage.total) if usage.total else 0
    d.storage_line = f"{fmt_bytes(usage.used)} of {fmt_bytes(usage.total)}"

    # Needs attention: owner invites not opened for 2+ days, then trials ending within 7 days.
    for t, o in sorted(waiting, key=lambda x: x[1].created_at):
        days = (now - o.created_at).days
        if days >= 2:
            d.attention.append(Attention(t, f"Owner invite not opened for {days} days", "resend"))
    for t in tenants:
        if t.status == "active" and t.trial_ends_at and now <= t.trial_ends_at <= now + timedelta(days=7):
            left = (t.trial_ends_at - now).days
            d.attention.append(Attention(t, "Trial ends today" if left == 0 else f"Trial ends in {left} days", "open"))
    d.attention = d.attention[:6]

    d.activity = await activity(session, limit=8, by_id=by_id)
    return d


# ---------------------------------------------------------------- activity


_ACTIONS = {
    "tenant.create": "Venue created",
    "tenant.view": "Venue data opened in the console",
    "tenant.update": "Venue details changed",
    "tenant.logo": "Logo changed",
    "tenant.pause": "Venue paused",
    "tenant.resume": "Venue made active again",
    "tenant.plan": "Plan changed",
    "tenant.invite": "Owner invite sent again",
    "plan.update": "Plan edited",
    "settings.update": "Platform settings changed",
    "console.team_add": "Team member added",
    "console.team_update": "Team member changed",
    "console.password_reset": "Team password reset",
}
_HIDDEN = {"tenant.view", "platform.login", "console.login", "console.login_failed", "console.logout"}


async def activity(
    session: AsyncSession,
    *,
    limit: int = 10,
    tenant_id: uuid.UUID | None = None,
    by_id: dict[uuid.UUID, Tenant] | None = None,
) -> list[dict]:
    """Readable recent activity. Platform-wide: Loopax team actions. One venue: everything recorded for it."""
    stmt = select(AuditLog).order_by(AuditLog.created_at.desc()).limit(limit)
    if tenant_id:
        stmt = stmt.where(AuditLog.tenant_id == tenant_id)
    else:
        stmt = stmt.where(AuditLog.actor_type == "platform", AuditLog.action.not_in(_HIDDEN))
    rows = (await session.execute(stmt)).scalars().all()
    if by_id is None:
        ids = {r.tenant_id for r in rows if r.tenant_id}
        by_id = {t.id: t for t in (await session.execute(select(Tenant).where(Tenant.id.in_(ids)))).scalars().all()} if ids else {}
    admin_ids = {r.actor_id for r in rows if r.actor_type == "platform" and r.actor_id}
    admins = (
        {a.id: a for a in (await session.execute(select(SuperAdmin).where(SuperAdmin.id.in_(admin_ids)))).scalars().all()}
        if admin_ids
        else {}
    )
    out = []
    for r in rows:
        who = admins[r.actor_id].name if r.actor_type == "platform" and r.actor_id in admins else _actor_word(r.actor_type)
        venue = by_id.get(r.tenant_id).name if r.tenant_id and r.tenant_id in by_id else None
        what = _ACTIONS.get(r.action) or r.action.replace(".", " ").replace("_", " ").capitalize()
        out.append({"when": r.created_at, "who": who, "what": what, "venue": venue, "action": r.action})
    return out


def _actor_word(t: str) -> str:
    return {"admin": "Venue team", "worker": "Worker", "client": "Family", "system": "EventFlow"}.get(t, t.title())


# ---------------------------------------------------------------- venues list


@dataclass
class VenueRow:
    tenant: Tenant
    owner: User | None
    state: str
    plan_name: str
    bookings_this_month: int


async def venue_rows(session: AsyncSession, *, q: str | None = None, state: str | None = None) -> tuple[list[VenueRow], dict[str, int]]:
    tenants = (await session.execute(select(Tenant).order_by(Tenant.name))).scalars().all()
    owners = await owners_by_tenant(session)
    plans = await plans_by_code(session)
    since = month_start(utcnow())
    counts = dict(
        (
            await session.execute(
                select(Booking.tenant_id, func.count()).where(Booking.created_at >= since).group_by(Booking.tenant_id)
            )
        ).all()
    )
    rows = []
    for t in tenants:
        o = owners.get(t.id)
        rows.append(VenueRow(t, o, owner_state(t, o), plans[t.plan].name if t.plan in plans else t.plan.title(), counts.get(t.id, 0)))

    totals = {
        "all": len(rows),
        "active": sum(1 for r in rows if r.tenant.status == "active"),
        "invite": sum(1 for r in rows if r.state == "invite_sent"),
        "paused": sum(1 for r in rows if r.state == "paused"),
    }
    if q:
        needle = q.strip().lower()
        rows = [
            r
            for r in rows
            if needle in r.tenant.name.lower()
            or needle in (r.tenant.address or "").lower()
            or needle in r.tenant.slug
            or (r.owner and (needle in r.owner.name.lower() or needle in (r.owner.phone or "") or needle in (r.owner.email or "")))
        ]
    if state == "active":
        rows = [r for r in rows if r.tenant.status == "active"]
    elif state == "invite":
        rows = [r for r in rows if r.state == "invite_sent"]
    elif state == "paused":
        rows = [r for r in rows if r.state == "paused"]
    return rows, totals


# ---------------------------------------------------------------- one venue


@dataclass
class Usage:
    workers: int
    max_workers: int | None
    storage_bytes: int
    storage_gb: int | None
    bookings_this_year: int
    spaces: int
    max_spaces: int | None

    @staticmethod
    def pct(used: float, limit: float | None) -> int:
        if not limit:
            return 0
        return min(100, round(used * 100 / limit))

    @property
    def workers_pct(self) -> int:
        return self.pct(self.workers, self.max_workers)

    @property
    def storage_pct(self) -> int:
        return self.pct(self.storage_bytes, self.storage_gb * GB if self.storage_gb else None)

    @property
    def spaces_pct(self) -> int:
        return self.pct(self.spaces, self.max_spaces)

    @property
    def storage_line(self) -> str:
        return f"{fmt_bytes(self.storage_bytes)} of {self.storage_gb} GB" if self.storage_gb else f"{fmt_bytes(self.storage_bytes)} · no limit"


async def venue_usage(session: AsyncSession, t: Tenant, plan: Plan | None) -> Usage:
    workers = (
        await session.execute(select(func.count()).select_from(Worker).where(Worker.tenant_id == t.id, Worker.status != "disabled"))
    ).scalar_one()
    spaces = (
        await session.execute(select(func.count()).select_from(Space).where(Space.tenant_id == t.id, Space.is_active.is_(True)))
    ).scalar_one()
    year = datetime.now(UTC).year
    bookings = (
        await session.execute(
            select(func.count())
            .select_from(Booking)
            .where(
                Booking.tenant_id == t.id,
                Booking.status != "cancelled",
                Booking.start_date >= date(year, 1, 1),
                Booking.start_date <= date(year, 12, 31),
            )
        )
    ).scalar_one()
    return Usage(
        workers=workers,
        max_workers=plan.max_workers if plan else None,
        storage_bytes=tenant_storage_bytes(t.id),
        storage_gb=plan.storage_gb if plan else None,
        bookings_this_year=bookings,
        spaces=spaces,
        max_spaces=plan.max_spaces if plan else None,
    )


async def venue_counts_by_plan(session: AsyncSession) -> dict[str, int]:
    return dict((await session.execute(select(Tenant.plan, func.count()).group_by(Tenant.plan))).all())
