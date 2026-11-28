import hashlib
import hmac
import secrets
import uuid
from datetime import UTC, datetime, timedelta
from typing import Any

import jwt
from argon2 import PasswordHasher
from argon2.exceptions import InvalidHashError, VerificationError

from app.core.config import get_settings

_hasher = PasswordHasher()
_settings = get_settings()


def utcnow() -> datetime:
    return datetime.now(UTC)


# ---------------------------------------------------------------- passwords and PINs


def hash_secret(value: str) -> str:
    return _hasher.hash(value)


def verify_secret(hashed: str | None, value: str) -> bool:
    if not hashed:
        return False
    try:
        return _hasher.verify(hashed, value)
    except (VerificationError, InvalidHashError):
        return False


# ---------------------------------------------------------------- tokens


def create_access_token(claims: dict[str, Any], minutes: int | None = None) -> str:
    now = utcnow()
    payload = {
        **claims,
        "iat": int(now.timestamp()),
        "exp": int((now + timedelta(minutes=minutes or _settings.access_token_minutes)).timestamp()),
        "jti": uuid.uuid4().hex,
    }
    return jwt.encode(payload, _settings.jwt_secret, algorithm=_settings.jwt_algorithm)


def decode_access_token(token: str) -> dict[str, Any]:
    return jwt.decode(token, _settings.jwt_secret, algorithms=[_settings.jwt_algorithm])


def new_opaque_token() -> str:
    return secrets.token_urlsafe(48)


def sha256(value: str) -> str:
    return hashlib.sha256(value.encode()).hexdigest()


# ---------------------------------------------------------------- OTP


def new_otp() -> str:
    return "".join(secrets.choice("0123456789") for _ in range(_settings.otp_length))


def otp_hash(challenge_id: uuid.UUID, code: str) -> str:
    return hmac.new(_settings.otp_secret.encode(), f"{challenge_id}:{code}".encode(), hashlib.sha256).hexdigest()


def otp_matches(challenge_id: uuid.UUID, code: str, stored: str) -> bool:
    return hmac.compare_digest(otp_hash(challenge_id, code), stored)


# ---------------------------------------------------------------- codes


def random_digits(n: int) -> str:
    first = secrets.choice("123456789")
    return first + "".join(secrets.choice("0123456789") for _ in range(n - 1))
