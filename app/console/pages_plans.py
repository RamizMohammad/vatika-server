"""S09 Plans."""

from decimal import Decimal, InvalidOperation

from fastapi import APIRouter, Request
from sqlalchemy import select

from app.console.core import BASE, ConsoleRedirect, console, flash, redirect, render
from app.models import Plan
from app.services import audit, console_stats

router = APIRouter()

LIMITS = [
    ("max_workers", "Workers", "Unlimited workers", "Up to {n} workers"),
    ("storage_gb", "Photo storage (GB)", "Unlimited photo storage", "{n} GB photo storage"),
    ("max_spaces", "Venue spaces", "Unlimited venue spaces", "Up to {n} venue spaces"),
    ("whatsapp_per_month", "WhatsApp messages a month", "Unlimited WhatsApp messages", "{n} WhatsApp messages / mo"),
]


def limit_lines(p: Plan) -> list[str]:
    from app.console.core import f_num

    out = []
    for attr, _, unlimited, text in LIMITS:
        n = getattr(p, attr)
        if attr == "max_spaces" and n == 1:
            out.append("1 venue space")
        else:
            out.append(unlimited if n is None else text.format(n=f_num(n)))
    return out


@router.get("/plans")
async def plans_page(request: Request):
    async with console(request) as c:
        plans = (await c.session.execute(select(Plan).order_by(Plan.sort_order))).scalars().all()
        counts = await console_stats.venue_counts_by_plan(c.session)
        return render(request, "plans.html", c, nav="plans", plans=plans, counts=counts, limit_lines=limit_lines)


async def _plan(c, code: str) -> Plan:
    p = (await c.session.execute(select(Plan).where(Plan.code == code))).scalar_one_or_none()
    if p is None:
        raise ConsoleRedirect(f"{BASE}/plans")
    return p


@router.get("/plans/{code}/edit")
async def plan_edit(code: str, request: Request):
    async with console(request) as c:
        p = await _plan(c, code)
        return render(request, "plan_edit.html", c, nav="plans", p=p, limits=LIMITS, error=None, v=None)


@router.post("/plans/{code}/edit")
async def plan_save(code: str, request: Request):
    async with console(request) as c:
        p = await _plan(c, code)
        form = await request.form()
        v = {k: str(form.get(k) or "").strip() for k in ["name", "tagline", "price_month"] + [a for a, *_ in LIMITS]}
        v["is_featured"] = form.get("is_featured") == "on"
        v["is_active"] = form.get("is_active") == "on"
        error = None
        try:
            price = Decimal(v["price_month"].replace(",", "").replace("₹", "") or "0")
            if price < 0:
                raise InvalidOperation
        except InvalidOperation:
            error, price = "Price must be a number, like 4999.", Decimal(0)
        limits = {}
        for attr, label, *_ in LIMITS:
            raw = v[attr].replace(",", "")
            if raw == "":
                limits[attr] = None  # unlimited
            elif raw.isdigit():
                limits[attr] = int(raw)
            else:
                error = f"{label}: use a whole number, or leave it empty for unlimited."
        if len(v["name"]) < 2:
            error = "Please enter the plan name."
        if error:
            return render(request, "plan_edit.html", c, nav="plans", p=p, limits=LIMITS, error=error, v=v, status=400)
        if v["is_featured"]:
            for other in (await c.session.execute(select(Plan).where(Plan.id != p.id, Plan.is_featured.is_(True)))).scalars():
                other.is_featured = False
        p.name, p.tagline, p.price_month = v["name"], v["tagline"] or None, price
        p.is_featured, p.is_active = v["is_featured"], v["is_active"]
        for attr, value in limits.items():
            setattr(p, attr, value)
        audit.record(c.session, actor_type="platform", actor_id=c.admin.id, action="plan.update", entity="plan", entity_id=p.id,
                     data={"code": p.code})
    return flash(redirect(f"{BASE}/plans"), "Plan saved")
