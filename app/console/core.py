"""Shared pieces of the EventFlow Console (Super Admin web panel).

* Sign-in is a browser session: a random token in an HttpOnly cookie, its hash in
  console_sessions (your existing PostgreSQL, no Redis).
* Every page runs inside ``async with console(request) as c:`` - one system-mode
  transaction that commits before the response is returned.
* Every POST must carry the session's CSRF token (hidden ``csrf`` field) and, when the
  browser sends one, an Origin that matches this host.
"""

import hashlib
import hmac
import time
import uuid
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager
from dataclasses import dataclass
from datetime import datetime, timedelta
from pathlib import Path
from urllib.parse import quote, urlparse
from zoneinfo import ZoneInfo

import jwt
from fastapi import Request
from fastapi.responses import HTMLResponse, RedirectResponse
from fastapi.templating import Jinja2Templates
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import get_settings
from app.core.db import scoped_session
from app.core.security import sha256, utcnow
from app.core.text import display_phone
from app.models import ConsoleSession, SuperAdmin, Tenant
from app.services.billing import inr

BASE = "/console"
SESSION_COOKIE = "ef_console"
TRUST_COOKIE = "ef_trust"
PENDING_COOKIE = "ef_2fa"
FLASH_COOKIE = "ef_flash"
IST = ZoneInfo(get_settings().default_timezone)

_HERE = Path(__file__).parent
templates = Jinja2Templates(directory=str(_HERE / "templates"))
STATIC_DIR = _HERE / "static"
_STATIC_VERSION = str(int(time.time()))


# ---------------------------------------------------------------- redirects raised from deep inside a page


class ConsoleRedirect(Exception):
    def __init__(self, url: str):
        self.url = url


async def console_redirect_handler(_: Request, exc: ConsoleRedirect) -> RedirectResponse:
    return RedirectResponse(exc.url, status_code=303)


def redirect(url: str) -> RedirectResponse:
    return RedirectResponse(url, status_code=303)


# ---------------------------------------------------------------- context


@dataclass
class ConsoleCtx:
    request: Request
    session: AsyncSession
    admin: SuperAdmin
    console_session: ConsoleSession

    @property
    def csrf(self) -> str:
        return csrf_for(self.console_session.id)


def csrf_for(session_id: uuid.UUID) -> str:
    key = get_settings().jwt_secret.encode()
    return hmac.new(key, f"console-csrf:{session_id}".encode(), hashlib.sha256).hexdigest()


def same_origin(request: Request) -> bool:
    """A POST must come from this site.

    Origin, when the browser gives a real one, must name this host. Some browsers and privacy settings
    send "Origin: null" (or none) on a site's own forms; then the browser's Sec-Fetch-Site header decides:
    'same-origin' is accepted, 'cross-site' / 'same-site' are refused. Old browsers with neither header
    are accepted (the CSRF token, and SameSite=Strict cookies, still protect every signed-in page).
    """
    origin = request.headers.get("origin")
    fetch_site = (request.headers.get("sec-fetch-site") or "").lower()
    if origin and origin != "null":
        host = (request.headers.get("x-forwarded-host") or request.headers.get("host") or "").split(",")[0].strip().lower()
        o = urlparse(origin)
        # Compare host names (ports differ behind a proxy: the browser saw 443, uvicorn listens on 8001).
        return (o.hostname or "").lower() == host.split(":")[0]
    if fetch_site:
        return fetch_site in ("same-origin", "none")
    return True


async def check_csrf(request: Request, expected: str) -> None:
    if request.method != "POST":
        return
    form = await request.form()
    sent = str(form.get("csrf") or "")
    if not same_origin(request) or not hmac.compare_digest(sent, expected):
        raise ConsoleRedirect(f"{BASE}/home?err=expired")


@asynccontextmanager
async def console(request: Request, *, allow_password_change: bool = False) -> AsyncIterator[ConsoleCtx]:
    token = request.cookies.get(SESSION_COOKIE)
    if not token:
        raise ConsoleRedirect(sign_in_url(request))
    async with scoped_session(system=True) as session:
        cs = (
            await session.execute(select(ConsoleSession).where(ConsoleSession.token_hash == sha256(token)))
        ).scalar_one_or_none()
        now = utcnow()
        if cs is None or cs.revoked_at is not None or cs.expires_at < now:
            raise ConsoleRedirect(sign_in_url(request))
        admin = await session.get(SuperAdmin, cs.admin_id)
        if admin is None or not admin.is_active:
            cs.revoked_at = now
            raise ConsoleRedirect(f"{BASE}/sign-in")
        if admin.must_change_password and not allow_password_change:
            raise ConsoleRedirect(f"{BASE}/password")
        if cs.last_seen_at is None or now - cs.last_seen_at > timedelta(minutes=5):
            cs.last_seen_at = now
        ctx = ConsoleCtx(request=request, session=session, admin=admin, console_session=cs)
        await check_csrf(request, ctx.csrf)
        yield ctx


def sign_in_url(request: Request) -> str:
    nxt = request.url.path
    if request.url.query:
        nxt += "?" + request.url.query
    if request.method != "GET" or not nxt.startswith(BASE) or nxt.startswith(f"{BASE}/sign-in"):
        return f"{BASE}/sign-in"
    return f"{BASE}/sign-in?next={quote(nxt)}"


def safe_next(nxt: str | None) -> str:
    if nxt and nxt.startswith(BASE + "/") and not nxt.startswith("//") and "\\" not in nxt:
        return nxt
    return f"{BASE}/home"


# ---------------------------------------------------------------- cookies


def set_cookie(response, name: str, value: str, max_age: int) -> None:
    response.set_cookie(
        name,
        value,
        max_age=max_age,
        path=BASE,
        httponly=True,
        secure=get_settings().cookie_secure,
        samesite="strict",
    )


def clear_cookie(response, name: str) -> None:
    response.delete_cookie(name, path=BASE, secure=get_settings().cookie_secure, httponly=True, samesite="strict")


def _sign(payload: dict, seconds: int) -> str:
    return jwt.encode({**payload, "exp": int(time.time()) + seconds}, get_settings().jwt_secret, algorithm="HS256")


def _unsign(token: str | None, typ: str) -> dict | None:
    if not token:
        return None
    try:
        data = jwt.decode(token, get_settings().jwt_secret, algorithms=["HS256"])
    except jwt.PyJWTError:
        return None
    return data if data.get("typ") == typ else None


def sign_pending(admin_id: uuid.UUID, challenge_id: uuid.UUID, nxt: str) -> str:
    return _sign({"typ": "console_2fa", "sub": str(admin_id), "chl": str(challenge_id), "next": nxt}, 600)


def read_pending(request: Request) -> dict | None:
    return _unsign(request.cookies.get(PENDING_COOKIE), "console_2fa")


# ---------------------------------------------------------------- flash toasts (S99.5)


def flash(response, message: str, *, link: str | None = None, link_text: str | None = None, kind: str = "ok"):
    set_cookie(response, FLASH_COOKIE, _sign({"typ": "flash", "m": message, "l": link, "lt": link_text, "k": kind}, 60), 60)
    return response


def take_flash(request: Request) -> dict | None:
    return _unsign(request.cookies.get(FLASH_COOKIE), "flash")


# ---------------------------------------------------------------- rendering


def render(request: Request, template: str, ctx: ConsoleCtx | None = None, *, status: int = 200, **data) -> HTMLResponse:
    f = take_flash(request)
    context = {
        "request": request,
        "admin": ctx.admin if ctx else None,
        "csrf": ctx.csrf if ctx else "",
        "flash": f,
        "base": BASE,
        "static_v": _STATIC_VERSION,
        **data,
    }
    response = templates.TemplateResponse(request, template, context, status_code=status)
    if f:
        clear_cookie(response, FLASH_COOKIE)
    return response


# ---------------------------------------------------------------- template filters


def _local(d: datetime | None) -> datetime | None:
    if d is None:
        return None
    return d.astimezone(IST) if d.tzinfo else d


def f_date(d) -> str:
    if d is None:
        return ""
    if isinstance(d, datetime):
        d = _local(d)
    return f"{d.day} {d.strftime('%b %Y')}"


def f_datetime(d: datetime | None) -> str:
    d = _local(d)
    if d is None:
        return ""
    return f"{d.day} {d.strftime('%b %Y')}, {d.strftime('%I:%M %p').lstrip('0')}"


def f_ago(d: datetime | None) -> str:
    if d is None:
        return "never"
    secs = int((utcnow() - d).total_seconds())
    if secs < 60:
        return "just now"
    if secs < 3600:
        m = secs // 60
        return f"{m} minute{'s' if m != 1 else ''} ago"
    if secs < 86400:
        h = secs // 3600
        return f"{h} hour{'s' if h != 1 else ''} ago"
    days = secs // 86400
    if days < 30:
        return f"{days} day{'s' if days != 1 else ''} ago"
    return f_date(d)


def f_initials(name: str | None) -> str:
    words = [w for w in (name or "").replace("-", " ").split() if w[:1].isalpha()]
    return ("".join(w[0] for w in words[:2]) or "?").upper()


def f_num(n) -> str:
    """Indian grouping without the rupee sign: 150000 -> 1,50,000."""
    if n is None:
        return ""
    return inr(n, symbol="")


def logo_path(t: Tenant) -> str | None:
    if not t.logo_key:
        return None
    s = get_settings()
    stamp = int(t.updated_at.timestamp()) if t.updated_at else 0
    return f"{s.api_prefix}/public/venues/{t.slug}/logo?v={stamp}"


def greeting() -> str:
    h = datetime.now(IST).hour
    return "Good morning" if h < 12 else "Good afternoon" if h < 17 else "Good evening"


def today_long() -> str:
    d = datetime.now(IST)
    return f"{d.strftime('%A')}, {d.day} {d.strftime('%b %Y')}"


templates.env.filters.update(
    inr=inr, date=f_date, datetime=f_datetime, ago=f_ago, initials=f_initials, num=f_num, phone=display_phone
)
templates.env.globals.update(logo_path=logo_path, greeting=greeting, today_long=today_long, BASE=BASE)
