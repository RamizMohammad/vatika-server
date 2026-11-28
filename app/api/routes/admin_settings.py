"""Admin mode, Phase 5: my profile (A64) and the venue profile (A54)."""

import re
from datetime import datetime

from fastapi import APIRouter, Depends
from pydantic import BaseModel, Field, field_validator
from sqlalchemy import select, update

from app.api.deps import Ctx, admin_ctx
from app.api.routes.admin_me import AdminMeOut, me
from app.core.errors import bad_request, conflict
from app.core.permissions import Perm
from app.core.security import hash_secret, utcnow, verify_secret
from app.core.text import normalize_email, normalize_phone
from app.models import Device, RefreshSession, User
from app.schemas.platform import BrandingOut
from app.services import audit
from app.services.branding import branding

router = APIRouter(prefix="/admin", tags=["admin: settings"])


# ---------------------------------------------------------------- A64 my profile


class MePatch(BaseModel):
    name: str | None = Field(default=None, min_length=2, max_length=120)
    display_name: str | None = Field(default=None, max_length=80)
    email: str | None = Field(default=None, max_length=160)


@router.patch("/me", response_model=AdminMeOut)
async def edit_me(body: MePatch, ctx: Ctx = Depends(admin_ctx())):
    u = ctx.user
    data = body.model_dump(exclude_unset=True)
    if "email" in data:
        email = normalize_email(data["email"]) if data["email"] else None
        if email:
            taken = (await ctx.session.execute(select(User.id).where(User.email == email, User.id != u.id))).first()
            if taken:
                raise conflict("email_taken", "This email is already used by someone else at this venue.")
        u.email = email
    if data.get("name"):
        u.name = data["name"].strip()
    if "display_name" in data:
        u.display_name = (data["display_name"] or "").strip() or None
    u.updated_at = utcnow()
    audit.record(ctx.session, actor_type="admin", actor_id=u.id, action="admin.profile", tenant_id=ctx.tenant_id, data={"fields": list(data)})
    return await me(ctx)


class PasswordIn(BaseModel):
    current_password: str | None = None
    new_password: str = Field(min_length=8, max_length=128)


@router.post("/me/password", status_code=204)
async def change_password(body: PasswordIn, ctx: Ctx = Depends(admin_ctx())):
    """Other phones stay signed in; use 'Sign out other phones' for that."""
    u = ctx.user
    if u.password_hash and not verify_secret(u.password_hash, body.current_password or ""):
        raise bad_request("wrong_password", "Password is not right.")
    u.password_hash = hash_secret(body.new_password)
    u.updated_at = utcnow()
    audit.record(ctx.session, actor_type="admin", actor_id=u.id, action="admin.password", tenant_id=ctx.tenant_id)


class DeviceOut(BaseModel):
    name: str | None
    platform: str | None
    last_seen_at: datetime | None
    created_at: datetime
    this_phone: bool


@router.get("/me/devices", response_model=list[DeviceOut])
async def my_devices(ctx: Ctx = Depends(admin_ctx())):
    rows = (
        await ctx.session.execute(
            select(Device)
            .where(Device.subject_type == "admin", Device.subject_id == ctx.id, Device.revoked_at.is_(None))
            .order_by(Device.last_seen_at.desc().nullslast(), Device.created_at.desc())
        )
    ).scalars().all()
    return [
        DeviceOut(name=d.name, platform=d.platform, last_seen_at=d.last_seen_at, created_at=d.created_at, this_phone=d.device_id == ctx.device_id)
        for d in rows
    ]


@router.post("/me/sign-out-others", status_code=204)
async def sign_out_others(ctx: Ctx = Depends(admin_ctx())):
    now = utcnow()
    q = update(RefreshSession).where(
        RefreshSession.subject_type == "admin",
        RefreshSession.subject_id == ctx.id,
        RefreshSession.revoked_at.is_(None),
    )
    if ctx.sid:
        q = q.where(RefreshSession.id != ctx.sid)
    await ctx.session.execute(q.values(revoked_at=now))
    d = update(Device).where(Device.subject_type == "admin", Device.subject_id == ctx.id, Device.revoked_at.is_(None))
    if ctx.device_id:
        d = d.where(Device.device_id != ctx.device_id)
    await ctx.session.execute(d.values(revoked_at=now))
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="admin.sign_out_others", tenant_id=ctx.tenant_id)


# ---------------------------------------------------------------- A54 venue profile

GSTIN_RE = re.compile(r"^[0-9]{2}[A-Z0-9]{10}[0-9A-Z]{3}$")


class VenueProfileOut(BaseModel):
    branding: BrandingOut
    business_type: str
    address: str | None
    phone: str | None
    email: str | None
    website: str | None
    gstin: str | None


class VenueProfilePatch(BaseModel):
    """Name, logo and colours are set by EventFlow (Super Admin console), not here."""

    tagline: str | None = Field(default=None, max_length=160)
    address: str | None = Field(default=None, max_length=500)
    phone: str | None = None
    email: str | None = Field(default=None, max_length=160)
    website: str | None = Field(default=None, max_length=200)
    gstin: str | None = None

    @field_validator("gstin")
    @classmethod
    def _gstin(cls, v: str | None) -> str | None:
        if v is None or not v.strip():
            return None
        v = v.strip().upper()
        if not GSTIN_RE.match(v):
            raise ValueError("GSTIN should be 15 letters and numbers, like 09ABCDE1234F1Z5")
        return v


def _profile(ctx: Ctx) -> VenueProfileOut:
    t = ctx.tenant
    return VenueProfileOut(
        branding=branding(t), business_type=t.business_type, address=t.address,
        phone=t.phone, email=t.email, website=t.website, gstin=t.gstin,
    )


@router.get("/venue", response_model=VenueProfileOut)
async def get_venue(ctx: Ctx = Depends(admin_ctx())):
    return _profile(ctx)


@router.patch("/venue", response_model=VenueProfileOut)
async def edit_venue(body: VenueProfilePatch, ctx: Ctx = Depends(admin_ctx(Perm.settings_manage))):
    t = ctx.tenant
    data = body.model_dump(exclude_unset=True)
    if data.get("phone"):
        data["phone"] = normalize_phone(data["phone"])
    if data.get("email"):
        data["email"] = normalize_email(data["email"])
    for k, v in data.items():
        setattr(t, k, (v.strip() or None) if isinstance(v, str) else v)
    t.updated_at = utcnow()
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="venue.profile", tenant_id=ctx.tenant_id, data={"fields": list(data)})
    return _profile(ctx)


# ---------------------------------------------------------------- A53 'Help on WhatsApp'


class HelpOut(BaseModel):
    phone: str | None
    email: str | None
    whatsapp_url: str | None


@router.get("/help", response_model=HelpOut)
async def help_contact(ctx: Ctx = Depends(admin_ctx())):
    """EventFlow support contact from the console's platform settings (S10)."""
    from app.core.db import system_mode
    from app.services import messages
    from app.services.platform_config import get_section

    async with system_mode(ctx.session, ctx.tenant_id):
        general = await get_section(ctx.session, "general")
    phone = (general.get("support_phone") or "").strip() or None
    text = f"Namaste, I need help with EventFlow for {ctx.tenant.name}."
    return HelpOut(phone=phone, email=(general.get("support_email") or None), whatsapp_url=messages.share(phone, text)["whatsapp_url"] if phone else None)
