"""Small helpers: phone numbers, colours, slugs, WhatsApp links."""

import re
import unicodedata
from urllib.parse import quote

import phonenumbers

from app.core.config import get_settings
from app.core.errors import bad_request

HEX_RE = re.compile(r"^#[0-9A-Fa-f]{6}$")


def normalize_phone(raw: str) -> str:
    """Return E.164 (+919876543210). Raises a 400 for numbers that are not valid."""
    try:
        parsed = phonenumbers.parse(raw, get_settings().default_country_code)
    except phonenumbers.NumberParseException as e:
        raise bad_request("invalid_phone", "This phone number is not right.") from e
    if not phonenumbers.is_valid_number(parsed):
        raise bad_request("invalid_phone", "This phone number is not right.")
    return phonenumbers.format_number(parsed, phonenumbers.PhoneNumberFormat.E164)


def mask_phone(e164: str) -> str:
    return e164[:5] + "X" * max(0, len(e164) - 7) + e164[-2:]


def mask_email(email: str) -> str:
    name, _, domain = email.partition("@")
    return (name[:2] + "***@" + domain) if domain else email


def normalize_email(raw: str) -> str:
    return raw.strip().lower()


def slugify(value: str) -> str:
    value = unicodedata.normalize("NFKD", value).encode("ascii", "ignore").decode()
    return re.sub(r"[^a-z0-9]+", "-", value.lower()).strip("-")[:60] or "venue"


def initials_prefix(name: str) -> str:
    words = [w for w in re.split(r"[^A-Za-z]+", name) if w]
    return ("".join(w[0] for w in words[:3]) or "EV").upper()


def whatsapp_link(phone_e164: str, message: str) -> str:
    return f"https://wa.me/{phone_e164.lstrip('+')}?text={quote(message)}"


# ---------------------------------------------------------------- colours


def check_hex(value: str) -> str:
    if not HEX_RE.match(value):
        raise bad_request("invalid_color", "Colour must look like #9B1C3F.")
    return value.upper()


def _luminance(hex_color: str) -> float:
    rgb = [int(hex_color[i : i + 2], 16) / 255 for i in (1, 3, 5)]
    lin = [c / 12.92 if c <= 0.03928 else ((c + 0.055) / 1.055) ** 2.4 for c in rgb]
    return 0.2126 * lin[0] + 0.7152 * lin[1] + 0.0722 * lin[2]


def contrast_ratio(a: str, b: str) -> float:
    la, lb = sorted([_luminance(a), _luminance(b)], reverse=True)
    return round((la + 0.05) / (lb + 0.05), 2)


def readable_on(hex_color: str) -> dict:
    """Which text colour to put on the brand colour, and whether white text passes WCAG AA for large text."""
    white = contrast_ratio(hex_color, "#FFFFFF")
    dark = contrast_ratio(hex_color, "#1F2340")
    return {
        "on_brand_text": "#FFFFFF" if white >= dark else "#1F2340",
        "contrast_with_white": white,
        "easy_to_read": max(white, dark) >= 4.5,
    }


def display_phone(e164: str | None) -> str:
    """+919876500011 -> +91 98765 00011 (for printed documents)."""
    if not e164:
        return ""
    try:
        return phonenumbers.format_number(phonenumbers.parse(e164, None), phonenumbers.PhoneNumberFormat.INTERNATIONAL)
    except phonenumbers.NumberParseException:
        return e164
