"""Employee codes (VV-4821) and client booking codes (VVC-7310).

A code only identifies the account; logging in still needs the matching phone number and an OTP.
Codes are unique across all venues so the login screen does not need to ask for the venue.
"""

from datetime import date, datetime, time, timedelta
from zoneinfo import ZoneInfo

from sqlalchemy import exists, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.security import random_digits
from app.models import Booking, Worker


async def _unique(session: AsyncSession, column, make) -> str:
    for digits in (4, 4, 4, 5, 5, 6, 6, 6):
        candidate = make(digits)
        taken = (await session.execute(select(exists().where(column == candidate)))).scalar()
        if not taken:
            return candidate
    raise RuntimeError("could not find a free code")


async def new_worker_code(session: AsyncSession, prefix: str) -> str:
    """Needs a system-scoped session: uniqueness is checked across all venues."""
    return await _unique(session, Worker.code, lambda n: f"{prefix}-{random_digits(n)}")


async def new_client_code(session: AsyncSession, prefix: str) -> str:
    return await _unique(session, Booking.client_code, lambda n: f"{prefix}C-{random_digits(n)}")


def normalize_code(raw: str) -> str:
    return raw.strip().upper().replace(" ", "")


def end_of_day(d: date, tz: str) -> datetime:
    return datetime.combine(d, time(23, 59, 59), tzinfo=ZoneInfo(tz))


def client_code_expiry(end: date, tz: str, grace_days: int) -> datetime:
    return end_of_day(end + timedelta(days=grace_days), tz)
