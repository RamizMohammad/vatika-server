import logging
from contextlib import asynccontextmanager

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse
from fastapi.staticfiles import StaticFiles

from app import console, legal
from app.api.routes import (
    admin_availability,
    admin_billing,
    admin_bookings,
    admin_enquiries,
    admin_events,
    admin_hisaab,
    admin_home,
    admin_me,
    admin_reports,
    admin_settings,
    admin_staff,
    admin_tasks,
    admin_updates,
    admin_workers,
    auth_admin,
    auth_client,
    auth_common,
    auth_worker,
    client_app,
    client_me,
    platform,
    public,
    worker_me,
    worker_tasks,
)
from app.console.core import STATIC_DIR, ConsoleRedirect, console_redirect_handler, render
from app.core.config import get_settings
from app.core.db import check_db_role
from app.core.errors import ApiError, api_error_handler
from app.core.hardening import BodySizeLimitMiddleware, RateLimitMiddleware, SecurityHeadersMiddleware
from app.core.hosts import ConsoleHostMiddleware
from app.core.logs import setup_logging

setup_logging()


@asynccontextmanager
async def lifespan(_: FastAPI):
    await check_db_role()
    s = get_settings()
    if s.environment in ("prod", "staging"):
        for w in s.launch_warnings():
            logging.getLogger("eventflow.launch").warning(w)
    yield


def create_app() -> FastAPI:
    s = get_settings()
    app = FastAPI(
        lifespan=lifespan,
        title=s.app_name,
        version="1.0.0",
        docs_url=None if s.is_prod else "/docs",
        redoc_url=None,
        openapi_url=None if s.is_prod else "/openapi.json",
    )
    app.add_middleware(
        CORSMiddleware,
        allow_origins=s.cors_origins,
        allow_credentials=False,
        allow_methods=["GET", "POST", "PUT", "PATCH", "DELETE"],
        allow_headers=["Authorization", "Content-Type", "Accept-Language"],
        max_age=600,
    )
    # Starlette runs the last added middleware first: console host -> rate limit -> body size -> headers -> CORS -> app.
    paths = {"api_prefix": s.api_prefix, "console_base": console.BASE, "legal_base": legal.BASE}
    app.add_middleware(SecurityHeadersMiddleware, **paths)
    app.add_middleware(BodySizeLimitMiddleware, upload_bytes=(s.max_upload_mb + 1) * 1024 * 1024)
    app.add_middleware(RateLimitMiddleware, **paths)
    # Added last, so it runs first: /console on the API domain goes to the Console's own domain.
    app.add_middleware(ConsoleHostMiddleware, console_url=s.console_url, console_base=console.BASE)
    app.add_exception_handler(ConsoleRedirect, console_redirect_handler)

    @app.exception_handler(ApiError)
    async def _api_error(request: Request, exc: ApiError):
        # Console pages show a calm error card (S99.3); the API keeps its JSON errors.
        if request.url.path.startswith(console.BASE + "/"):
            return render(request, "error.html", message=exc.message, status=exc.status)
        return await api_error_handler(request, exc)

    @app.exception_handler(RequestValidationError)
    async def _validation(request: Request, exc: RequestValidationError):
        if request.url.path.startswith(console.BASE + "/"):
            return render(request, "error.html", message="This page does not exist.", status=404)
        return JSONResponse(
            status_code=422,
            content={"error": {"code": "invalid_input", "message": "Some details are missing or not right.", "fields": jsonable(exc.errors())}},
        )

    for r in (
        public.router,
        auth_common.router,
        auth_admin.router,
        auth_worker.router,
        auth_client.router,
        platform.router,
        admin_me.router,
        admin_staff.router,
        admin_workers.router,
        admin_bookings.router,
        admin_billing.router,
        admin_availability.router,
        admin_enquiries.router,
        admin_home.router,
        admin_settings.router,
        admin_hisaab.router,
        admin_reports.router,
        admin_events.router,
        admin_tasks.router,
        admin_updates.router,
        worker_me.router,
        worker_tasks.router,
        client_me.router,
        client_app.router,
    ):
        app.include_router(r, prefix=s.api_prefix)

    # EventFlow Console (Super Admin web panel)
    app.mount(f"{console.BASE}/static", StaticFiles(directory=STATIC_DIR), name="console-static")
    app.include_router(console.router)
    app.include_router(legal.router)
    return app


def jsonable(errors: list) -> list:
    return [{"loc": list(e.get("loc", [])), "msg": e.get("msg"), "type": e.get("type")} for e in errors]


app = create_app()
