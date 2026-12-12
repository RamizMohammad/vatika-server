"""No sign-in needed: venue branding and logo (used after the app learns the venue, and by the website),
venue website enquiries, and the EventFlow product website's demo and account deletion forms."""

import logging
import uuid
from datetime import timedelta

from fastapi import APIRouter, Request, Response
from fastapi.responses import JSONResponse
from sqlalchemy import func, select, text

from app.core.config import get_settings
from app.core.db import scoped_session
from app.core.errors import ApiError, not_found, too_many
from app.core.security import utcnow
from app.core.storage import get_storage
from app.core.text import normalize_phone
from app.models import Booking, Enquiry, Tenant
from app.schemas.bookings import PublicEnquiryIn
from app.schemas.platform import BrandingOut
from app.schemas.website import AccountDeletionIn, DemoRequestIn
from app.services import audit, documents, inapp
from app.services.branding import branding
from app.services.doclinks import read_link
from app.services.notify import send_email

router = APIRouter(tags=["public"])
log = logging.getLogger("eventflow.public")


async def _venue(slug: str) -> Tenant:
    async with scoped_session(system=True) as session:
        t = (await session.execute(select(Tenant).where(Tenant.slug == slug, Tenant.status == "active"))).scalar_one_or_none()
    if t is None:
        raise not_found("venue_not_found", "Venue not found.")
    return t


@router.get("/public/venues/{slug}", response_model=BrandingOut)
async def venue_branding(slug: str):
    return branding(await _venue(slug))


@router.get("/public/venues/{slug}/logo")
async def venue_logo(slug: str):
    t = await _venue(slug)
    data = await get_storage().aget(t.logo_key) if t.logo_key else None
    if data is None:
        raise not_found("no_logo", "This venue has no logo yet.")
    return Response(content=data, media_type="image/png", headers={"Cache-Control": "public, max-age=86400"})


@router.get("/health", tags=["health"])
async def health():
    """Docker health check: 200 when the API and the database answer, 503 when the database does not."""
    try:
        async with scoped_session(system=True) as session:
            await session.execute(text("select 1"))
    except Exception:  # noqa: BLE001 - any database problem means 'not healthy'
        return JSONResponse(status_code=503, content={"status": "error", "db": "unreachable"})
    return {"status": "ok", "db": "ok"}


# ---------------------------------------------------------------- website enquiry form (Phase 4)


@router.post("/public/venues/{slug}/enquiries", status_code=201)
async def website_enquiry(slug: str, body: PublicEnquiryIn, request: Request):
    """The venue website's 'Plan your event' form posts here. Lands in the admin Enquiries inbox."""
    if body.website:  # honeypot filled: a bot. Pretend success.
        return {"ok": True}
    phone = normalize_phone(body.phone)
    # request.client is the real visitor only behind a trusted proxy (FORWARDED_ALLOW_IPS); reading
    # X-Forwarded-For here directly would let anyone fake their IP and skip the limit below.
    ip = (request.client.host if request.client else "")[:64]
    t = await _venue(slug)
    async with scoped_session(tenant_id=t.id) as session:
        since = utcnow() - timedelta(hours=1)
        same_phone = (await session.execute(select(func.count()).select_from(Enquiry).where(Enquiry.phone == phone, Enquiry.created_at > since))).scalar_one()
        same_ip = (await session.execute(select(func.count()).select_from(Enquiry).where(Enquiry.source_ip == ip, Enquiry.created_at > since))).scalar_one() if ip else 0
        if same_phone >= 3 or same_ip >= 10:
            raise too_many("enquiry_limit", "We already have your enquiry. We will call you soon.")
        session.add(
            Enquiry(
                tenant_id=t.id,
                source="website",
                name=body.name.strip(),
                phone=phone,
                email=body.email,
                occasion=body.occasion,
                event_date=body.event_date,
                guests=body.guests,
                space_pref=body.space_pref,
                message=body.message,
                source_ip=ip or None,
                notes=[],
            )
        )
        inapp.admin(session, t.id, "enquiry", "New enquiry from website",
                     ", ".join(x for x in (body.name.strip(), body.occasion, body.event_date.strftime("%d %b") if body.event_date else None) if x),
                     ref_type="enquiry")
    return {"ok": True, "message": f"Thank you! {t.name} will call you soon."}


# ---------------------------------------------------------------- EventFlow product website forms
# Rate limited like every POST under /public (RATE_LIMIT_PUBLIC_FORM_PER_MINUTE per IP).


@router.post("/public/demo-requests", status_code=201)
async def demo_request(body: DemoRequestIn, request: Request):
    """'Book a demo' on the product website. Saved in the audit log and emailed to Loopax."""
    if body.website:  # honeypot
        return {"ok": True}
    phone = normalize_phone(body.phone)
    ip = (request.client.host if request.client else "")[:64] or None
    data = body.model_dump(exclude={"website"}, mode="json") | {"phone": phone, "ip": ip}
    async with scoped_session(system=True) as session:
        audit.record(session, actor_type="public", actor_id=None, action="demo.requested", data=data)
    s = get_settings()
    lines = [
        f"Name: {body.name}", f"Phone: {phone}", f"Email: {body.email or '-'}",
        f"Venue: {body.venue} ({body.venue_type or '-'})", f"City: {body.city}",
        f"Events per month: {body.events_per_month or '-'}", f"Best time to call: {body.call_time or '-'}",
        "", body.message or "",
    ]
    try:
        await send_email(s.legal_contact_email, f"[{s.legal_app_name}] Demo request: {body.venue}, {body.city}", "\n".join(lines))
    except Exception:  # noqa: BLE001 - saved in the audit log either way
        log.exception("Could not email the demo request; it is in the audit log (demo.requested).")
    return {"ok": True}


@router.post("/public/account-deletion", status_code=201)
async def account_deletion(body: AccountDeletionIn, request: Request):
    """The product website's 'Delete my account' form. Same handling as /legal/delete-account."""
    from app.legal import save_deletion_request  # app.legal imports nothing from here; kept local to stay light

    if body.website:  # honeypot
        return {"ok": True}
    data = {
        "name": body.name.strip(), "contact": body.contact.strip(), "role": body.role,
        "venue": (body.venue or "").strip(), "details": (body.details or "").strip(),
    }
    error = await save_deletion_request(data, request.client.host if request.client else None)
    if error:
        raise ApiError(400, "invalid_request", error)
    return {"ok": True, "message": "Request received. We will confirm it with you and finish within 30 days."}


# ---------------------------------------------------------------- shared document links (Phase 4)


@router.get("/public/docs/{token}.pdf")
async def shared_document(token: str):
    """PDF behind a WhatsApp link. Signed, venue-bound, 15 days."""
    claims = read_link(token)
    tid = uuid.UUID(claims["tid"])
    async with scoped_session(tenant_id=tid) as session:
        tenant = await session.get(Tenant, tid)
        booking = await session.get(Booking, uuid.UUID(claims["bid"]))
        if tenant is None or booking is None or tenant.status != "active":
            raise not_found()
        kind = claims["kind"]
        if kind == "invoice":
            data = await documents.invoice(session, tenant, booking)
        elif kind == "receipt":
            data = await documents.receipt(session, tenant, booking, uuid.UUID(claims["pid"]))
        else:
            data = await documents.confirmation(session, tenant, booking, with_money=bool(claims.get("m")))
    return Response(
        content=data,
        media_type="application/pdf",
        headers={"Content-Disposition": f'inline; filename="{kind}-{booking.ref}.pdf"', "Cache-Control": "no-store", "X-Robots-Tag": "noindex"},
    )
