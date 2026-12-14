"""Add venue drafts (leave half-way, come back on the same step) and image compression (saved files <= 1 MB)."""

import io
import os
from datetime import timedelta

from conftest import SA_EMAIL, png_bytes
from PIL import Image
from sqlalchemy import func, select

from app.console.core import SESSION_COOKIE, csrf_for
from app.core.db import scoped_session
from app.core.security import new_opaque_token, sha256, utcnow
from app.core.storage import clean_logo, clean_photo
from app.models import ConsoleDraft, ConsoleSession, SuperAdmin

ONE_MB = 1024 * 1024

# ---------------------------------------------------------------- image compression


def _noise(size: tuple[int, int], mode: str = "RGB") -> Image.Image:
    """Random pixels: the worst case for compression (a real photo compresses far better)."""
    w, h = size
    return Image.frombytes(mode, size, os.urandom(w * h * len(mode)))


def _encoded(img: Image.Image, fmt: str, **kw) -> bytes:
    buf = io.BytesIO()
    img.save(buf, format=fmt, **kw)
    return buf.getvalue()


def test_big_photo_is_compressed_to_one_mb():
    raw = _encoded(_noise((2000, 1500)), "JPEG", quality=90)
    assert ONE_MB < len(raw) < 8 * ONE_MB
    out = clean_photo(raw, 2000)
    assert len(out) <= ONE_MB
    img = Image.open(io.BytesIO(out))
    assert img.format == "JPEG"
    assert max(img.size) >= 320  # still a usable picture


def test_big_logo_stays_png_with_transparency_and_fits_one_mb():
    raw = _encoded(_noise((1024, 1024), "RGBA"), "PNG")
    assert len(raw) > ONE_MB
    out = clean_logo(raw)
    assert len(out) <= ONE_MB
    img = Image.open(io.BytesIO(out))
    assert img.format == "PNG"
    assert "A" in img.mode or "transparency" in img.info


def test_small_photo_keeps_its_size_and_quality():
    raw = _encoded(Image.new("RGB", (800, 600), (155, 28, 63)), "JPEG", quality=95)
    img = Image.open(io.BytesIO(clean_photo(raw)))
    assert img.size == (800, 600)


def test_limit_can_be_changed(monkeypatch):
    from app.core.config import get_settings

    monkeypatch.setattr(get_settings(), "max_image_kb", 200)
    out = clean_photo(_encoded(_noise((1600, 1200)), "JPEG", quality=90), 1600)
    assert len(out) <= 200 * 1024


# ---------------------------------------------------------------- Add venue draft


async def _console_login(client) -> str:
    """A signed-in console browser, without the email code. Returns the CSRF token."""
    token = new_opaque_token()
    async with scoped_session(system=True) as s:
        admin = (await s.execute(select(SuperAdmin).where(SuperAdmin.email == SA_EMAIL))).scalar_one()
        cs = ConsoleSession(admin_id=admin.id, token_hash=sha256(token), expires_at=utcnow() + timedelta(hours=8))
        s.add(cs)
        await s.flush()
        sid = cs.id
    client.cookies.set(SESSION_COOKIE, token)
    return csrf_for(sid)


async def _drafts() -> int:
    async with scoped_session(system=True) as s:
        return (await s.execute(select(func.count()).select_from(ConsoleDraft))).scalar_one()


DETAILS = {
    "name": "Shubh Vivah Lawn",
    "business_type": "lawn",
    "slug": "shubh-vivah-lawn",
    "space_name": ["Main Lawn"],
    "space_kind": ["lawn"],
    "space_size": ["800"],
    "dept": ["Decoration", "Catering"],
    "brand_color": "#1F6B4F",
    "highlight_color": "#B8925A",
}


async def test_leaving_the_wizard_keeps_a_draft_and_continues_on_the_same_step(client):
    csrf = await _console_login(client)
    r = await client.get("/console/venues/new")
    assert r.status_code == 200 and "Continuing the venue" not in r.text
    assert await _drafts() == 0  # opening the page alone makes no draft

    # Filled in steps 1 and 2 (with a logo), then left on step 3.
    r = await client.post(
        "/console/venues/new/draft",
        data={**DETAILS, "step": "3", "csrf": csrf},
        files={"logo": ("logo.png", png_bytes(), "image/png")},
    )
    assert r.status_code == 200 and r.json() == {"ok": True, "step": 3, "has_logo": True}

    # Later: the wizard opens on step 3 with everything filled in.
    r = await client.get("/console/venues/new")
    assert "Continuing the venue" in r.text
    assert 'data-step="3"' in r.text
    assert 'value="Shubh Vivah Lawn"' in r.text and 'value="Main Lawn"' in r.text and 'value="Catering"' in r.text
    assert "/console/venues/new/draft/logo" in r.text
    r = await client.get("/console/venues/new/draft/logo")
    assert r.status_code == 200 and r.headers["content-type"] == "image/png"

    # A later autosave without a logo keeps the saved one.
    r = await client.post("/console/venues/new/draft", data={**DETAILS, "owner_name": "Ravi", "step": "3", "csrf": csrf})
    assert r.json()["has_logo"] is True

    # Finishing creates the venue with the draft's logo, and the draft is gone.
    r = await client.post(
        "/console/venues/new",
        data={**DETAILS, "owner_name": "Ravi Shankar", "owner_phone": "9123456780", "plan": "venue", "trial": "on", "csrf": csrf},
    )
    assert r.status_code == 200, r.text
    assert "Shubh Vivah Lawn is live" in r.text
    assert await _drafts() == 0
    r = await client.get("/api/v1/public/venues/shubh-vivah-lawn")
    assert r.json()["logo_url"]


async def test_a_failed_create_is_kept_as_a_draft(client):
    csrf = await _console_login(client)
    r = await client.post("/console/venues/new", data={**DETAILS, "owner_name": "", "owner_phone": "", "plan": "venue", "csrf": csrf})
    assert r.status_code == 400
    assert await _drafts() == 1
    r = await client.get("/console/venues/new")
    assert 'value="Shubh Vivah Lawn"' in r.text and 'data-step="3"' in r.text


async def test_start_over_throws_the_draft_away(client):
    csrf = await _console_login(client)
    await client.post("/console/venues/new/draft", data={**DETAILS, "step": "2", "csrf": csrf})
    assert await _drafts() == 1
    r = await client.post("/console/venues/new/start-over", data={"csrf": csrf})
    assert r.status_code == 303
    assert await _drafts() == 0
    r = await client.get("/console/venues/new")
    assert "Continuing the venue" not in r.text and 'data-step="1"' in r.text


async def test_draft_needs_the_csrf_token(client):
    await _console_login(client)
    r = await client.post("/console/venues/new/draft", data={**DETAILS, "step": "2", "csrf": "wrong"})
    assert r.status_code == 303
    assert await _drafts() == 0
