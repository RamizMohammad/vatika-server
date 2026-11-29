"""A46 Reports: preview (JSON) and download (Excel / PDF), and a WhatsApp line with the key figures."""

from datetime import date

from fastapi import APIRouter, Depends, Response

from app.api.deps import Ctx, admin_ctx
from app.core.errors import bad_request
from app.core.permissions import Perm
from app.schemas.hisaab import ReportKind, ReportOut
from app.schemas.venue import ShareOut
from app.services import messages, reports

router = APIRouter(prefix="/admin/reports", tags=["admin: reports"])


def _range(start: date, end: date) -> None:
    if end < start:
        raise bad_request("bad_dates", "The end date is before the start date.")
    if (end - start).days > 400:
        raise bad_request("bad_dates", "Choose at most about a year.")


@router.get("/{kind}", response_model=ReportOut)
async def report(kind: ReportKind, start: date, end: date, ctx: Ctx = Depends(admin_ctx(Perm.money_view))):
    _range(start, end)
    return await reports.build(ctx.session, ctx.tenant, kind, start, end)


@router.get("/{kind}/file")
async def report_file(kind: ReportKind, start: date, end: date, format: str = "xlsx", ctx: Ctx = Depends(admin_ctx(Perm.reports_download))):
    _range(start, end)
    r = await reports.build(ctx.session, ctx.tenant, kind, start, end)
    name = f"{kind}-{start}-{end}"
    if format == "pdf":
        return Response(reports.to_pdf(ctx.tenant, r), media_type="application/pdf",
                        headers={"Content-Disposition": f'attachment; filename="{name}.pdf"', "Cache-Control": "no-store"})
    if format == "xlsx":
        return Response(reports.to_xlsx(ctx.tenant, r), media_type="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        headers={"Content-Disposition": f'attachment; filename="{name}.xlsx"', "Cache-Control": "no-store"})
    raise bad_request("bad_format", "Use xlsx or pdf.")


@router.get("/{kind}/share", response_model=ShareOut)
async def report_share(kind: ReportKind, start: date, end: date, ctx: Ctx = Depends(admin_ctx(Perm.reports_download))):
    _range(start, end)
    r = await reports.build(ctx.session, ctx.tenant, kind, start, end)
    figures = " · ".join(f"{f.label} {f.value}" for f in r.figures)
    text = f"{ctx.tenant.name} · {r.title} ({start.strftime('%d %b')} – {end.strftime('%d %b %Y')}): {figures}"
    return ShareOut(**messages.share(None, text, any_chat=True))
