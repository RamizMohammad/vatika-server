"""API errors with stable codes. The app shows its own English/Hindi text for each code."""

from fastapi import Request
from fastapi.responses import JSONResponse


class ApiError(Exception):
    def __init__(self, status: int, code: str, message: str, extra: dict | None = None):
        self.status = status
        self.code = code
        self.message = message
        self.extra = extra or {}


def bad_request(code: str, message: str, **extra) -> ApiError:
    return ApiError(400, code, message, extra)


def unauthorized(code: str = "not_signed_in", message: str = "Please sign in again.") -> ApiError:
    return ApiError(401, code, message)


def forbidden(code: str = "not_allowed", message: str = "You cannot open this. Ask the owner if you need it.") -> ApiError:
    return ApiError(403, code, message)


def not_found(code: str = "not_found", message: str = "Not found.") -> ApiError:
    return ApiError(404, code, message)


def conflict(code: str, message: str, **extra) -> ApiError:
    return ApiError(409, code, message, extra)


def too_many(code: str, message: str, **extra) -> ApiError:
    return ApiError(429, code, message, extra)


async def api_error_handler(_: Request, exc: ApiError) -> JSONResponse:
    return JSONResponse(
        status_code=exc.status,
        content={"error": {"code": exc.code, "message": exc.message, **exc.extra}},
    )
