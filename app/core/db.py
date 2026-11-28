"""Database engine and tenant-scoped sessions.

Every request runs in ONE transaction. At the start of the transaction we set
Postgres settings that the row-level-security policies read:

* ``app.tenant_id`` - the venue the caller belongs to. Rows of other venues are invisible.
* ``app.system``    - 'on' only for platform work and cross-venue lookups during login.

Both are set with ``set_config(..., true)`` so they reset when the transaction ends.
Do not call ``session.commit()`` in the middle of a request: use ``flush()``.
"""

import logging
import uuid
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

from sqlalchemy import text
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine

from app.core.config import get_settings

_settings = get_settings()

engine = create_async_engine(_settings.database_url, echo=_settings.db_echo, pool_pre_ping=True)
SessionFactory = async_sessionmaker(engine, expire_on_commit=False, autoflush=False)


async def _apply_context(session: AsyncSession, tenant_id: uuid.UUID | None, system: bool) -> None:
    await session.execute(
        text("select set_config('app.tenant_id', :tid, true), set_config('app.system', :sys, true)"),
        {"tid": str(tenant_id) if tenant_id else "", "sys": "on" if system else "off"},
    )


@asynccontextmanager
async def scoped_session(tenant_id: uuid.UUID | None = None, system: bool = False) -> AsyncIterator[AsyncSession]:
    async with SessionFactory() as session:
        async with session.begin():
            await _apply_context(session, tenant_id, system)
            yield session


async def set_tenant(session: AsyncSession, tenant_id: uuid.UUID | None, system: bool = False) -> None:
    """Switch the context inside the current transaction (used after a login finds the venue)."""
    await _apply_context(session, tenant_id, system)


@asynccontextmanager
async def system_mode(session: AsyncSession, tenant_id: uuid.UUID | None) -> AsyncIterator[AsyncSession]:
    """Briefly look across all venues inside a venue request (e.g. checking a new code is unique)."""
    await _apply_context(session, tenant_id, True)
    try:
        yield session
    finally:
        await _apply_context(session, tenant_id, False)


async def check_db_role() -> None:
    """Row-level security does nothing for superusers or BYPASSRLS roles. Refuse to run like that in prod."""
    async with engine.connect() as conn:
        row = (
            await conn.execute(text("select current_user, rolsuper, rolbypassrls from pg_roles where rolname = current_user"))
        ).one()
    if row.rolsuper or row.rolbypassrls:
        msg = (
            f"DATABASE_URL connects as '{row.current_user}', which bypasses row-level security. "
            "Use the eventflow_app role from sql/setup-app-role.sql."
        )
        if _settings.environment in ("prod", "staging"):
            raise RuntimeError(msg)
        logging.getLogger("eventflow").warning(msg)
