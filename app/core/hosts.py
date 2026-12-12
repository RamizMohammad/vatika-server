"""Serve the EventFlow Console only on its own domain (CONSOLE_URL).

* /console/... on any other host (usually the API domain) -> permanent redirect to the same path on the
  Console domain, query string kept. GET/HEAD get 301; anything else 308 so a POST stays a POST.
* "/" on the Console domain -> /console/ (so typing the bare domain opens the panel).

Pure ASGI, no body reading. Does nothing when CONSOLE_URL is empty (dev, tests).
"""

from urllib.parse import urlparse

from starlette.responses import RedirectResponse
from starlette.types import ASGIApp, Receive, Scope, Send


class ConsoleHostMiddleware:
    def __init__(self, app: ASGIApp, *, console_url: str, console_base: str):
        self.app = app
        self.base = console_base
        u = urlparse(console_url.strip()) if console_url else None
        self.origin = f"{u.scheme}://{u.netloc}" if u and u.scheme and u.netloc else ""
        self.host = (u.hostname or "").lower() if u else ""

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        if scope["type"] != "http" or not self.host:
            await self.app(scope, receive, send)
            return
        host = ""
        for k, v in scope.get("headers", []):
            if k == b"host":
                host = v.decode("latin-1").split(":", 1)[0].strip().lower()
                break
        path: str = scope.get("path", "")
        on_console_host = host == self.host
        in_console = path == self.base or path.startswith(self.base + "/")

        if in_console and not on_console_host:
            qs = scope.get("query_string", b"").decode("latin-1")
            url = self.origin + path + (f"?{qs}" if qs else "")
            code = 301 if scope.get("method") in ("GET", "HEAD") else 308
            await RedirectResponse(url, status_code=code)(scope, receive, send)
            return
        if on_console_host and path in ("", "/"):
            await RedirectResponse(self.base + "/", status_code=302)(scope, receive, send)
            return
        await self.app(scope, receive, send)
