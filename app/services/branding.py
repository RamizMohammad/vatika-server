from app.core.config import get_settings
from app.core.text import readable_on
from app.models import Tenant
from app.schemas.auth import VenueBrief
from app.schemas.platform import BrandingOut


def logo_url(t: Tenant) -> str | None:
    if not t.logo_key:
        return None
    s = get_settings()
    # The updated_at stamp makes phones fetch the new logo after a change.
    stamp = int(t.updated_at.timestamp()) if t.updated_at else 0
    return f"{s.public_base_url}{s.api_prefix}/public/venues/{t.slug}/logo?v={stamp}"


def branding(t: Tenant) -> BrandingOut:
    r = readable_on(t.brand_color)
    return BrandingOut(
        slug=t.slug,
        name=t.name,
        tagline=t.tagline,
        logo_url=logo_url(t),
        brand_color=t.brand_color,
        highlight_color=t.highlight_color,
        on_brand_text=r["on_brand_text"],
        easy_to_read=r["easy_to_read"],
    )


def venue_brief(t: Tenant) -> VenueBrief:
    return VenueBrief(
        slug=t.slug,
        name=t.name,
        tagline=t.tagline,
        logo_url=logo_url(t),
        brand_color=t.brand_color,
        highlight_color=t.highlight_color,
    )
