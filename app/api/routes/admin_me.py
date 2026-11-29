"""Admin mode: who am I, and the venue's own settings (departments, spaces, permissions)."""

import uuid
from decimal import Decimal

from fastapi import APIRouter, Depends, File, Response, UploadFile
from pydantic import BaseModel, Field
from sqlalchemy import select
from sqlalchemy.orm.attributes import flag_modified

from app.api.deps import Ctx, admin_ctx
from app.core.errors import bad_request, conflict, not_found
from app.core.permissions import EDITABLE_ROLES, OWNER_ONLY, Perm, role_permissions
from app.core.security import utcnow
from app.core.storage import clean_photo, get_storage
from app.models import Department, Space
from app.schemas.platform import BrandingOut
from app.schemas.venue import (
    DepartmentIn,
    DepartmentOut,
    DepartmentPatch,
    PermissionsOut,
    RolePermissions,
    SpaceIn,
    SpaceOut,
    SpacePatch,
)
from app.services import audit
from app.services.branding import branding

router = APIRouter(prefix="/admin", tags=["admin"])


class AdminMeOut(BaseModel):
    id: uuid.UUID
    role: str
    status: str
    name: str
    display_name: str | None
    phone: str | None
    email: str | None
    setup_complete: bool
    has_photo: bool = False
    permissions: list[str]
    venue: BrandingOut


@router.get("/me", response_model=AdminMeOut)
async def me(ctx: Ctx = Depends(admin_ctx(allow_setup=True))):
    u = ctx.user
    return AdminMeOut(
        id=u.id,
        role=u.role,
        status=u.status,
        name=u.name,
        display_name=u.display_name,
        phone=u.phone,
        email=u.email,
        setup_complete=ctx.scope == "full",
        has_photo=bool(u.photo_key),
        permissions=sorted(p.value for p in ctx.perms),
        venue=branding(ctx.tenant),
    )


# ---------------------------------------------------------------- departments


@router.put("/me/photo", response_model=AdminMeOut)
async def upload_my_photo(file: UploadFile = File(...), ctx: Ctx = Depends(admin_ctx(allow_setup=True))):
    """A04 'Add photo'. Re-encoded as JPEG without location data."""
    u = ctx.user
    jpeg = clean_photo(await file.read())
    u.photo_key = await get_storage().aput(f"tenants/{ctx.tenant_id}/users/{u.id}/photo.jpg", jpeg)
    u.updated_at = utcnow()
    audit.record(ctx.session, actor_type="admin", actor_id=u.id, action="admin.photo", tenant_id=ctx.tenant_id)
    return await me(ctx)


@router.get("/me/photo")
async def my_photo(ctx: Ctx = Depends(admin_ctx(allow_setup=True))):
    data = await get_storage().aget(ctx.user.photo_key) if ctx.user.photo_key else None
    if data is None:
        raise not_found("no_photo", "No photo yet.")
    return Response(content=data, media_type="image/jpeg", headers={"Cache-Control": "private, no-store"})


@router.get("/departments", response_model=list[DepartmentOut])
async def list_departments(ctx: Ctx = Depends(admin_ctx())):
    rows = await ctx.session.execute(select(Department).order_by(Department.sort_order, Department.name))
    return rows.scalars().all()


@router.post("/departments", response_model=DepartmentOut, status_code=201)
async def add_department(body: DepartmentIn, ctx: Ctx = Depends(admin_ctx(Perm.settings_manage))):
    if (await ctx.session.execute(select(Department.id).where(Department.name == body.name))).first():
        raise conflict("department_exists", "A department with this name already exists.")
    d = Department(tenant_id=ctx.tenant_id, **body.model_dump())
    ctx.session.add(d)
    await ctx.session.flush()
    await ctx.session.refresh(d)
    return d


@router.patch("/departments/{dept_id}", response_model=DepartmentOut)
async def edit_department(dept_id: uuid.UUID, body: DepartmentPatch, ctx: Ctx = Depends(admin_ctx(Perm.settings_manage))):
    d = await ctx.session.get(Department, dept_id)
    if d is None:
        raise not_found()
    for k, v in body.model_dump(exclude_unset=True).items():
        setattr(d, k, v)
    await ctx.session.flush()
    await ctx.session.refresh(d)
    return d


# ---------------------------------------------------------------- spaces


@router.get("/spaces", response_model=list[SpaceOut])
async def list_spaces(ctx: Ctx = Depends(admin_ctx())):
    return (await ctx.session.execute(select(Space).order_by(Space.name))).scalars().all()


@router.post("/spaces", response_model=SpaceOut, status_code=201)
async def add_space(body: SpaceIn, ctx: Ctx = Depends(admin_ctx(Perm.settings_manage))):
    if (await ctx.session.execute(select(Space.id).where(Space.name == body.name))).first():
        raise conflict("space_exists", "A space with this name already exists.")
    sp = Space(tenant_id=ctx.tenant_id, **body.model_dump())
    ctx.session.add(sp)
    await ctx.session.flush()
    await ctx.session.refresh(sp)
    return sp


@router.patch("/spaces/{space_id}", response_model=SpaceOut)
async def edit_space(space_id: uuid.UUID, body: SpacePatch, ctx: Ctx = Depends(admin_ctx(Perm.settings_manage))):
    sp = await ctx.session.get(Space, space_id)
    if sp is None:
        raise not_found()
    for k, v in body.model_dump(exclude_unset=True).items():
        setattr(sp, k, v)
    await ctx.session.flush()
    await ctx.session.refresh(sp)
    return sp


# ---------------------------------------------------------------- permissions (screen 74)


def _permissions_out(settings: dict) -> PermissionsOut:
    return PermissionsOut(
        all_permissions=[p.value for p in Perm],
        owner_only=sorted(p.value for p in OWNER_ONLY),
        roles=RolePermissions(
            manager=sorted(p.value for p in role_permissions("manager", settings)),
            accountant=sorted(p.value for p in role_permissions("accountant", settings)),
        ),
    )


@router.get("/settings/permissions", response_model=PermissionsOut)
async def get_permissions(ctx: Ctx = Depends(admin_ctx())):
    return _permissions_out(ctx.tenant.settings)


@router.put("/settings/permissions", response_model=PermissionsOut)
async def set_permissions(body: RolePermissions, ctx: Ctx = Depends(admin_ctx(Perm.permissions_manage))):
    clean: dict[str, list[str]] = {}
    for role in EDITABLE_ROLES:
        values = getattr(body, role)
        unknown = [v for v in values if v not in Perm._value2member_map_]
        if unknown:
            raise bad_request("unknown_permission", f"Unknown: {', '.join(unknown)}")
        clean[role] = sorted({v for v in values if Perm(v) not in OWNER_ONLY})
    settings = dict(ctx.tenant.settings or {})
    settings["role_permissions"] = clean
    ctx.tenant.settings = settings
    flag_modified(ctx.tenant, "settings")
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="permissions.update", tenant_id=ctx.tenant_id, data=clean)
    return _permissions_out(settings)


class VenueSettings(BaseModel):
    client_grace_days: int = Field(default=30, ge=0, le=365)
    tentative_hold_days: int = Field(default=7, ge=1, le=60)
    hold_reminder_days: int = Field(default=2, ge=0, le=30, description="Remind the venue this many days before a hold ends")
    slot_buffer_minutes: int = Field(default=60, ge=0, le=720, description="Set-up / clean-up gap kept free between two events in a space")
    gst_enabled: bool = False
    default_tax_rate: Decimal = Field(default=Decimal(18), ge=0, le=28)
    invoice_terms: list[str] | None = Field(default=None, max_length=12)
    bank_details: str | None = Field(default=None, max_length=500, description="Printed under 'Pay to' on invoices")


@router.get("/settings/venue", response_model=VenueSettings)
async def get_venue_settings(ctx: Ctx = Depends(admin_ctx())):
    return VenueSettings(**{k: v for k, v in (ctx.tenant.settings or {}).items() if k in VenueSettings.model_fields})


@router.put("/settings/venue", response_model=VenueSettings)
async def set_venue_settings(body: VenueSettings, ctx: Ctx = Depends(admin_ctx(Perm.settings_manage))):
    settings = dict(ctx.tenant.settings or {})
    settings.update(body.model_dump(mode="json"))
    ctx.tenant.settings = settings
    flag_modified(ctx.tenant, "settings")
    return body
