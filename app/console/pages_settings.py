"""S10 Platform settings: General, Messages, Security, Team."""

import logging
import secrets
import uuid

from fastapi import APIRouter, Request
from sqlalchemy import select

from app.console.core import BASE, console, flash, redirect, render
from app.core.config import get_settings
from app.core.errors import ApiError
from app.core.security import hash_secret, utcnow
from app.core.text import normalize_email, normalize_phone
from app.models import ConsoleSession, SuperAdmin
from app.services import audit
from app.services.notify import send_email, send_sms, send_whatsapp_otp
from app.services.platform_config import SESSION_HOURS_CHOICES, get_section, set_section

router = APIRouter()
log = logging.getLogger("eventflow.console")
TABS = ("general", "messages", "security", "team")


def senders() -> list[dict]:
    """What the server is set up to send with (from .env). Secrets are never shown."""
    s = get_settings()
    sms_ok = s.sms_provider == "twilio" and bool(s.twilio_account_sid and s.twilio_sms_from)
    wa_ok = s.whatsapp_provider == "twilio" and bool(s.twilio_account_sid and s.twilio_whatsapp_from and s.twilio_whatsapp_otp_content_sid)
    mail_ok = s.email_provider == "smtp" and bool(s.smtp_host)

    def state(provider: str, ok: bool, good: str) -> tuple[str, str]:
        if provider == "console":
            return "waiting", "Test mode (prints to server log)"
        if provider == "none":
            return "todo", "Turned off"
        return ("done", good) if ok else ("stuck", "Details missing in .env")

    sms = state(s.sms_provider, sms_ok, "Connected")
    wa = state(s.whatsapp_provider, wa_ok, "Template approved")
    mail = state(s.email_provider, mail_ok, "Connected")
    return [
        {"key": "sms", "title": "SMS sender", "icon": "sms", "pill": sms, "line": f"From: {s.twilio_sms_from}" if s.twilio_sms_from else "Twilio SMS", "to": "Mobile number"},
        {"key": "whatsapp", "title": "WhatsApp sender", "icon": "chat", "pill": wa,
         "line": f"Code template: {s.twilio_whatsapp_otp_content_sid}" if s.twilio_whatsapp_otp_content_sid else "Twilio WhatsApp code template", "to": "WhatsApp number"},
        {"key": "email", "title": "Email sender", "icon": "mail", "pill": mail, "line": f"From: {s.smtp_from}", "to": "Email address"},
    ]


async def _page(request: Request, c, tab: str, *, status: int = 200, **extra):
    tab = tab if tab in TABS else "general"
    data = {
        "tab": tab,
        "general": await get_section(c.session, "general"),
        "security": await get_section(c.session, "security"),
        "hours_choices": SESSION_HOURS_CHOICES,
        "senders": senders(),
    }
    if tab == "team":
        data["team"] = (await c.session.execute(select(SuperAdmin).order_by(SuperAdmin.created_at))).scalars().all()
    data.update(extra)
    return render(request, "settings.html", c, nav="settings", status=status, **data)


@router.get("/settings")
async def settings_page(request: Request, tab: str = "general"):
    async with console(request) as c:
        return await _page(request, c, tab)


# ---------------------------------------------------------------- general


@router.post("/settings/general")
async def save_general(request: Request):
    async with console(request) as c:
        form = await request.form()
        raw_days = str(form.get("trial_days") or "").strip()
        phone = str(form.get("support_phone") or "").strip()
        email = str(form.get("support_email") or "").strip()
        error = None
        if not raw_days.isdigit() or not 1 <= int(raw_days) <= 90:
            error = "Trial length must be between 1 and 90 days."
        if not error and phone:
            try:
                phone = normalize_phone(phone)
            except ApiError as e:
                error = e.message
        if not error and email and "@" not in email:
            error = "Support email is not right."
        if error:
            return await _page(request, c, "general", error=error, status=400)
        await set_section(c.session, "general", {"trial_days": int(raw_days), "support_phone": phone, "support_email": normalize_email(email) if email else ""}, c.admin.id)
        audit.record(c.session, actor_type="platform", actor_id=c.admin.id, action="settings.update", data={"section": "general"})
    return flash(redirect(f"{BASE}/settings?tab=general"), "Saved")


# ---------------------------------------------------------------- security


@router.post("/settings/security")
async def save_security(request: Request):
    async with console(request) as c:
        form = await request.form()
        two_step = form.get("two_step") == "on"
        hours = str(form.get("session_hours") or "12")
        hours = int(hours) if hours.isdigit() and int(hours) in SESSION_HOURS_CHOICES else 12
        if two_step and get_settings().email_provider == "console" and get_settings().is_prod:
            return await _page(request, c, "security", error="Set up the email sender before turning on two-step sign-in.", status=400)
        await set_section(c.session, "security", {"two_step": two_step, "session_hours": hours}, c.admin.id)
        audit.record(c.session, actor_type="platform", actor_id=c.admin.id, action="settings.update", data={"section": "security"})
    return flash(redirect(f"{BASE}/settings?tab=security"), "Saved. New session length applies at the next sign-in.")


# ---------------------------------------------------------------- messages: test buttons


@router.post("/settings/messages/test")
async def test_sender(request: Request):
    async with console(request) as c:
        form = await request.form()
        channel = str(form.get("channel") or "")
        to = str(form.get("to") or "").strip()
        try:
            if channel == "email":
                if "@" not in to:
                    raise ApiError(400, "invalid_email", "Email address is not right.")
                await send_email(normalize_email(to), "EventFlow test message", "This is a test from EventFlow Console. Email sending works.")
            elif channel == "sms":
                await send_sms(normalize_phone(to), "EventFlow test message. SMS sending works.")
            elif channel == "whatsapp":
                if not await send_whatsapp_otp(normalize_phone(to), "123456"):
                    raise ApiError(400, "whatsapp_off", "WhatsApp is not set up. Check the template in .env.")
            else:
                return redirect(f"{BASE}/settings?tab=messages")
        except ApiError as e:
            return await _page(request, c, "messages", error=e.message, test_channel=channel, test_to=to, status=e.status)
        except Exception:  # provider said no: show it calmly, details are in the server log
            log.exception("test message failed")
            return await _page(request, c, "messages", error="Sending failed. The server log has the details.", test_channel=channel, test_to=to, status=502)
        audit.record(c.session, actor_type="platform", actor_id=c.admin.id, action="settings.test_message", data={"channel": channel})
    st = get_settings()
    provider = {"sms": st.sms_provider, "whatsapp": st.whatsapp_provider, "email": st.email_provider}[channel]
    note = " (test mode: see the server log)" if provider == "console" else ""
    return flash(redirect(f"{BASE}/settings?tab=messages"), f"Test sent{note}")


# ---------------------------------------------------------------- team


def _temp_password() -> str:
    alphabet = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKMNPQRSTUVWXYZ23456789"
    return "-".join("".join(secrets.choice(alphabet) for _ in range(4)) for _ in range(3))


async def _sign_out_everywhere(session, admin_id: uuid.UUID) -> None:
    for s in (await session.execute(select(ConsoleSession).where(ConsoleSession.admin_id == admin_id, ConsoleSession.revoked_at.is_(None)))).scalars():
        s.revoked_at = utcnow()


@router.post("/settings/team/add")
async def team_add(request: Request):
    async with console(request) as c:
        form = await request.form()
        name = str(form.get("name") or "").strip()
        email = normalize_email(str(form.get("email") or ""))
        if len(name) < 2 or "@" not in email:
            return await _page(request, c, "team", error="Enter a name and a work email.", status=400)
        if (await c.session.execute(select(SuperAdmin.id).where(SuperAdmin.email == email))).first():
            return await _page(request, c, "team", error="This email is already in the team.", status=400)
        password = _temp_password()
        member = SuperAdmin(name=name, email=email, password_hash=hash_secret(password), must_change_password=True)
        c.session.add(member)
        await c.session.flush()
        audit.record(c.session, actor_type="platform", actor_id=c.admin.id, action="console.team_add", entity="super_admin", entity_id=member.id)
        return await _page(request, c, "team", new_password={"name": name, "email": email, "password": password})


@router.post("/settings/team/{admin_id}/reset")
async def team_reset(admin_id: uuid.UUID, request: Request):
    async with console(request) as c:
        member = await c.session.get(SuperAdmin, admin_id)
        if member is None:
            return redirect(f"{BASE}/settings?tab=team")
        if member.id == c.admin.id:
            return redirect(f"{BASE}/password")  # your own password: change it, do not reset it
        password = _temp_password()
        member.password_hash = hash_secret(password)
        member.must_change_password = True
        await _sign_out_everywhere(c.session, member.id)
        audit.record(c.session, actor_type="platform", actor_id=c.admin.id, action="console.password_reset", entity="super_admin", entity_id=member.id)
        return await _page(request, c, "team", new_password={"name": member.name, "email": member.email, "password": password})


@router.post("/settings/team/{admin_id}/toggle")
async def team_toggle(admin_id: uuid.UUID, request: Request):
    async with console(request) as c:
        member = await c.session.get(SuperAdmin, admin_id)
        if member is None or member.id == c.admin.id:
            return flash(redirect(f"{BASE}/settings?tab=team"), "You cannot turn off your own access.", kind="error")
        if member.is_active:
            active = (await c.session.execute(select(SuperAdmin.id).where(SuperAdmin.is_active.is_(True)))).all()
            if len(active) <= 1:
                return flash(redirect(f"{BASE}/settings?tab=team"), "At least one person must keep access.", kind="error")
        member.is_active = not member.is_active
        if not member.is_active:
            await _sign_out_everywhere(c.session, member.id)
        audit.record(c.session, actor_type="platform", actor_id=c.admin.id, action="console.team_update", entity="super_admin", entity_id=member.id,
                     data={"is_active": member.is_active})
        word = "can sign in again" if member.is_active else "is turned off"
        name = member.name
    return flash(redirect(f"{BASE}/settings?tab=team"), f"{name} {word}.")
