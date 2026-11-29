"""Venue (tenant) work shared by the platform API and the EventFlow Console."""

import uuid
from datetime import timedelta

from sqlalchemy import select, update
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.errors import bad_request, conflict
from app.core.security import utcnow
from app.core.storage import clean_logo, get_storage
from app.core.text import check_hex, initials_prefix, normalize_email, normalize_phone, slugify
from app.models import Department, Plan, RefreshSession, Space, Tenant, User
from app.schemas.platform import DEFAULT_DEPARTMENTS, TenantCreate
from app.schemas.venue import ShareOut
from app.services import audit, messages
from app.services.notify import send_email
from app.services.platform_config import get_section


async def owner_of(session: AsyncSession, tenant_id: uuid.UUID) -> User | None:
    return (
        await session.execute(select(User).where(User.tenant_id == tenant_id, User.role == "owner"))
    ).scalar_one_or_none()


async def free_prefix(session: AsyncSession, wanted: str) -> str:
    wanted = wanted[:3]
    for c in [wanted] + [wanted + ch for ch in "ABCDEFGHJKLMNPQRSTUVWXYZ"]:
        if not (await session.execute(select(Tenant.id).where(Tenant.code_prefix == c))).first():
            return c
    raise conflict("prefix_taken", "Choose a different code prefix.")


async def get_plan(session: AsyncSession, code: str) -> Plan:
    plan = (await session.execute(select(Plan).where(Plan.code == code, Plan.is_active.is_(True)))).scalar_one_or_none()
    if plan is None:
        raise bad_request("unknown_plan", "Choose one of the plans.")
    return plan


async def send_owner_invite(t: Tenant, owner: User, *, by_email: bool = True) -> ShareOut:
    text = messages.owner_invite(owner.display_name or owner.name, t.name)
    if by_email and owner.email:
        await send_email(owner.email, f"{t.name} is ready on EventFlow", text)
    return ShareOut(**messages.share(owner.phone, text))


async def save_logo(t: Tenant, data: bytes) -> None:
    t.logo_key = await get_storage().aput(f"tenants/{t.id}/logo.png", clean_logo(data))


async def create_venue(
    session: AsyncSession,
    *,
    actor_id: uuid.UUID,
    body: TenantCreate,
    logo: bytes | None = None,
    email_invite: bool = True,
) -> tuple[Tenant, User, ShareOut]:
    """Make the venue, its spaces and departments, the invited owner, and send the invite."""
    slug = body.slug or slugify(body.name)
    if (await session.execute(select(Tenant.id).where(Tenant.slug == slug))).first():
        raise conflict("slug_taken", "This venue id is already used.", slug=slug)
    prefix = await free_prefix(session, body.code_prefix or initials_prefix(body.name))
    plan = await get_plan(session, body.plan)
    trial_days = int((await get_section(session, "general"))["trial_days"])

    tenant = Tenant(
        id=uuid.uuid4(),
        slug=slug,
        code_prefix=prefix,
        name=body.name,
        tagline=body.tagline,
        business_type=body.business_type,
        address=body.address,
        phone=normalize_phone(body.phone) if body.phone else None,
        email=normalize_email(body.email) if body.email else None,
        website=body.website,
        gstin=body.gstin,
        brand_color=check_hex(body.brand_color),
        highlight_color=check_hex(body.highlight_color) if body.highlight_color else None,
        plan=plan.code,
        trial_ends_at=utcnow() + timedelta(days=trial_days) if body.trial else None,
        settings={},
    )
    session.add(tenant)
    await session.flush()

    for sp in body.spaces:
        session.add(Space(tenant_id=tenant.id, **sp.model_dump()))
    if body.departments is None:
        for i, (name, hi) in enumerate(DEFAULT_DEPARTMENTS):
            session.add(Department(tenant_id=tenant.id, name=name, name_hi=hi, sort_order=i))
    else:
        for d in body.departments:
            session.add(Department(tenant_id=tenant.id, **d.model_dump()))

    owner = User(
        tenant_id=tenant.id,
        role="owner",
        status="invited",
        name=body.owner.name,
        phone=normalize_phone(body.owner.phone),
        email=normalize_email(body.owner.email) if body.owner.email else None,
        permission_overrides={},
    )
    session.add(owner)
    if logo:
        await save_logo(tenant, logo)
    await session.flush()
    await session.refresh(tenant)
    audit.record(
        session, actor_type="platform", actor_id=actor_id, action="tenant.create", tenant_id=tenant.id, entity="tenant", entity_id=tenant.id
    )
    invite = await send_owner_invite(tenant, owner, by_email=email_invite)
    return tenant, owner, invite


async def set_status(session: AsyncSession, t: Tenant, status: str, actor_id: uuid.UUID) -> None:
    """Pause or resume a venue. Pausing signs every phone of that venue out at once."""
    if status not in ("active", "paused") or t.status == status:
        return
    now = utcnow()
    t.status = status
    t.paused_at = now if status == "paused" else None
    if status == "paused":
        await session.execute(
            update(RefreshSession)
            .where(RefreshSession.tenant_id == t.id, RefreshSession.revoked_at.is_(None))
            .values(revoked_at=now)
        )
    audit.record(session, actor_type="platform", actor_id=actor_id, action=f"tenant.{'pause' if status == 'paused' else 'resume'}", tenant_id=t.id)
    await session.flush()
