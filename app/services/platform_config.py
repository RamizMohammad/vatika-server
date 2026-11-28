"""Platform-wide settings kept in the platform_settings table, with defaults (screen S10)."""

import uuid
from copy import deepcopy

from sqlalchemy.ext.asyncio import AsyncSession

from app.models import PlatformSetting

DEFAULTS: dict[str, dict] = {
    "general": {
        "trial_days": 30,  # length of the 'Free trial' switch in Add venue
        "support_phone": "",  # shown to venue owners in invites later
        "support_email": "",
    },
    "security": {
        "two_step": False,  # email code when a console user signs in from a new browser
        "session_hours": 12,  # 12 | 24 | 168
    },
}

SESSION_HOURS_CHOICES = (12, 24, 168)


async def get_section(session: AsyncSession, key: str) -> dict:
    row = await session.get(PlatformSetting, key)
    value = deepcopy(DEFAULTS.get(key, {}))
    if row and isinstance(row.value, dict):
        value.update(row.value)
    return value


async def set_section(session: AsyncSession, key: str, value: dict, actor_id: uuid.UUID | None) -> dict:
    merged = await get_section(session, key)
    merged.update(value)
    row = await session.get(PlatformSetting, key)
    if row is None:
        session.add(PlatformSetting(key=key, value=merged, updated_by_id=actor_id))
    else:
        row.value = merged
        row.updated_by_id = actor_id
    await session.flush()
    return merged
