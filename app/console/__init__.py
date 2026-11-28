"""EventFlow Console: the Loopax Super Admin web panel (screens S01-S10, S99), served by FastAPI at /console."""

from fastapi import APIRouter

from app.console import pages_auth, pages_home, pages_plans, pages_settings, pages_venues
from app.console.core import BASE

__all__ = ["BASE", "router"]

router = APIRouter(prefix=BASE, include_in_schema=False)
for _r in (pages_auth.router, pages_home.router, pages_venues.router, pages_plans.router, pages_settings.router):
    router.include_router(_r)
