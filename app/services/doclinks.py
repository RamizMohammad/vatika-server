"""Signed links to documents, so they can be sent on WhatsApp (wa.me can only carry text).

The link opens the PDF without signing in, for 15 days. It is generated fresh each time, so it
always shows the current bill. Anyone with the link can open it, like any shared document link.
"""

import uuid
from datetime import timedelta

import jwt

from app.core.config import get_settings
from app.core.errors import ApiError
from app.core.security import utcnow

LINK_DAYS = 15


def make_link(tenant_id: uuid.UUID, booking_id: uuid.UUID, kind: str, payment_id: uuid.UUID | None = None, money: bool = True) -> str:
    s = get_settings()
    claims = {
        "typ": "doc",
        "tid": str(tenant_id),
        "bid": str(booking_id),
        "kind": kind,  # invoice | receipt | confirmation
        "m": money,
        "exp": int((utcnow() + timedelta(days=LINK_DAYS)).timestamp()),
    }
    if payment_id:
        claims["pid"] = str(payment_id)
    token = jwt.encode(claims, s.jwt_secret, algorithm=s.jwt_algorithm)
    return f"{s.public_base_url}{s.api_prefix}/public/docs/{token}.pdf"


def read_link(token: str) -> dict:
    s = get_settings()
    try:
        claims = jwt.decode(token, s.jwt_secret, algorithms=[s.jwt_algorithm])
    except jwt.ExpiredSignatureError as e:
        raise ApiError(410, "link_expired", "This link has expired. Ask the venue for a new one.") from e
    except jwt.PyJWTError as e:
        raise ApiError(404, "not_found", "Not found.") from e
    if claims.get("typ") != "doc":
        raise ApiError(404, "not_found", "Not found.")
    return claims
