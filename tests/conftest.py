"""Tests run against a real PostgreSQL (row-level security cannot be tested on SQLite).

Set TEST_DATABASE_URL / TEST_MIGRATION_DATABASE_URL, or use the defaults below with
`docker compose up -d db` (see README).
"""

import io
import os

os.environ.setdefault("ENVIRONMENT", "test")
os.environ["DATABASE_URL"] = os.environ.get(
    "TEST_DATABASE_URL", "postgresql+asyncpg://eventflow_app:eventflow_app@localhost:5432/eventflow_test"
)
os.environ["MIGRATION_DATABASE_URL"] = os.environ.get(
    "TEST_MIGRATION_DATABASE_URL", "postgresql+asyncpg://eventflow:eventflow@localhost:5432/eventflow_test"
)
os.environ["OTP_DEBUG_ECHO"] = "true"
os.environ["OTP_RESEND_COOLDOWN_SECONDS"] = "0"
os.environ["OTP_MAX_PER_HOUR"] = "1000"
os.environ["JWT_SECRET"] = "test-secret-0123456789-0123456789"
os.environ["OTP_SECRET"] = "test-otp-secret-0123456789-012345"
os.environ.setdefault("STORAGE_DIR", "/tmp/eventflow-test-storage")
os.environ["STORAGE_BACKEND"] = "local"  # tests never upload to PixelVault
# Every test request comes from the same IP; the limiter itself is tested in test_security.py.
os.environ["RATE_LIMIT_ENABLED"] = "false"

import pytest  # noqa: E402
import pytest_asyncio  # noqa: E402
from alembic import command  # noqa: E402
from alembic.config import Config  # noqa: E402
from httpx import ASGITransport, AsyncClient  # noqa: E402
from PIL import Image  # noqa: E402
from sqlalchemy import text  # noqa: E402
from sqlalchemy.ext.asyncio import create_async_engine  # noqa: E402

from app.cli import create_superadmin  # noqa: E402
from app.main import app  # noqa: E402

API = "/api/v1"
SA_EMAIL = "ramiz@loopax.online"
SA_PASSWORD = "super-secret-123"


def _alembic() -> Config:
    cfg = Config(os.path.join(os.path.dirname(__file__), "..", "alembic.ini"))
    cfg.set_main_option("script_location", os.path.join(os.path.dirname(__file__), "..", "migrations"))
    return cfg


@pytest.fixture(scope="session", autouse=True)
def schema():
    command.downgrade(_alembic(), "base")
    command.upgrade(_alembic(), "head")
    yield


@pytest_asyncio.fixture(autouse=True)
async def clean_db():
    engine = create_async_engine(os.environ["MIGRATION_DATABASE_URL"])
    async with engine.begin() as conn:
        # 'plans' keeps the rows seeded by migration 0003; venues are created on those plans.
        tables = (
            await conn.execute(
                text("select tablename from pg_tables where schemaname='public' and tablename not in ('alembic_version', 'plans')")
            )
        ).scalars().all()
        await conn.execute(text(f"truncate {', '.join(tables)} cascade"))
    await engine.dispose()
    await create_superadmin(SA_EMAIL, "Ramiz", SA_PASSWORD)
    yield


@pytest_asyncio.fixture
async def client():
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as c:
        yield c


def device(name: str = "phone-a") -> dict:
    return {"device_id": f"device-{name}-0001", "platform": "android", "name": name}


def auth(token: str) -> dict:
    return {"Authorization": f"Bearer {token}"}


def png_bytes(color=(155, 28, 63)) -> bytes:
    buf = io.BytesIO()
    Image.new("RGB", (64, 64), color).save(buf, format="PNG")
    return buf.getvalue()


async def platform_token(client) -> str:
    r = await client.post(f"{API}/auth/platform/login", json={"email": SA_EMAIL, "password": SA_PASSWORD})
    assert r.status_code == 200, r.text
    return r.json()["access_token"]


VV = {
    "name": "Vrindavan Vatika",
    "tagline": "Banquet Hall & Lawn",
    "address": "Gaya Road, Islampur, Nalanda, Bihar",
    "phone": "+91 91645 12738",
    "website": "vrindavanvatika.co.in",
    "brand_color": "#9b1c3f",
    "highlight_color": "#C5A46D",
    "spaces": [
        {"name": "Banquet Hall", "kind": "hall", "capacity": 500},
        {"name": "Wedding Lawn", "kind": "lawn", "capacity": 1500},
        {"name": "Guest Rooms", "kind": "rooms", "room_count": 12, "base_price": 2500},
    ],
    "owner": {"name": "Anil Kumar", "phone": "9876543210", "email": "anil@example.com"},
}


async def create_venue(client, body: dict | None = None) -> dict:
    tok = await platform_token(client)
    r = await client.post(f"{API}/platform/tenants", json=body or VV, headers=auth(tok))
    assert r.status_code == 201, r.text
    return r.json()


async def owner_login(client, phone="9876543210", dev="owner-phone", password="anil-password-1") -> str:
    """Invite -> OTP -> setup. Returns a full access token."""
    r = await client.post(f"{API}/auth/admin/otp/request", json={"identifier": phone})
    assert r.status_code == 200, r.text
    otp = r.json()
    r = await client.post(
        f"{API}/auth/admin/otp/verify", json={"challenge_id": otp["challenge_id"], "code": otp["dev_code"], "device": device(dev)}
    )
    assert r.status_code == 200, r.text
    data = r.json()
    if data["next_step"] == "home":
        return data["tokens"]["access_token"]
    setup_token = data["tokens"]["access_token"]
    r = await client.post(
        f"{API}/auth/admin/setup",
        json={"name": "Anil Kumar", "display_name": "Anil ji", "password": password, "device": device(dev)},
        headers=auth(setup_token),
    )
    assert r.status_code == 200, r.text
    return r.json()["tokens"]["access_token"]


async def otp_login(client, kind: str, code: str, phone: str, dev: str) -> dict:
    r = await client.post(f"{API}/auth/{kind}/otp/request", json={"code": code, "phone": phone})
    assert r.status_code == 200, r.text
    otp = r.json()
    r = await client.post(
        f"{API}/auth/{kind}/otp/verify", json={"challenge_id": otp["challenge_id"], "code": otp["dev_code"], "device": device(dev)}
    )
    assert r.status_code == 200, r.text
    return r.json()


