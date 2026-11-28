"""A07-A09 home: today's events, what needs the person, and money (only for people who may see it)."""

from fastapi import APIRouter, Depends

from app.api.deps import Ctx, admin_ctx
from app.core.permissions import Perm
from app.services.admin_cards import HomeOut, home

router = APIRouter(prefix="/admin", tags=["admin: home"])


@router.get("/home", response_model=HomeOut)
async def admin_home(ctx: Ctx = Depends(admin_ctx())):
    return await home(ctx.session, ctx.tenant, with_money=Perm.money_view in ctx.perms)
