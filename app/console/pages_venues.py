"""S03 Venues list, S04 Venue details, S05-S08 Add venue, edit details, brand, plan, pause."""

import logging
import uuid
from datetime import UTC, datetime, time, timedelta

from fastapi import APIRouter, Request, Response
from fastapi.responses import JSONResponse
from pydantic import ValidationError
from sqlalchemy import select

from app.console.core import BASE, IST, ConsoleRedirect, console, flash, redirect, render
from app.core.errors import ApiError
from app.core.security import utcnow
from app.core.storage import clean_logo, get_storage
from app.core.text import check_hex, normalize_email, normalize_phone, readable_on, slugify
from app.models import ConsoleDraft, Department, Plan, Space, Tenant, User, Worker
from app.schemas.platform import DEFAULT_DEPARTMENTS, TenantCreate
from app.services import audit, console_stats, messages, venues
from app.services.platform_config import get_section

router = APIRouter()
log = logging.getLogger("eventflow.console")

BUSINESS_TYPES = [("banquet_hall", "Banquet hall"), ("lawn", "Lawn"), ("hotel", "Hotel"), ("farmhouse", "Farmhouse")]
SPACE_KINDS = [("hall", "Hall"), ("lawn", "Lawn"), ("rooms", "Guest rooms"), ("other", "Other")]
# Eight curated brand colours (S06): wine, emerald, navy, plum, teal, saffron, charcoal, rose
SWATCHES = ["#7A1631", "#1F6B4F", "#1E3A6E", "#5B2A5E", "#1C6E73", "#C8641E", "#33333D", "#A8475E"]
DEFAULT_ACCENT = "#B8925A"
HINDI = dict(DEFAULT_DEPARTMENTS)
TABS = ("overview", "brand", "people", "plan", "activity")


async def _tenant(c, tenant_id: uuid.UUID) -> Tenant:
    t = await c.session.get(Tenant, tenant_id)
    if t is None:
        raise ConsoleRedirect(f"{BASE}/venues?missing=1")
    return t


async def _plans(session) -> list[Plan]:
    return list((await session.execute(select(Plan).where(Plan.is_active.is_(True)).order_by(Plan.sort_order))).scalars().all())


def _type_label(code: str) -> str:
    return dict(BUSINESS_TYPES).get(code, code.replace("_", " ").capitalize())


# ---------------------------------------------------------------- S03 venues list


@router.get("/venues")
async def venues_list(request: Request, q: str | None = None, state: str | None = None, missing: str | None = None):
    async with console(request) as c:
        rows, totals = await console_stats.venue_rows(c.session, q=q, state=state)
        return render(
            request, "venues.html", c, nav="venues", rows=rows, totals=totals, q=q or "", state=state or "all",
            missing=missing, type_label=_type_label,
        )


# ---------------------------------------------------------------- S05-S08 add venue (one form, four steps)


def _blank_values() -> dict:
    return {
        "name": "", "business_type": "banquet_hall", "tagline": "", "address": "", "phone": "", "email": "", "website": "",
        "gstin": "", "slug": "",
        "spaces": [
            {"name": "Banquet Hall", "kind": "hall", "size": ""},
            {"name": "Wedding Lawn", "kind": "lawn", "size": ""},
            {"name": "Guest Rooms", "kind": "rooms", "size": ""},
        ],
        "departments": [d for d, _ in DEFAULT_DEPARTMENTS],
        "brand_color": SWATCHES[0], "highlight_color": DEFAULT_ACCENT,
        "owner_name": "", "owner_phone": "", "owner_email": "", "plan": "venue", "trial": True,
        "send_whatsapp": True, "send_email": True,
    }


def _values_from(form) -> dict:
    names, kinds, sizes = form.getlist("space_name"), form.getlist("space_kind"), form.getlist("space_size")
    spaces = [
        {"name": str(n).strip(), "kind": str(k), "size": str(s).strip()}
        for n, k, s in zip(names, kinds, sizes, strict=False)
        if str(n).strip()
    ]
    depts, seen = [], set()
    for d in form.getlist("dept"):
        d = str(d).strip()
        if d and d.lower() not in seen:
            seen.add(d.lower())
            depts.append(d)
    g = lambda k: str(form.get(k) or "").strip()  # noqa: E731
    return {
        "name": g("name"), "business_type": g("business_type") or "banquet_hall", "tagline": g("tagline"), "address": g("address"),
        "phone": g("phone"), "email": g("email"), "website": g("website"), "gstin": g("gstin").upper(), "slug": g("slug").lower(),
        "spaces": spaces, "departments": depts,
        "brand_color": g("brand_color") or SWATCHES[0], "highlight_color": g("highlight_color") or DEFAULT_ACCENT,
        "owner_name": g("owner_name"), "owner_phone": g("owner_phone"), "owner_email": g("owner_email"),
        "plan": g("plan") or "venue", "trial": form.get("trial") == "on",
        "send_whatsapp": form.get("send_whatsapp") == "on", "send_email": form.get("send_email") == "on",
    }


def _int_or_none(v: str) -> int | None:
    v = v.replace(",", "").strip()
    return int(v) if v.isdigit() else None


def _create_body(v: dict) -> TenantCreate:
    spaces = []
    for s in v["spaces"]:
        size = _int_or_none(s["size"])
        if s["kind"] == "rooms":
            spaces.append({"name": s["name"], "kind": "rooms", "room_count": size})
        else:
            spaces.append({"name": s["name"], "kind": s["kind"] if s["kind"] in dict(SPACE_KINDS) else "other", "capacity": size})
    return TenantCreate(
        name=v["name"],
        slug=v["slug"] or None,
        tagline=v["tagline"] or None,
        business_type=v["business_type"],
        address=v["address"] or None,
        phone=v["phone"] or None,
        email=v["email"] or None,
        website=v["website"] or None,
        gstin=v["gstin"] or None,
        brand_color=v["brand_color"],
        highlight_color=v["highlight_color"] or None,
        plan=v["plan"],
        trial=v["trial"],
        spaces=spaces,
        departments=[{"name": d, "name_hi": HINDI.get(d), "sort_order": i} for i, d in enumerate(v["departments"])],
        owner={"name": v["owner_name"], "phone": v["owner_phone"], "email": v["owner_email"] or None},
    )


# Which step to open again for each problem.
_FIELD_STEP = {"owner": 3, "plan": 3, "brand_color": 2, "highlight_color": 2}
_CODE_STEP = {"invalid_color": 2, "not_an_image": 2, "file_too_big": 2, "unknown_plan": 3, "slug_taken": 1, "prefix_taken": 1}
_FIELD_WORDS = {
    "name": "Venue name", "slug": "Venue ID", "gstin": "GSTIN", "spaces": "Spaces", "departments": "Departments",
    "owner": "Owner", "brand_color": "Brand colour", "highlight_color": "Accent colour",
}


def _validation_message(e: ValidationError) -> tuple[str, int]:
    err = e.errors()[0]
    loc = [str(x) for x in err.get("loc", [])]
    top = loc[0] if loc else ""
    step = _FIELD_STEP.get(top, 1)
    if top == "spaces":
        return "Check the spaces: each needs a name, and guest rooms need the number of rooms.", 1
    if top == "owner":
        what = {"name": "owner's name", "phone": "owner's mobile number"}.get(loc[1] if len(loc) > 1 else "", "owner's details")
        return f"Please check the {what}.", 3
    if top == "gstin":
        return "GSTIN must be 15 letters and numbers, like 10ABCDE1234F1Z5.", 1
    if top == "slug":
        return "Venue ID can use small letters, numbers and dashes (3 to 60).", 1
    return f"Please check: {_FIELD_WORDS.get(top, top or 'the form')}.", step


# ---------------------------------------------------------------- Add venue draft
#
# The wizard is saved as it is filled in (console.js posts to /venues/new/draft on every change, on each
# step and when the tab is closed). Opening Add venue again continues the draft on the step it was left at.

DRAFT_KIND = "venue"
DRAFT_DAYS = 30  # older drafts are thrown away


def _draft_logo_key(admin_id: uuid.UUID) -> str:
    return f"drafts/{admin_id}/venue-logo.png"


async def _get_draft(c) -> ConsoleDraft | None:
    d = await c.session.get(ConsoleDraft, (c.admin.id, DRAFT_KIND))
    if d is not None and d.updated_at < utcnow() - timedelta(days=DRAFT_DAYS):
        await _drop_draft(c, d)
        return None
    return d


async def _drop_draft(c, d: ConsoleDraft | None) -> None:
    if d is None:
        return
    if d.logo_key:
        try:
            await get_storage().adelete(d.logo_key)
        except Exception as e:  # noqa: BLE001 - a file left behind must not stop the venue
            log.warning("Could not delete draft logo %s: %s", d.logo_key, e)
    await c.session.delete(d)
    await c.session.flush()


async def _save_draft(c, values: dict, step: int, logo: bytes | None = None) -> ConsoleDraft:
    d = await c.session.get(ConsoleDraft, (c.admin.id, DRAFT_KIND))
    if d is None:
        d = ConsoleDraft(admin_id=c.admin.id, kind=DRAFT_KIND)
        c.session.add(d)
    d.step = max(1, min(4, step))
    d.data = values
    d.updated_at = utcnow()
    await c.session.flush()
    if logo:
        old = d.logo_key
        d.logo_key = await get_storage().aput(_draft_logo_key(c.admin.id), clean_logo(logo))
        if old and old != d.logo_key:  # PixelVault gives every upload a new key
            await get_storage().adelete(old)
    return d


async def _logo_from(form) -> bytes | None:
    f = form.get("logo")
    if f is None or not hasattr(f, "read"):
        return None
    await f.seek(0)  # may be read twice (create, then keep it in the draft)
    return (await f.read()) or None


async def _wizard(
    request: Request, c, values: dict, *, error: str | None = None, step: int = 1, status: int = 200, draft: ConsoleDraft | None = None
):
    general = await get_section(c.session, "general")
    draft_logo = None
    if draft is not None and draft.logo_key:
        draft_logo = f"{BASE}/venues/new/draft/logo?v={int(draft.updated_at.timestamp())}"
    return render(
        request, "venue_new.html", c, nav="venues", v=values, error=error, step=step, plans=await _plans(c.session),
        business_types=BUSINESS_TYPES, space_kinds=SPACE_KINDS, swatches=SWATCHES, trial_days=general["trial_days"],
        invite_template=messages.owner_invite("{owner}", "{venue}"), status=status, draft=draft, draft_logo=draft_logo,
    )


@router.get("/venues/new")
async def venue_new(request: Request):
    async with console(request) as c:
        d = await _get_draft(c)
        if d is None:
            return await _wizard(request, c, _blank_values())
        return await _wizard(request, c, {**_blank_values(), **(d.data or {})}, step=d.step, draft=d)


@router.post("/venues/new/draft")
async def venue_draft_save(request: Request):
    """Autosave from the wizard (no page change). Answers JSON."""
    async with console(request) as c:
        form = await request.form()
        step = _int_or_none(str(form.get("step") or "")) or 1
        try:
            d = await _save_draft(c, _values_from(form), step, await _logo_from(form))
        except ApiError as e:
            return JSONResponse({"ok": False, "message": e.message}, status_code=e.status)
        return JSONResponse({"ok": True, "step": d.step, "has_logo": bool(d.logo_key)})


@router.get("/venues/new/draft/logo")
async def venue_draft_logo(request: Request):
    async with console(request) as c:
        d = await _get_draft(c)
        data = await get_storage().aget(d.logo_key) if d is not None and d.logo_key else None
    if data is None:
        return Response(status_code=404)
    return Response(content=data, media_type="image/png", headers={"Cache-Control": "private, no-store"})


@router.post("/venues/new/start-over")
async def venue_draft_discard(request: Request):
    async with console(request) as c:
        await _drop_draft(c, await c.session.get(ConsoleDraft, (c.admin.id, DRAFT_KIND)))
        return redirect(f"{BASE}/venues/new")


@router.post("/venues/new")
async def venue_create(request: Request):
    async with console(request) as c:
        form = await request.form()
        v = _values_from(form)
        logo = await _logo_from(form)
        draft = await _get_draft(c)
        if logo is None and draft is not None and draft.logo_key:
            logo = await get_storage().aget(draft.logo_key)  # the logo chosen earlier in the draft

        async def again(error: str, step: int, status: int):
            """Show the form again with the problem, and keep everything (the new logo too) in the draft."""
            try:
                d = await _save_draft(c, v, step, await _logo_from(form))
            except ApiError:
                d = await _save_draft(c, v, step)
            return await _wizard(request, c, v, error=error, step=step, status=status, draft=d)

        if v["phone"]:
            try:
                normalize_phone(v["phone"])
            except ApiError as e:
                return await again(f"Venue phone: {e.message}", 1, 400)
        try:
            body = _create_body(v)
        except ValidationError as e:
            msg, step = _validation_message(e)
            return await again(msg, step, 400)
        try:
            async with c.session.begin_nested():  # a problem half-way undoes only this part
                tenant, owner, invite = await venues.create_venue(
                    c.session, actor_id=c.admin.id, body=body, logo=logo or None, email_invite=v["send_email"]
                )
        except ApiError as e:
            return await again(e.message, _CODE_STEP.get(e.code, 3 if e.code == "invalid_phone" else 1), e.status)
        await _drop_draft(c, draft)  # the venue exists now: the draft is done
        return render(
            request, "venue_created.html", c, nav="venues", t=tenant, owner=owner, invite=invite,
            send_whatsapp=v["send_whatsapp"], emailed=v["send_email"] and bool(owner.email),
        )


# ---------------------------------------------------------------- slug helper for the wizard


@router.get("/venues/check-id")
async def check_slug(request: Request, name: str = "", slug: str = ""):
    async with console(request) as c:
        wanted = slugify(slug or name)
        taken = (await c.session.execute(select(Tenant.id).where(Tenant.slug == wanted))).first() is not None
        return JSONResponse({"slug": wanted, "taken": taken})


# ---------------------------------------------------------------- S04 venue details


@router.get("/venues/{tenant_id}")
async def venue_details(tenant_id: uuid.UUID, request: Request, tab: str = "overview"):
    tab = tab if tab in TABS else "overview"
    async with console(request) as c:
        t = await _tenant(c, tenant_id)
        owner = await venues.owner_of(c.session, t.id)
        plans = await _plans(c.session)
        plan = next((p for p in plans if p.code == t.plan), None) or await c.session.scalar(select(Plan).where(Plan.code == t.plan))
        data = {"t": t, "owner": owner, "plan": plan, "plans": plans, "tab": tab, "state": console_stats.owner_state(t, owner),
                "type_label": _type_label(t.business_type)}
        if tab == "overview":
            data["usage"] = await console_stats.venue_usage(c.session, t, plan)
            data["spaces"] = (
                await c.session.execute(select(Space).where(Space.tenant_id == t.id, Space.is_active.is_(True)).order_by(Space.created_at))
            ).scalars().all()
            data["departments"] = (
                await c.session.execute(select(Department).where(Department.tenant_id == t.id, Department.is_active.is_(True)).order_by(Department.sort_order))
            ).scalars().all()
        elif tab == "brand":
            data["swatches"] = SWATCHES
            data["readable"] = readable_on(t.brand_color)
        elif tab == "people":
            data["users"] = (
                await c.session.execute(select(User).where(User.tenant_id == t.id).order_by(User.role, User.name))
            ).scalars().all()
            workers = (await c.session.execute(select(Worker).where(Worker.tenant_id == t.id))).scalars().all()
            data["workers"] = {
                "full_time": sum(1 for w in workers if w.employment_type == "full_time" and w.status != "disabled"),
                "one_time": sum(1 for w in workers if w.employment_type == "one_time" and w.status != "disabled"),
                "signed_in": sum(1 for w in workers if w.status == "active"),
                "off": sum(1 for w in workers if w.status == "disabled"),
            }
        elif tab == "plan":
            data["trial_date"] = t.trial_ends_at.astimezone(IST).date().isoformat() if t.trial_ends_at else ""
        elif tab == "activity":
            data["activity"] = await console_stats.activity(c.session, tenant_id=t.id, limit=60)
        # 'Opening venue data is recorded.'
        audit.record(c.session, actor_type="platform", actor_id=c.admin.id, action="tenant.view", tenant_id=t.id, data={"tab": tab})
        return render(request, "venue.html", c, nav="venues", **data)


# ---------------------------------------------------------------- edit details


@router.get("/venues/{tenant_id}/edit")
async def venue_edit(tenant_id: uuid.UUID, request: Request):
    async with console(request) as c:
        t = await _tenant(c, tenant_id)
        return render(request, "venue_edit.html", c, nav="venues", t=t, v=None, error=None, business_types=BUSINESS_TYPES)


@router.post("/venues/{tenant_id}/edit")
async def venue_edit_save(tenant_id: uuid.UUID, request: Request):
    async with console(request) as c:
        t = await _tenant(c, tenant_id)
        form = await request.form()
        g = lambda k: str(form.get(k) or "").strip()  # noqa: E731
        v = {k: g(k) for k in ("name", "business_type", "tagline", "address", "phone", "email", "website", "gstin")}
        v["gstin"] = v["gstin"].upper()
        error = None
        if len(v["name"]) < 2:
            error = "Please enter the venue name."
        elif v["gstin"] and (len(v["gstin"]) != 15 or not v["gstin"].isalnum()):
            error = "GSTIN must be 15 letters and numbers."
        if not error:
            try:
                phone = normalize_phone(v["phone"]) if v["phone"] else None
            except ApiError as e:
                error = e.message
        if error:
            return render(request, "venue_edit.html", c, nav="venues", t=t, v=v, error=error, business_types=BUSINESS_TYPES, status=400)
        t.name, t.business_type = v["name"], v["business_type"] or t.business_type
        t.tagline, t.address, t.website = v["tagline"] or None, v["address"] or None, v["website"] or None
        t.phone, t.email, t.gstin = phone, normalize_email(v["email"]) if v["email"] else None, v["gstin"] or None
        audit.record(c.session, actor_type="platform", actor_id=c.admin.id, action="tenant.update", tenant_id=t.id, data={"fields": list(v)})
    return flash(redirect(f"{BASE}/venues/{tenant_id}"), "Saved")


# ---------------------------------------------------------------- brand tab


@router.post("/venues/{tenant_id}/brand")
async def venue_brand_save(tenant_id: uuid.UUID, request: Request):
    back = f"{BASE}/venues/{tenant_id}?tab=brand"
    async with console(request) as c:
        t = await _tenant(c, tenant_id)
        form = await request.form()
        try:
            brand = check_hex(str(form.get("brand_color") or t.brand_color))
            accent = str(form.get("highlight_color") or "").strip()
            accent = check_hex(accent) if accent else None
            logo_file = form.get("logo")
            data = await logo_file.read() if logo_file is not None and hasattr(logo_file, "read") else b""
            if data:
                await venues.save_logo(t, data)  # checks the image before touching the venue row
        except ApiError as e:
            return flash(redirect(back), e.message, kind="error")
        t.brand_color, t.highlight_color = brand, accent
        t.updated_at = utcnow()  # new logo URL stamp for phones
        audit.record(c.session, actor_type="platform", actor_id=c.admin.id, action="tenant.logo" if data else "tenant.update",
                     tenant_id=t.id, data={"fields": ["brand_color", "highlight_color"] + (["logo"] if data else [])})
    return flash(redirect(back), "Brand saved")


# ---------------------------------------------------------------- plan tab


@router.post("/venues/{tenant_id}/plan")
async def venue_plan_save(tenant_id: uuid.UUID, request: Request):
    back = f"{BASE}/venues/{tenant_id}?tab=plan"
    async with console(request) as c:
        t = await _tenant(c, tenant_id)
        form = await request.form()
        try:
            plan = await venues.get_plan(c.session, str(form.get("plan") or ""))
        except ApiError as e:
            return flash(redirect(back), e.message, kind="error")
        trial_on = form.get("trial") == "on"
        trial_date = str(form.get("trial_ends") or "")
        ends = None
        if trial_on:
            try:
                days = int((await get_section(c.session, "general"))["trial_days"])
                d = datetime.fromisoformat(trial_date).date() if trial_date else (utcnow() + timedelta(days=days)).date()
            except ValueError:
                return flash(redirect(back), "Choose a trial end date.", kind="error")
            ends = datetime.combine(d, time(23, 59), tzinfo=IST).astimezone(UTC)
        old = (t.plan, t.trial_ends_at)
        t.plan, t.trial_ends_at = plan.code, ends
        audit.record(c.session, actor_type="platform", actor_id=c.admin.id, action="tenant.plan", tenant_id=t.id,
                     data={"from": old[0], "to": plan.code, "trial_ends": ends.isoformat() if ends else None})
    return flash(redirect(back), "Plan saved")


# ---------------------------------------------------------------- pause / resume (S99.4 confirm)


@router.post("/venues/{tenant_id}/pause")
async def venue_pause(tenant_id: uuid.UUID, request: Request):
    async with console(request) as c:
        t = await _tenant(c, tenant_id)
        await venues.set_status(c.session, t, "paused", c.admin.id)
        name = t.name
    return flash(redirect(f"{BASE}/venues/{tenant_id}"), f"{name} is paused. Their team is signed out.")


@router.post("/venues/{tenant_id}/resume")
async def venue_resume(tenant_id: uuid.UUID, request: Request):
    async with console(request) as c:
        t = await _tenant(c, tenant_id)
        await venues.set_status(c.session, t, "active", c.admin.id)
        name = t.name
    return flash(redirect(f"{BASE}/venues/{tenant_id}"), f"{name} is active again.")
