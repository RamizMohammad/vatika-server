"""S01 Sign in, the two-step email code, forgot password, change password, sign out."""

import uuid
from datetime import timedelta

from fastapi import APIRouter, Request
from sqlalchemy import func, select

from app.console.core import (
    BASE,
    PENDING_COOKIE,
    SESSION_COOKIE,
    TRUST_COOKIE,
    clear_cookie,
    console,
    flash,
    read_pending,
    redirect,
    render,
    safe_next,
    same_origin,
    set_cookie,
    sign_pending,
)
from app.core.db import scoped_session
from app.core.errors import ApiError
from app.core.security import hash_secret, new_opaque_token, sha256, utcnow, verify_secret
from app.core.text import mask_email, normalize_email
from app.models import AuditLog, ConsoleSession, ConsoleTrustedBrowser, SuperAdmin
from app.services import audit
from app.services.otp import consume_otp, issue_otp
from app.services.platform_config import get_section

router = APIRouter()

MAX_FAILS = 8  # wrong passwords per email in 15 minutes
TRUST_DAYS = 90
MIN_PASSWORD = 10


def _client_ip(request: Request) -> str | None:
    return request.client.host if request.client else None


async def _start_session(session, request: Request, admin: SuperAdmin, response):
    hours = int((await get_section(session, "security"))["session_hours"])
    token = new_opaque_token()
    session.add(
        ConsoleSession(
            id=uuid.uuid4(),
            admin_id=admin.id,
            token_hash=sha256(token),
            user_agent=(request.headers.get("user-agent") or "")[:300],
            ip=_client_ip(request),
            expires_at=utcnow() + timedelta(hours=hours),
            last_seen_at=utcnow(),
        )
    )
    admin.last_login_at = utcnow()
    audit.record(session, actor_type="platform", actor_id=admin.id, action="console.login", data={"ip": _client_ip(request)})
    set_cookie(response, SESSION_COOKIE, token, hours * 3600)
    clear_cookie(response, PENDING_COOKIE)
    return response


async def _trusted(session, request: Request, admin: SuperAdmin) -> bool:
    token = request.cookies.get(TRUST_COOKIE)
    if not token:
        return False
    tb = (
        await session.execute(
            select(ConsoleTrustedBrowser).where(
                ConsoleTrustedBrowser.token_hash == sha256(token),
                ConsoleTrustedBrowser.admin_id == admin.id,
                ConsoleTrustedBrowser.expires_at > utcnow(),
            )
        )
    ).scalar_one_or_none()
    if tb:
        tb.last_used_at = utcnow()
    return tb is not None


# ---------------------------------------------------------------- S01 sign in


@router.get("/sign-in")
async def sign_in_page(request: Request, next: str | None = None):
    return render(request, "sign_in.html", next=safe_next(next), email="", error=None)


@router.post("/sign-in")
async def sign_in(request: Request):
    if not same_origin(request):
        return redirect(f"{BASE}/sign-in")
    form = await request.form()
    email = normalize_email(str(form.get("email") or ""))
    password = str(form.get("password") or "")
    nxt = safe_next(str(form.get("next") or ""))

    def again(msg: str, status: int = 400):
        return render(request, "sign_in.html", next=nxt, email=email, error=msg, status=status)

    if not email or not password:
        return again("Please enter your email and password.")

    async with scoped_session(system=True) as session:
        since = utcnow() - timedelta(minutes=15)
        fails = (
            await session.execute(
                select(func.count())
                .select_from(AuditLog)
                .where(
                    AuditLog.action == "console.login_failed",
                    AuditLog.created_at > since,
                    AuditLog.data["email"].astext == email,
                )
            )
        ).scalar_one()
        if fails >= MAX_FAILS:
            return again("Too many wrong tries. Please wait 15 minutes and try again.", 429)

        admin = (await session.execute(select(SuperAdmin).where(SuperAdmin.email == email))).scalar_one_or_none()
        if admin is None or not admin.is_active or not verify_secret(admin.password_hash, password):
            audit.record(session, actor_type="platform", actor_id=None, action="console.login_failed", data={"email": email, "ip": _client_ip(request)})
            response = again("Email or password is not right.", 401)
        else:
            security = await get_section(session, "security")
            if security["two_step"] and not await _trusted(session, request, admin):
                try:
                    issued = await issue_otp(
                        session,
                        purpose="console_login",
                        channel="email",
                        destination=admin.email,
                        subject_type="platform",
                        subject_id=admin.id,
                        tenant_id=None,
                    )
                except ApiError as e:
                    return again(e.message, e.status)
                response = redirect(f"{BASE}/sign-in/code")
                set_cookie(response, PENDING_COOKIE, sign_pending(admin.id, issued.challenge.id, nxt), 600)
            else:
                response = await _start_session(session, request, admin, redirect(nxt))
    return response


# ---------------------------------------------------------------- two-step email code


@router.get("/sign-in/code")
async def code_page(request: Request):
    pending = read_pending(request)
    if not pending:
        return redirect(f"{BASE}/sign-in")
    async with scoped_session(system=True) as session:
        admin = await session.get(SuperAdmin, uuid.UUID(pending["sub"]))
        where = mask_email(admin.email) if admin else ""
    return render(request, "sign_in_code.html", where=where, error=None)


@router.post("/sign-in/code")
async def code_submit(request: Request):
    pending = read_pending(request)
    if not pending or not same_origin(request):
        return redirect(f"{BASE}/sign-in")
    form = await request.form()
    code = "".join(ch for ch in str(form.get("code") or "") if ch.isdigit())
    remember = form.get("remember") == "on"
    try:
        verified = await consume_otp(uuid.UUID(pending["chl"]), code, "console_login")
    except ApiError as e:
        async with scoped_session(system=True) as session:
            admin = await session.get(SuperAdmin, uuid.UUID(pending["sub"]))
            where = mask_email(admin.email) if admin else ""
        return render(request, "sign_in_code.html", where=where, error=e.message, status=400)
    if str(verified.subject_id) != pending["sub"]:
        return redirect(f"{BASE}/sign-in")

    async with scoped_session(system=True) as session:
        admin = await session.get(SuperAdmin, uuid.UUID(pending["sub"]))
        if admin is None or not admin.is_active:
            return redirect(f"{BASE}/sign-in")
        response = await _start_session(session, request, admin, redirect(safe_next(pending.get("next"))))
        if remember:
            token = new_opaque_token()
            session.add(
                ConsoleTrustedBrowser(admin_id=admin.id, token_hash=sha256(token), expires_at=utcnow() + timedelta(days=TRUST_DAYS))
            )
            set_cookie(response, TRUST_COOKIE, token, TRUST_DAYS * 86400)
    return response


@router.post("/sign-in/code/resend")
async def code_resend(request: Request):
    pending = read_pending(request)
    if not pending or not same_origin(request):
        return redirect(f"{BASE}/sign-in")
    async with scoped_session(system=True) as session:
        admin = await session.get(SuperAdmin, uuid.UUID(pending["sub"]))
        if admin is None or not admin.is_active:
            return redirect(f"{BASE}/sign-in")
        try:
            issued = await issue_otp(
                session,
                purpose="console_login",
                channel="email",
                destination=admin.email,
                subject_type="platform",
                subject_id=admin.id,
                tenant_id=None,
            )
        except ApiError as e:
            return render(request, "sign_in_code.html", where=mask_email(admin.email), error=e.message, status=e.status)
        response = redirect(f"{BASE}/sign-in/code")
        set_cookie(response, PENDING_COOKIE, sign_pending(admin.id, issued.challenge.id, pending.get("next") or ""), 600)
    return response


# ---------------------------------------------------------------- forgot / change password, sign out


@router.get("/forgot")
async def forgot(request: Request):
    return render(request, "forgot.html")


@router.get("/password")
async def password_page(request: Request):
    async with console(request, allow_password_change=True) as c:
        return render(request, "password.html", c, error=None, forced=c.admin.must_change_password)


@router.post("/password")
async def password_change(request: Request):
    async with console(request, allow_password_change=True) as c:
        form = await request.form()
        current, new, again = (str(form.get(k) or "") for k in ("current", "new", "again"))
        error = None
        if not verify_secret(c.admin.password_hash, current):
            error = "Your current password is not right."
        elif len(new) < MIN_PASSWORD:
            error = f"Use at least {MIN_PASSWORD} characters."
        elif new != again:
            error = "The two new passwords are not the same."
        elif new == current:
            error = "Choose a password different from the current one."
        if error:
            return render(request, "password.html", c, error=error, forced=c.admin.must_change_password, status=400)
        c.admin.password_hash = hash_secret(new)
        c.admin.must_change_password = False
        # Sign out every other browser of this person.
        others = (
            await c.session.execute(
                select(ConsoleSession).where(
                    ConsoleSession.admin_id == c.admin.id, ConsoleSession.id != c.console_session.id, ConsoleSession.revoked_at.is_(None)
                )
            )
        ).scalars().all()
        for s in others:
            s.revoked_at = utcnow()
        audit.record(c.session, actor_type="platform", actor_id=c.admin.id, action="console.password_change")
    return flash(redirect(f"{BASE}/home"), "Password changed")


@router.post("/sign-out")
async def sign_out(request: Request):
    async with console(request, allow_password_change=True) as c:
        c.console_session.revoked_at = utcnow()
        audit.record(c.session, actor_type="platform", actor_id=c.admin.id, action="console.logout")
    response = redirect(f"{BASE}/sign-in")
    clear_cookie(response, SESSION_COOKIE)
    return response
