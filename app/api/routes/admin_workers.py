"""Add full-time and one-time workers, give them a code, share it on WhatsApp (screens 53-54)."""

import uuid
from datetime import datetime
from zoneinfo import ZoneInfo

from fastapi import APIRouter, Depends, Query, Response
from sqlalchemy import select

from app.api.deps import Ctx, admin_ctx, worker_is_expired
from app.core.db import system_mode
from app.core.errors import bad_request, conflict, not_found
from app.core.permissions import Perm
from app.core.storage import get_storage
from app.core.text import normalize_phone
from app.models import Booking, Department, Device, Worker
from app.schemas.venue import ShareOut, WorkerCreate, WorkerCreated, WorkerOut, WorkerPatch
from app.services import audit, messages
from app.services.codes import end_of_day, new_worker_code
from app.services.sessions import revoke_all_for

router = APIRouter(prefix="/admin/workers", tags=["admin: workers"])


def worker_out(w: Worker) -> WorkerOut:
    out = WorkerOut.model_validate(w)
    out.department_name = w.department.name if w.department else None
    out.has_photo = bool(w.photo_key)
    out.has_pin = bool(w.pin_hash)
    out.is_expired = worker_is_expired(w)
    return out


def _valid_till_text(w: Worker, tz: str) -> str | None:
    if w.employment_type != "one_time" or not w.valid_until:
        return None
    return w.valid_until.astimezone(ZoneInfo(tz)).strftime("%d %b %Y")


def invite_for(w: Worker, ctx: Ctx) -> ShareOut:
    text = messages.worker_invite(w.name, ctx.tenant.name, w.code, _valid_till_text(w, ctx.tenant.timezone))
    return ShareOut(**messages.share(w.phone, text))


async def _validity(ctx: Ctx, booking_id: uuid.UUID | None, valid_until_date) -> datetime | None:
    """One-time codes end at 23:59 on the booking's last day, or on the chosen date (venue time)."""
    if booking_id:
        b = await ctx.session.get(Booking, booking_id)
        if b is None:
            raise not_found("booking_not_found", "Booking not found.")
        return end_of_day(b.end_date, ctx.tenant.timezone)
    if valid_until_date:
        return end_of_day(valid_until_date, ctx.tenant.timezone)
    return None


async def _check_department(ctx: Ctx, dept_id: uuid.UUID | None) -> None:
    if dept_id and await ctx.session.get(Department, dept_id) is None:
        raise not_found("department_not_found", "Department not found.")


@router.get("", response_model=list[WorkerOut])
async def list_workers(
    ctx: Ctx = Depends(admin_ctx(Perm.workers_manage)),
    employment_type: str | None = Query(default=None, pattern="^(full_time|one_time)$"),
    department_id: uuid.UUID | None = None,
    include_ended: bool = False,
):
    q = select(Worker).order_by(Worker.name)
    if employment_type:
        q = q.where(Worker.employment_type == employment_type)
    if department_id:
        q = q.where(Worker.department_id == department_id)
    workers = (await ctx.session.execute(q)).unique().scalars().all()
    out = [worker_out(w) for w in workers]
    return out if include_ended else [w for w in out if not w.is_expired and w.status != "disabled"]


@router.post("", response_model=WorkerCreated, status_code=201)
async def add_worker(body: WorkerCreate, ctx: Ctx = Depends(admin_ctx(Perm.workers_manage))):
    phone = normalize_phone(body.phone)
    if (await ctx.session.execute(select(Worker.id).where(Worker.phone == phone))).first():
        raise conflict("phone_taken", "A worker with this phone number already exists at this venue.")
    await _check_department(ctx, body.department_id)
    valid_until = await _validity(ctx, body.booking_id, body.valid_until_date) if body.employment_type == "one_time" else None
    async with system_mode(ctx.session, ctx.tenant_id):
        code = await new_worker_code(ctx.session, ctx.tenant.code_prefix)
    data = body.model_dump(exclude={"phone", "valid_until_date"})
    if body.employment_type == "full_time":
        data["booking_id"] = None
    w = Worker(
        tenant_id=ctx.tenant_id,
        code=code,
        phone=phone,
        valid_until=valid_until,
        status="invited",
        created_by_id=ctx.id,
        **data,
    )
    ctx.session.add(w)
    await ctx.session.flush()
    await ctx.session.refresh(w)
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="worker.create", tenant_id=ctx.tenant_id, entity="worker", entity_id=w.id)
    return WorkerCreated(worker=worker_out(w), invite=invite_for(w, ctx))


async def _get(ctx: Ctx, worker_id: uuid.UUID) -> Worker:
    w = await ctx.session.get(Worker, worker_id)
    if w is None:
        raise not_found()
    return w


@router.get("/{worker_id}", response_model=WorkerOut)
async def get_worker(worker_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.workers_manage))):
    out = worker_out(await _get(ctx, worker_id))
    d = (
        await ctx.session.execute(
            select(Device)
            .where(Device.subject_type == "worker", Device.subject_id == worker_id, Device.revoked_at.is_(None))
            .order_by(Device.last_seen_at.desc().nullslast())
            .limit(1)
        )
    ).scalar_one_or_none()
    out.device_name = d.name if d else None
    return out


@router.patch("/{worker_id}", response_model=WorkerOut)
async def edit_worker(worker_id: uuid.UUID, body: WorkerPatch, ctx: Ctx = Depends(admin_ctx(Perm.workers_manage))):
    w = await _get(ctx, worker_id)
    data = body.model_dump(exclude_unset=True)
    if "department_id" in data:
        await _check_department(ctx, data["department_id"])
    if w.employment_type == "one_time" and ("booking_id" in data or "valid_until_date" in data):
        new_until = await _validity(ctx, data.get("booking_id"), data.get("valid_until_date"))
        if new_until is None:
            raise bad_request("needs_validity", "One-time workers need a booking or a 'valid until' date.")
        w.valid_until = new_until
    data.pop("valid_until_date", None)
    if data.get("status") == "active" and not w.last_login_at:
        data["status"] = "invited"
    for k, v in data.items():
        setattr(w, k, v)
    if w.status == "disabled":
        await revoke_all_for(ctx.session, "worker", w.id)
    await ctx.session.flush()
    await ctx.session.refresh(w)
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="worker.update", tenant_id=ctx.tenant_id, entity="worker", entity_id=w.id, data={"fields": list(body.model_dump(exclude_unset=True))})
    return worker_out(w)


@router.get("/{worker_id}/invite", response_model=ShareOut)
async def worker_invite(worker_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.workers_manage))):
    return invite_for(await _get(ctx, worker_id), ctx)


@router.post("/{worker_id}/new-code", response_model=WorkerCreated)
async def new_code(worker_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.workers_manage))):
    """Lost phone or shared code: old code stops, the worker is signed out and must log in again."""
    w = await _get(ctx, worker_id)
    async with system_mode(ctx.session, ctx.tenant_id):
        w.code = await new_worker_code(ctx.session, ctx.tenant.code_prefix)
    w.pin_hash = None
    w.pin_failed_count = 0
    await revoke_all_for(ctx.session, "worker", w.id)
    await ctx.session.flush()
    await ctx.session.refresh(w)
    audit.record(ctx.session, actor_type="admin", actor_id=ctx.id, action="worker.new_code", tenant_id=ctx.tenant_id, entity="worker", entity_id=w.id)
    return WorkerCreated(worker=worker_out(w), invite=invite_for(w, ctx))


@router.get("/{worker_id}/photo")
async def worker_photo(worker_id: uuid.UUID, ctx: Ctx = Depends(admin_ctx(Perm.workers_manage))):
    w = await _get(ctx, worker_id)
    data = await get_storage().aget(w.photo_key) if w.photo_key else None
    if data is None:
        raise not_found("no_photo", "No photo yet.")
    return Response(content=data, media_type="image/jpeg", headers={"Cache-Control": "private, no-store"})
