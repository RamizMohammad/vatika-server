"""Run before the API starts (see Dockerfile CMD):

1. Wait for PostgreSQL to answer (it may still be starting, or DNS may not be ready yet).
2. Compare the database's migration version with the newest one in migrations/versions.
3. Apply only the new migrations. If the database is already up to date, do nothing.

    python -m app.migrate            # wait up to DB_WAIT_SECONDS (default 60), then migrate
"""

import asyncio
import logging
import os
import socket
import sys
from pathlib import Path
from urllib.parse import urlsplit

from alembic import command
from alembic.config import Config
from alembic.script import ScriptDirectory
from sqlalchemy import text
from sqlalchemy.exc import DBAPIError, ProgrammingError
from sqlalchemy.ext.asyncio import create_async_engine

from app.core.config import get_settings

logging.basicConfig(level=logging.INFO, format="%(asctime)s migrate %(levelname)s %(message)s")
log = logging.getLogger("eventflow.migrate")

ALEMBIC_INI = Path(__file__).resolve().parent.parent / "alembic.ini"


def _where(url: str) -> str:
    parts = urlsplit(url.replace("+asyncpg", ""))
    return f"{parts.hostname}:{parts.port or 5432}/{parts.path.lstrip('/')}"


async def _db_revisions(url: str) -> set[str] | None:
    """Current migration versions in the database; empty set = fresh database; None = cannot connect yet."""
    engine = create_async_engine(url)
    try:
        async with engine.connect() as conn:
            try:
                rows = (await conn.execute(text("select version_num from alembic_version"))).scalars().all()
            except ProgrammingError:
                return set()  # alembic_version does not exist yet
            return set(rows)
    finally:
        await engine.dispose()


async def _wait_for_db(url: str, seconds: int) -> set[str]:
    where = _where(url)
    deadline = asyncio.get_running_loop().time() + seconds
    attempt = 0
    while True:
        attempt += 1
        try:
            revs = await _db_revisions(url)
            if revs is not None:
                if attempt > 1:
                    log.info("database %s is reachable", where)
                return revs
        except (OSError, socket.gaierror, DBAPIError, ConnectionError) as e:
            reason = e.__class__.__name__
            msg = str(getattr(e, "orig", e)) or reason
            if "Name or service not known" in msg or isinstance(e, socket.gaierror):
                hint = (
                    f"host '{urlsplit(url.replace('+asyncpg', '')).hostname}' is not known inside this container. "
                    "Is the container on the same Docker network as PostgreSQL? (DB_NETWORK in .env)"
                )
            else:
                hint = msg
            if asyncio.get_running_loop().time() >= deadline:
                log.error("cannot reach database %s after %ss: %s", where, seconds, hint)
                raise SystemExit(1) from None
            log.warning("waiting for database %s (try %s): %s", where, attempt, hint)
        await asyncio.sleep(2)


def main() -> None:
    s = get_settings()
    wait = int(os.environ.get("DB_WAIT_SECONDS", "60"))
    cfg = Config(str(ALEMBIC_INI))
    heads = set(ScriptDirectory.from_config(cfg).get_heads())

    current = asyncio.run(_wait_for_db(s.migration_database_url, wait))
    if current == heads:
        log.info("database is up to date (%s); no migrations to run", ", ".join(sorted(heads)))
        return

    log.info("applying migrations: %s -> %s", ", ".join(sorted(current)) or "empty database", ", ".join(sorted(heads)))
    # Outside asyncio.run: migrations/env.py starts its own event loop.
    command.upgrade(cfg, "head")
    log.info("migrations done")


if __name__ == "__main__":
    try:
        main()
    except SystemExit:
        raise
    except Exception:
        log.exception("migration failed; the API will not start")
        sys.exit(1)
