"""Readable, coloured logs for `docker logs -f vatika-api`.

    20:36:47  INFO   eventflow.launch   SMS_PROVIDER=console: OTP SMS are only written to the log
    20:41:02  HTTP   POST   /console/sign-in                  303  49.36.137.239

* One line per event: time, level (coloured), where it came from, the message.
* Requests: method, path, status (green 2xx, cyan 3xx, amber 4xx, red 5xx) and client IP.
* Docker's own health checks (GET /api/v1/health from 127.0.0.1) are hidden unless LOG_HEALTH_CHECKS=true.
* Colours are on by default (docker logs shows them); LOG_COLOR=false or NO_COLOR turns them off.

Call setup_logging() once at import of the app. It also takes over uvicorn's loggers, so every worker
process prints the same way.
"""

import logging
import os
import sys
import time

RESET = "\033[0m"
DIM = "\033[2m"
BOLD = "\033[1m"
COLORS = {
    "DEBUG": "\033[36m",     # cyan
    "INFO": "\033[32m",      # green
    "WARNING": "\033[33m",   # amber
    "ERROR": "\033[31m",     # red
    "CRITICAL": "\033[41;97m",
}
STATUS = {2: "\033[32m", 3: "\033[36m", 4: "\033[33m", 5: "\033[31m"}
METHOD = "\033[35m"  # magenta
GOLD = "\033[38;5;179m"


class _Formatter(logging.Formatter):
    def __init__(self, color: bool):
        super().__init__()
        self.color = color

    def c(self, code: str, text: str) -> str:
        return f"{code}{text}{RESET}" if self.color else text

    def format(self, record: logging.LogRecord) -> str:
        t = time.strftime("%H:%M:%S", time.localtime(record.created))
        level = record.levelname
        name = record.name.replace("uvicorn.error", "server")
        line = f"{self.c(DIM, t)}  {self.c(COLORS.get(level, ''), f'{level:<7}')}{self.c(GOLD, f'{name:<18}')} {record.getMessage()}"
        if record.exc_info:
            line += "\n" + self.c(COLORS["ERROR"], self.formatException(record.exc_info))
        return line


class _AccessFormatter(_Formatter):
    """uvicorn.access records carry (client, method, path, http_version, status)."""

    def format(self, record: logging.LogRecord) -> str:
        try:
            client, method, path, _, status = record.args  # type: ignore[misc]
        except (TypeError, ValueError):
            return super().format(record)
        t = time.strftime("%H:%M:%S", time.localtime(record.created))
        ip = str(client).rsplit(":", 1)[0] if client else "-"  # behind the proxy the port is always 0
        status = int(status)
        return (
            f"{self.c(DIM, t)}  {self.c(BOLD, 'HTTP   ')}"
            f"{self.c(METHOD, f'{method:<6}')} {path:<44} "
            f"{self.c(STATUS.get(status // 100, ''), str(status))}  {self.c(DIM, ip)}"
        )


class _HideHealthChecks(logging.Filter):
    def filter(self, record: logging.LogRecord) -> bool:
        try:
            client, _, path, _, _ = record.args  # type: ignore[misc]
        except (TypeError, ValueError):
            return True
        return not (str(path).startswith("/api/v1/health") and str(client).startswith("127.0.0.1"))


def _flag(name: str, default: bool) -> bool:
    v = os.environ.get(name)
    return default if v is None else v.strip().lower() in ("1", "true", "yes", "on")


def setup_logging() -> None:
    color = _flag("LOG_COLOR", True) and "NO_COLOR" not in os.environ
    level = os.environ.get("LOG_LEVEL", "INFO").upper()

    handler = logging.StreamHandler(sys.stdout)
    handler.setFormatter(_Formatter(color))
    root = logging.getLogger()
    root.handlers[:] = [handler]
    root.setLevel(level)

    # uvicorn's own loggers: same look, no double printing.
    for name in ("uvicorn", "uvicorn.error"):
        lg = logging.getLogger(name)
        lg.handlers[:] = []
        lg.propagate = True

    access = logging.getLogger("uvicorn.access")
    ah = logging.StreamHandler(sys.stdout)
    ah.setFormatter(_AccessFormatter(color))
    if not _flag("LOG_HEALTH_CHECKS", False):
        ah.addFilter(_HideHealthChecks())
    access.handlers[:] = [ah]
    access.propagate = False
    access.setLevel(logging.INFO)

    # Quieter libraries.
    for noisy in ("httpx", "httpcore", "asyncio", "PIL", "fontTools"):
        logging.getLogger(noisy).setLevel(logging.WARNING)
