"""S02 Home dashboard."""

import uuid

from fastapi import APIRouter, Request

from app.console.core import BASE, console, flash, redirect, render
from app.models import Tenant
from app.services import audit, console_stats, venues

router = APIRouter()


@router.get("/")
async def root():
    return redirect(f"{BASE}/home")


@router.get("/home")
async def home(request: Request, err: str | None = None):
    async with console(request) as c:
        d = await console_stats.dashboard(c.session)
        return render(request, "home.html", c, nav="home", d=d, err=err)


@router.post("/venues/{tenant_id}/invite")
async def resend_invite(tenant_id: uuid.UUID, request: Request):
    """'Resend' on the dashboard and on venue details. Emails the owner and gives a ready WhatsApp link."""
    async with console(request) as c:
        form = await request.form()
        back = str(form.get("back") or f"{BASE}/venues/{tenant_id}")
        if not back.startswith(BASE + "/"):
            back = f"{BASE}/home"
        t = await c.session.get(Tenant, tenant_id)
        owner = await venues.owner_of(c.session, tenant_id) if t else None
        if t is None or owner is None:
            return flash(redirect(back), "This venue has no owner yet.", kind="error")
        invite = await venues.send_owner_invite(t, owner)
        audit.record(c.session, actor_type="platform", actor_id=c.admin.id, action="tenant.invite", tenant_id=t.id)
    sent_by = "Email sent. " if owner.email else ""
    return flash(redirect(back), f"{sent_by}Invite for {owner.name} is ready.", link=invite.whatsapp_url, link_text="Send on WhatsApp")
