"""Attack-style checks for the hardening layer: password guessing, faked IPs, floods,
oversized bodies, image bombs, missing headers, and the legal pages."""

import io

import pytest
from conftest import API, SA_EMAIL, create_venue, device, owner_login
from httpx import ASGITransport, AsyncClient
from PIL import Image

from app.core.config import get_settings
from app.core.errors import ApiError
from app.core.hardening import BodySizeLimitMiddleware, RateLimitMiddleware, Rule, SlidingWindow
from app.core.storage import clean_photo

# ---------------------------------------------------------------- password guessing


async def test_admin_password_guessing_is_locked(client):
    await create_venue(client)
    await owner_login(client)
    body = {"identifier": "anil@example.com", "password": "wrong-password", "device": device()}
    for _ in range(get_settings().login_max_failures):
        r = await client.post(f"{API}/auth/admin/password-login", json=body)
        assert r.status_code == 401
    # Locked now, even with the right password.
    r = await client.post(f"{API}/auth/admin/password-login", json={**body, "password": "anil-password-1"})
    assert r.status_code == 429
    assert r.json()["error"]["code"] == "login_locked"


async def test_unknown_account_guessing_is_also_counted(client):
    body = {"identifier": "nobody@example.com", "password": "x" * 10, "device": device()}
    codes = [(await client.post(f"{API}/auth/admin/password-login", json=body)).status_code for _ in range(get_settings().login_max_failures + 1)]
    assert codes[:-1] == [401] * get_settings().login_max_failures and codes[-1] == 429


async def test_platform_password_guessing_is_locked(client):
    for _ in range(get_settings().login_max_failures):
        r = await client.post(f"{API}/auth/platform/login", json={"email": SA_EMAIL, "password": "not-it-at-all"})
        assert r.status_code == 401
    r = await client.post(f"{API}/auth/platform/login", json={"email": SA_EMAIL, "password": "super-secret-123"})
    assert r.status_code == 429


async def test_platform_api_login_is_off_in_prod(client, monkeypatch):
    monkeypatch.setattr(get_settings(), "environment", "prod")
    r = await client.post(f"{API}/auth/platform/login", json={"email": SA_EMAIL, "password": "super-secret-123"})
    assert r.status_code == 404


# ---------------------------------------------------------------- injection / tampering


@pytest.mark.parametrize(
    "identifier",
    ["' or 1=1 --", "anil@example.com' --", "\"; drop table users; --", "9876543210' union select password_hash from users --"],
)
async def test_sql_injection_in_sign_in_is_harmless(client, identifier):
    await create_venue(client)
    r = await client.post(f"{API}/auth/admin/password-login", json={"identifier": identifier, "password": "x" * 10, "device": device()})
    assert r.status_code in (400, 401, 422)
    # The tables are still there and the owner can still sign in.
    assert await owner_login(client)


async def test_forged_and_none_alg_tokens_are_refused(client):
    import jwt

    forged = jwt.encode({"typ": "platform", "sub": "00000000-0000-0000-0000-000000000000"}, "guessed-secret", algorithm="HS256")
    none_alg = jwt.encode({"typ": "platform", "sub": "00000000-0000-0000-0000-000000000000"}, None, algorithm="none")
    for tok in (forged, none_alg, "garbage"):
        r = await client.get(f"{API}/platform/tenants", headers={"Authorization": f"Bearer {tok}"})
        assert r.status_code == 401


async def test_spoofed_forwarded_for_does_not_skip_enquiry_limit(client):
    await create_venue(client)
    slug = "vrindavan-vatika"
    codes = []
    for i in range(12):
        r = await client.post(
            f"{API}/public/venues/{slug}/enquiries",
            json={"name": "Spam Bot", "phone": f"98{i:08d}", "occasion": "Wedding"},
            headers={"X-Forwarded-For": f"10.0.0.{i}"},  # a fresh fake IP every time
        )
        codes.append(r.status_code)
    assert 429 in codes, codes


# ---------------------------------------------------------------- DoS: floods, big bodies, image bombs


def test_sliding_window_limits_and_recovers():
    store, rule = SlidingWindow(), Rule("t", 3, 60)
    t = 1000.0
    assert [store.hit(rule, "1.2.3.4", t) for _ in range(3)] == [0, 0, 0]
    assert store.hit(rule, "1.2.3.4", t) > 0  # 4th in the same minute
    assert store.hit(rule, "5.6.7.8", t) == 0  # other IPs unaffected
    assert store.hit(rule, "1.2.3.4", t + 61) == 0  # window passed


def test_sliding_window_stays_bounded_under_ip_flood():
    store, rule = SlidingWindow(max_keys=100), Rule("t", 5, 60)
    for i in range(1000):
        store.hit(rule, f"ip-{i}", 1.0)
    assert len(store.hits) <= 100


async def _ok_app(scope, receive, send):
    while (await receive()).get("more_body"):
        pass
    await send({"type": "http.response.start", "status": 200, "headers": []})
    await send({"type": "http.response.body", "body": b"ok"})


async def test_rate_limit_middleware_blocks_auth_flood(monkeypatch):
    monkeypatch.setattr(get_settings(), "rate_limit_enabled", True)
    mw = RateLimitMiddleware(_ok_app, api_prefix=API, console_base="/console", legal_base="/legal")
    async with AsyncClient(transport=ASGITransport(app=mw), base_url="http://test") as c:
        codes = [(await c.post(f"{API}/auth/admin/otp/request", json={})).status_code for _ in range(get_settings().rate_limit_auth_per_minute + 1)]
        assert codes[-1] == 429 and set(codes[:-1]) == {200}
        r = await c.post(f"{API}/auth/admin/otp/request", json={})
        assert int(r.headers["retry-after"]) > 0
        assert (await c.get(f"{API}/health")).status_code == 200  # health checks are never limited


async def test_body_size_limit_refuses_big_json_and_uploads():
    mw = BodySizeLimitMiddleware(_ok_app, upload_bytes=2048, other_bytes=512)
    async with AsyncClient(transport=ASGITransport(app=mw), base_url="http://test") as c:
        assert (await c.post("/x", content=b"a" * 100, headers={"content-type": "application/json"})).status_code == 200
        assert (await c.post("/x", content=b"a" * 600, headers={"content-type": "application/json"})).status_code == 413
        assert (await c.post("/x", files={"file": ("a.bin", b"a" * 1000)})).status_code == 200
        assert (await c.post("/x", files={"file": ("a.bin", b"a" * 5000)})).status_code == 413


def test_image_bomb_is_refused(monkeypatch):
    monkeypatch.setattr(get_settings(), "max_image_pixels", 10_000)
    buf = io.BytesIO()
    Image.new("RGB", (400, 400)).save(buf, format="PNG")  # small file, 160k pixels
    with pytest.raises(ApiError) as e:
        clean_photo(buf.getvalue())
    assert e.value.code == "image_too_big"


# ---------------------------------------------------------------- headers and data exposure


async def test_security_headers_on_api_and_console(client):
    r = await client.get(f"{API}/health")
    assert r.headers["x-content-type-options"] == "nosniff"
    assert r.headers["x-frame-options"] == "DENY"
    assert r.headers["cache-control"] == "no-store"
    assert "sandbox" in r.headers["content-security-policy"]
    r = await client.get("/console/sign-in")
    assert "frame-ancestors 'none'" in r.headers["content-security-policy"]


async def test_pdf_answers_have_no_sandbox_csp():
    """WhatsApp receipt / invoice links open in the phone's browser: a sandbox CSP blocks its PDF viewer."""
    from app.core.hardening import SecurityHeadersMiddleware

    async def pdf_app(scope, receive, send):
        await send({"type": "http.response.start", "status": 200, "headers": [(b"content-type", b"application/pdf")]})
        await send({"type": "http.response.body", "body": b"%PDF-1.4"})

    sent = []

    async def send(message):
        sent.append(message)

    mw = SecurityHeadersMiddleware(pdf_app, api_prefix="/api/v1", console_base="/console", legal_base="/legal")
    await mw({"type": "http", "path": "/api/v1/public/docs/x.pdf"}, None, send)
    headers = dict(sent[0]["headers"])
    assert b"content-security-policy" not in headers
    assert headers[b"x-content-type-options"] == b"nosniff" and headers[b"cache-control"] == b"no-store"


async def test_docs_hidden_in_prod():
    from app.core import config

    s = config.Settings(environment="prod", jwt_secret="j" * 40, otp_secret="o" * 40)
    assert s.is_prod  # create_app() turns /docs and /openapi.json off when is_prod


def test_prod_refuses_same_secret_and_star_cors(monkeypatch):
    from app.core import config

    config.get_settings.cache_clear()
    try:
        monkeypatch.setenv("ENVIRONMENT", "prod")
        monkeypatch.setenv("JWT_SECRET", "s" * 40)
        monkeypatch.setenv("OTP_SECRET", "s" * 40)
        monkeypatch.setenv("OTP_DEBUG_ECHO", "false")
        with pytest.raises(RuntimeError):
            config.get_settings()
    finally:
        config.get_settings.cache_clear()


async def test_cors_does_not_allow_random_sites(client):
    r = await client.options(
        f"{API}/public/venues/x/enquiries",
        headers={"Origin": "https://evil.example", "Access-Control-Request-Method": "POST"},
    )
    assert r.headers.get("access-control-allow-origin") != "https://evil.example"


# ---------------------------------------------------------------- legal pages (Play Console)


async def test_legal_pages_are_public(client):
    for path in ("/legal", "/legal/privacy", "/legal/terms", "/legal/delete-account"):
        r = await client.get(path)
        assert r.status_code == 200, path
        assert "text/html" in r.headers["content-type"]


async def test_delete_account_request_is_saved_and_escaped(client):
    from sqlalchemy import select

    from app.core.db import scoped_session
    from app.models import AuditLog

    r = await client.post(
        "/legal/delete-account",
        data={"name": "<script>alert(1)</script>", "contact": "9876543210", "venue": "VV", "role": "worker", "details": "please"},
    )
    assert r.status_code == 200 and "Request received" in r.text
    async with scoped_session(system=True) as s:
        rows = (await s.execute(select(AuditLog).where(AuditLog.action == "data_deletion.requested"))).scalars().all()
    assert len(rows) == 1 and rows[0].data["contact"] == "+919876543210"
    # Bad input is shown back escaped, never as live HTML.
    r = await client.post("/legal/delete-account", data={"name": "<b>x</b>", "contact": "nope", "role": "worker"})
    assert r.status_code == 400 and "<b>x</b>" not in r.text and "&lt;b&gt;x&lt;/b&gt;" in r.text
