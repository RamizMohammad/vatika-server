"""Request-level protection that sits in front of every route.

* ``SecurityHeadersMiddleware``: browser hardening headers on every answer (no sniffing, no
  framing, HSTS outside dev, a CSP for the console, no caching of API answers).
* ``BodySizeLimitMiddleware``: refuses bodies that are too big *before* the app reads them, so one
  request cannot fill the server's memory (uploads are read into memory by the routes).
* ``RateLimitMiddleware``: per-IP sliding-window limits. Sign-in and the public website form get
  much tighter limits than the rest of the API. This is a second line of defence: the first is the
  edge (Cloudflare / nginx ``limit_req``, see docs/SECURITY.md). Counters live in this process's
  memory (no Redis), so with N uvicorn workers the effective limit is up to N times the number below.

All three are plain ASGI middlewares (no BaseHTTPMiddleware), so streaming answers keep working.
"""

from __future__ import annotations

import json
import math
import time
from collections import deque
from collections.abc import Awaitable, Callable
from dataclasses import dataclass

from app.core.config import get_settings

Scope = dict
Message = dict
Receive = Callable[[], Awaitable[Message]]
Send = Callable[[Message], Awaitable[None]]
ASGIApp = Callable[[Scope, Receive, Send], Awaitable[None]]


def _client_ip(scope: Scope) -> str:
    # uvicorn has already replaced the client with X-Forwarded-For when (and only when) the request
    # came from a trusted proxy (FORWARDED_ALLOW_IPS). Never read the header directly here.
    client = scope.get("client")
    return client[0] if client else "unknown"


async def _json_error(send: Send, status: int, code: str, message: str, headers: list[tuple[bytes, bytes]] | None = None) -> None:
    body = json.dumps({"error": {"code": code, "message": message}}).encode()
    await send(
        {
            "type": "http.response.start",
            "status": status,
            "headers": [
                (b"content-type", b"application/json"),
                (b"content-length", str(len(body)).encode()),
                (b"cache-control", b"no-store"),
                *(headers or []),
            ],
        }
    )
    await send({"type": "http.response.body", "body": body})


# ---------------------------------------------------------------- security headers


_CONSOLE_CSP = (
    "default-src 'self'; "
    "img-src 'self' data: blob:; "
    # The console templates use small inline scripts and style attributes.
    "script-src 'self' 'unsafe-inline'; "
    "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com; "
    "font-src 'self' https://fonts.gstatic.com data:; "
    "connect-src 'self'; "
    "object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'"
)
_LEGAL_CSP = "default-src 'none'; style-src 'unsafe-inline'; img-src 'self' data:; form-action 'self'; base-uri 'none'; frame-ancestors 'none'"
_API_CSP = "default-src 'none'; frame-ancestors 'none'; sandbox"


class SecurityHeadersMiddleware:
    def __init__(self, app: ASGIApp, *, api_prefix: str, console_base: str, legal_base: str):
        self.app = app
        self.api_prefix = api_prefix
        self.console_base = console_base
        self.legal_base = legal_base
        self.hsts = get_settings().environment not in ("dev", "test")

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        if scope["type"] != "http":
            return await self.app(scope, receive, send)
        path: str = scope.get("path", "")

        async def send_with_headers(message: Message) -> None:
            if message["type"] == "http.response.start":
                headers = list(message.get("headers", []))
                present = {k.lower() for k, _ in headers}

                def add(name: str, value: str) -> None:
                    if name.encode() not in present:
                        headers.append((name.encode(), value.encode()))

                add("x-content-type-options", "nosniff")
                add("x-frame-options", "DENY")
                # The console posts forms to itself. Under 'no-referrer' browsers send "Origin: null" on those
                # posts, which the console's same-origin check (rightly) refuses: sign-in looked like it
                # "did nothing". 'same-origin' still sends nothing to other sites.
                add("referrer-policy", "same-origin" if path.startswith(self.console_base) else "no-referrer")
                add("permissions-policy", "camera=(), microphone=(), geolocation=(), payment=()")
                add("cross-origin-opener-policy", "same-origin")
                if self.hsts:
                    add("strict-transport-security", "max-age=31536000; includeSubDomains")
                if path.startswith(self.console_base):
                    add("content-security-policy", _CONSOLE_CSP)
                elif path.startswith(self.legal_base):
                    add("content-security-policy", _LEGAL_CSP)
                elif path.startswith(self.api_prefix):
                    # JSON answers get the locked-down CSP. Files (PDF receipts and invoices opened from
                    # WhatsApp links, photos, Excel) must not: 'sandbox' / default-src 'none' stop the
                    # browser's PDF viewer from showing the document.
                    ctype = dict((k.lower(), v) for k, v in headers).get(b"content-type", b"").decode("latin-1").lower()
                    if not ctype or ctype.startswith(("application/json", "text/")):
                        add("content-security-policy", _API_CSP)
                    # API answers carry personal data: never keep them in a shared or disk cache.
                    add("cache-control", "no-store")
                message["headers"] = headers
            await send(message)

        await self.app(scope, receive, send_with_headers)


# ---------------------------------------------------------------- body size


class BodySizeLimitMiddleware:
    """Multipart uploads may be up to MAX_UPLOAD_MB (+ 1 MB for the form); everything else 1 MB."""

    def __init__(self, app: ASGIApp, *, upload_bytes: int, other_bytes: int = 1024 * 1024):
        self.app = app
        self.upload_bytes = upload_bytes
        self.other_bytes = other_bytes

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        if scope["type"] != "http" or scope.get("method") in ("GET", "HEAD", "OPTIONS"):
            return await self.app(scope, receive, send)
        headers = {k.lower(): v for k, v in scope.get("headers", [])}
        ctype = headers.get(b"content-type", b"").decode("latin-1").lower()
        limit = self.upload_bytes if ctype.startswith("multipart/form-data") else self.other_bytes

        declared = headers.get(b"content-length")
        if declared is not None:
            try:
                if int(declared) > limit:
                    return await _json_error(send, 413, "too_large", "This request is too big.")
            except ValueError:
                return await _json_error(send, 400, "bad_request", "Bad Content-Length.")

        received = 0
        started = False

        async def counting_receive() -> Message:
            nonlocal received
            message = await receive()
            if message["type"] == "http.request":
                received += len(message.get("body", b""))
                if received > limit:
                    raise _TooLarge()
            return message

        async def tracking_send(message: Message) -> None:
            nonlocal started
            if message["type"] == "http.response.start":
                started = True
            await send(message)

        try:
            await self.app(scope, counting_receive, tracking_send)
        except _TooLarge:
            if not started:
                await _json_error(send, 413, "too_large", "This request is too big.")


class _TooLarge(Exception):
    pass


# ---------------------------------------------------------------- rate limits


@dataclass(frozen=True)
class Rule:
    name: str
    limit: int
    window: int  # seconds


class SlidingWindow:
    """Timestamps per (rule, ip). Old entries fall out as they are touched; idle keys are swept."""

    def __init__(self, max_keys: int = 50_000):
        self.hits: dict[tuple[str, str], deque[float]] = {}
        self.max_keys = max_keys
        self._last_sweep = time.monotonic()

    def hit(self, rule: Rule, ip: str, now: float | None = None) -> int:
        """Record one request. Returns 0 when allowed, else the seconds to wait."""
        now = time.monotonic() if now is None else now
        self._sweep(now)
        key = (rule.name, ip)
        q = self.hits.get(key)
        if q is None:
            if len(self.hits) >= self.max_keys:
                # Under a flood of new IPs, stay bounded: refuse instead of growing without limit.
                return rule.window
            q = self.hits[key] = deque()
        edge = now - rule.window
        while q and q[0] <= edge:
            q.popleft()
        if len(q) >= rule.limit:
            return max(1, math.ceil(q[0] + rule.window - now))
        q.append(now)
        return 0

    def _sweep(self, now: float) -> None:
        if now - self._last_sweep < 60:
            return
        self._last_sweep = now
        for key in [k for k, q in self.hits.items() if not q or q[-1] < now - 3600]:
            del self.hits[key]

    def reset(self) -> None:
        self.hits.clear()


class RateLimitMiddleware:
    def __init__(self, app: ASGIApp, *, api_prefix: str, console_base: str, legal_base: str):
        s = get_settings()
        self.app = app
        self.enabled = s.rate_limit_enabled
        self.api_prefix = api_prefix
        self.console_base = console_base
        self.legal_base = legal_base
        self.store = SlidingWindow()
        self.auth = Rule("auth", s.rate_limit_auth_per_minute, 60)
        self.public_form = Rule("public_form", s.rate_limit_public_form_per_minute, 60)
        self.general = Rule("general", s.rate_limit_per_minute, 60)

    def _rule(self, method: str, path: str) -> Rule | None:
        if path.endswith("/health"):
            return None  # Docker / uptime checks
        api = self.api_prefix
        console_auth = method == "POST" and (
            path.startswith(f"{self.console_base}/sign-in") or path == f"{self.console_base}/password"
        )
        if path.startswith(f"{api}/auth/") or console_auth:
            return self.auth
        if method == "POST" and (path.startswith(f"{api}/public/") or path.startswith(self.legal_base)):
            return self.public_form
        return self.general

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        if scope["type"] != "http" or not self.enabled:
            return await self.app(scope, receive, send)
        rule = self._rule(scope.get("method", "GET"), scope.get("path", ""))
        if rule is not None:
            ip = _client_ip(scope)
            wait = self.store.hit(rule, ip)
            if not wait and rule is not self.general:
                # Tight buckets also count towards the general one.
                wait = self.store.hit(self.general, ip)
            if wait:
                return await _json_error(
                    send, 429, "rate_limited", "Too many requests. Please wait a moment and try again.",
                    [(b"retry-after", str(wait).encode())],
                )
        await self.app(scope, receive, send)
