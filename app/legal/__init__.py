"""Public legal pages for the Play Store listing and the Data safety form.

* /legal/privacy          privacy policy (Play Console: Privacy policy URL)
* /legal/terms            terms of use
* /legal/delete-account   how to delete an account and its data, with a request form
                          (Play Console: Data deletion URL)

No sign-in. Plain HTML, no scripts. The form is rate-limited per IP (app/core/hardening.py) and
has a honeypot field for bots.
"""

import logging
from datetime import date
from pathlib import Path

from fastapi import APIRouter, Request
from fastapi.responses import HTMLResponse
from fastapi.templating import Jinja2Templates

from app.core.config import get_settings
from app.core.db import scoped_session
from app.core.text import normalize_email, normalize_phone
from app.services import audit
from app.services.notify import send_email

BASE = "/legal"
EFFECTIVE = date(2026, 12, 11)

router = APIRouter(prefix=BASE, include_in_schema=False)
templates = Jinja2Templates(directory=str(Path(__file__).parent / "templates"))
log = logging.getLogger("eventflow.legal")


def _page(request: Request, template: str, status: int = 200, **data) -> HTMLResponse:
    s = get_settings()
    ctx = {
        "app": s.legal_app_name,
        "company": s.legal_company,
        "email": s.legal_contact_email,
        "address": s.legal_address,
        "effective": f"{EFFECTIVE.day} {EFFECTIVE.strftime('%B %Y')}",
        "base": BASE,
        **data,
    }
    return templates.TemplateResponse(request, template, ctx, status_code=status)


@router.get("", response_class=HTMLResponse)
@router.get("/", response_class=HTMLResponse)
async def index(request: Request):
    return _page(request, "index.html")


@router.get("/privacy", response_class=HTMLResponse)
async def privacy(request: Request):
    return _page(request, "privacy.html")


@router.get("/terms", response_class=HTMLResponse)
async def terms(request: Request):
    return _page(request, "terms.html")


@router.get("/delete-account", response_class=HTMLResponse)
async def delete_account_page(request: Request):
    return _page(request, "delete_account.html", sent=False, error=None, form={})


@router.post("/delete-account", response_class=HTMLResponse)
async def delete_account_request(request: Request):
    form = await request.form()
    data = {k: str(form.get(k) or "").strip()[:200] for k in ("name", "contact", "venue", "role", "details", "website")}
    if data["website"]:  # honeypot: bots fill every field
        return _page(request, "delete_account.html", sent=True, error=None, form={})
    contact = data["contact"]
    try:
        contact = normalize_email(contact) if "@" in contact else normalize_phone(contact)
    except Exception:  # noqa: BLE001 - any bad input is the same message
        contact = ""
    if len(data["name"]) < 2 or not contact or data["role"] not in ("owner", "staff", "worker", "family"):
        return _page(request, "delete_account.html", status=400, sent=False, form=data,
                     error="Please fill in your name, a valid phone or email, and who you are.")
    async with scoped_session(system=True) as session:
        audit.record(
            session, actor_type="public", actor_id=None, action="data_deletion.requested",
            data={"name": data["name"], "contact": contact, "venue": data["venue"], "role": data["role"],
                  "details": data["details"], "ip": request.client.host if request.client else None},
        )
    s = get_settings()
    try:
        await send_email(
            s.legal_contact_email,
            f"[{s.legal_app_name}] Account deletion request",
            f"Name: {data['name']}\nPhone/email: {contact}\nVenue: {data['venue']}\nRole: {data['role']}\n\n{data['details']}\n\n"
            "Verify the person (OTP to the phone/email above) and complete within 30 days.",
        )
    except Exception:  # noqa: BLE001 - the request is saved in the audit log either way
        log.exception("Could not email the deletion request; it is in the audit log (data_deletion.requested).")
    return _page(request, "delete_account.html", sent=True, error=None, form={})
