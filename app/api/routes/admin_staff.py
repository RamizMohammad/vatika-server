"""Owner invites managers and accountants (screen 52)."""

import uuid

from fastapi import APIRouter, Depends
from sqlalchemy import select

from app.api.deps import Ctx, admin_ctx
from app.core.errors import bad_request, conflict, not_found
from app.core.permissions import OWNER_ONLY, Perm
from app.core.text import normalize_email, normalize_phone
from app.models import User
from app.schemas.venue import ShareOut, StaffInvite, StaffInvited, StaffOut, StaffPatch
from app.services import audit, messages
from app.services.sessions import revoke_all_for

router = APIRouter(prefix="/admin/staff", tags=["admin: staff"])


def _clean_overrides(o: dict[str, bool]) -> dict[str, bool]:
    bad = [k for k in o if k not in Perm._value2member_map_ or Perm(k) in OWNER_ONLY]
    if bad:
        raise bad_request("unknown_permission", f"Cannot set: {', '.join(bad)}")
    return o


@router.get("", response_model=list[StaffOut])
async def list_staff(ctx: Ctx = Depends(admin_ctx(Perm.staff_manage))):
    return (await ctx.session.execute(select(User).order_by(User.role, User.name))).scalars().all()


@router.post("", response_model=StaffInvited, status_code=201)
async def invite_staff(body: StaffInvite, ctx: Ctx = Depends(admin_ctx(Perm.staff_manage))):
    phone = normalize_phone(body.phone)
    email = normalize_email(body.email) if body.email else None
    if (await ctx.session.execute(select(User.id).where(User.phone == phone))).first():
        raise conflict("phone_taken", "Someone at this venue already uses this phone number.")
    if email and (await ctx.session.execute(select(User.id).where(User.email == email))).first():
        raise conflict("email_taken", "Someone at this venue already uses this email.")
    u = User(
        tenant_id=ctx.tenant_id,
        role=body.role,
        status="invited",
        name=body.name,
        phone=phone,
        email=email,
        permission_overrides=_clean_overrides(body.permission_overrides),
        invited_by_id=ctx.id,
    )
    ctx.session.add(u)
    await ctx.session.flush()
    await ctx.session.refresh(u)
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="staff.invite", tenant_id=ctx.tenant_id, entity="user", entity_id=u.id)
    share = messages.share(phone, messages.staff_invite(u.name, ctx.tenant.name, u.role))
    return StaffInvited(staff=StaffOut.model_validate(u), invite=ShareOut(**share))


async def _get(ctx: Ctx, user_id: uuid.UUID) -> User:
    u = await ctx.session.get(User, user_id)
    if u is None:
        raise not_found()
    if u.role == "owner":
        raise bad_request("owner_locked", "The owner cannot be changed here.")
    return u


@router.patch("/{user_id}", response_model=StaffOut)
async def edit_staff(user_id: uuid.UUID, body: StaffPatch, ctx: Ctx = Depends(admin_ctx(Perm.staff_manage))):
    u = await _get(ctx, user_id)
    data = body.model_dump(exclude_unset=True)
    if "permission_overrides" in data:
        u.permission_overrides = _clean_overrides(data.pop("permission_overrides"))
    if data.get("status") == "active" and not u.password_hash:
        data["status"] = "invited"  # cannot activate someone who never set up
    for k, v in data.items():
        setattr(u, k, v)
    if u.status == "disabled":
        await revoke_all_for(ctx.session, "admin", u.id)
    await ctx.session.flush()
    await ctx.session.refresh(u)
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="staff.update", tenant_id=ctx.tenant_id, entity="user", entity_id=u.id, data={"fields": list(body.model_dump(exclude_unset=True))})
    return u


@router.post("/{user_id}/invite", response_model=ShareOut)
async def resend_invite(user_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.staff_manage))):
    u = await _get(ctx, user_id)
    return ShareOut(**messages.share(u.phone, messages.staff_invite(u.name, ctx.tenant.name, u.role)))


@router.get("/{user_id}/photo")
async def staff_photo(user_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.staff_manage))):
    """A47 / A63 people rows. The owner's photo is shown too."""
    from fastapi import Response

    from app.core.storage import get_storage

    u = await ctx.session.get(User, user_id)
    data = await get_storage().aget(u.photo_key) if u and u.photo_key else None
    if data is None:
        raise not_found("no_photo", "No photo yet.")
    return Response(content=data, media_type="image/jpeg", headers={"Cache-Control": "private, no-store"})
