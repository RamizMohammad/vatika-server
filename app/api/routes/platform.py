"""Loopax Super Admin panel: add a venue, set its brand, invite the owner (screens 82-85)."""

import uuid

from fastapi import APIRouter, Depends, File, Query, UploadFile
from sqlalchemy import select

from app.api.deps import Ctx, platform_ctx
from app.core.errors import not_found
from app.core.text import check_hex, normalize_phone, readable_on
from app.models import Tenant, User
from app.schemas.platform import TenantCreate, TenantCreated, TenantOut, TenantPatch
from app.schemas.venue import ShareOut
from app.services import audit, venues
from app.services.branding import branding

router = APIRouter(prefix="/platform", tags=["platform"])


def _out(t: Tenant, owner: User | None) -> TenantOut:
    out = TenantOut.model_validate(t)
    out.branding = branding(t)
    out.owner_status = owner.status if owner else None
    return out


@router.get("/color-check")
async def color_check(color: str = Query(...), ctx: Ctx = Depends(platform_ctx)):
    """Live 'Text is easy to read on this colour' check for the Brand step."""
    return readable_on(check_hex(color))


@router.get("/tenants", response_model=list[TenantOut])
async def list_tenants(ctx: Ctx = Depends(platform_ctx)):
    tenants = (await ctx.session.execute(select(Tenant).order_by(Tenant.created_at.desc()))).scalars().all()
    owners = {
        u.tenant_id: u
        for u in (await ctx.session.execute(select(User).where(User.role == "owner"))).scalars().all()
    }
    return [_out(t, owners.get(t.id)) for t in tenants]


@router.post("/tenants", response_model=TenantCreated, status_code=201)
async def create_tenant(body: TenantCreate, ctx: Ctx = Depends(platform_ctx)):
    tenant, owner, invite = await venues.create_venue(ctx.session, actor_id=ctx.id, body=body)
    return TenantCreated(tenant=_out(tenant, owner), owner_invite=invite)


async def _get(ctx: Ctx, tenant_id: uuid.UUID) -> Tenant:
    t = await ctx.session.get(Tenant, tenant_id)
    if t is None:
        raise not_found()
    return t


@router.get("/tenants/{tenant_id}", response_model=TenantOut)
async def get_tenant(tenant_id: uuid.UUID, ctx: Ctx = Depends(platform_ctx)):
    t = await _get(ctx, tenant_id)
    # 'Opening business data is recorded.'
    audit.record(ctx.session, actor_type="platform", actor_id=ctx.id, action="tenant.view", tenant_id=t.id)
    return _out(t, await venues.owner_of(ctx.session, t.id))


@router.patch("/tenants/{tenant_id}", response_model=TenantOut)
async def update_tenant(tenant_id: uuid.UUID, body: TenantPatch, ctx: Ctx = Depends(platform_ctx)):
    t = await _get(ctx, tenant_id)
    data = body.model_dump(exclude_unset=True)
    for color_field in ("brand_color", "highlight_color"):
        if data.get(color_field):
            data[color_field] = check_hex(data[color_field])
    if data.get("phone"):
        data["phone"] = normalize_phone(data["phone"])
    if data.get("plan"):
        data["plan"] = (await venues.get_plan(ctx.session, data["plan"])).code
    status = data.pop("status", None)
    for k, v in data.items():
        setattr(t, k, v)
    if status:
        await venues.set_status(ctx.session, t, status, ctx.id)
    await ctx.session.flush()
    await ctx.session.refresh(t)
    audit.record(ctx.session, actor_type="platform", actor_id=ctx.id, action="tenant.update", tenant_id=t.id, data={"fields": list(data)})
    return _out(t, await venues.owner_of(ctx.session, t.id))


@router.put("/tenants/{tenant_id}/logo", response_model=TenantOut)
async def upload_logo(tenant_id: uuid.UUID, file: UploadFile = File(...), ctx: Ctx = Depends(platform_ctx)):
    t = await _get(ctx, tenant_id)
    await venues.save_logo(t, await file.read())
    await ctx.session.flush()
    await ctx.session.refresh(t)
    audit.record(ctx.session, actor_type="platform", actor_id=ctx.id, action="tenant.logo", tenant_id=t.id)
    return _out(t, await venues.owner_of(ctx.session, t.id))


@router.post("/tenants/{tenant_id}/owner-invite", response_model=ShareOut)
async def resend_owner_invite(tenant_id: uuid.UUID, ctx: Ctx = Depends(platform_ctx)):
    t = await _get(ctx, tenant_id)
    owner = await venues.owner_of(ctx.session, t.id)
    if owner is None:
        raise not_found("no_owner", "This venue has no owner yet.")
    return await venues.send_owner_invite(t, owner)

