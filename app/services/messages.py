"""Text of the WhatsApp / email messages the admin sends (screens 52, 54, 76, 84).

Sent with wa.me links in v1, so the admin's own WhatsApp opens with the message ready.
"""

from app.core.config import get_settings
from app.core.text import whatsapp_link


def _download() -> str:
    return get_settings().app_download_url


def owner_invite(owner_name: str, venue: str) -> str:
    return (
        f"Namaste {owner_name} ji, {venue} is ready on EventFlow. "
        f"Download the app: {_download()} . Tap 'Continue as Admin' and sign in with this number."
    )


def staff_invite(name: str, venue: str, role: str) -> str:
    return (
        f"Namaste {name}, you are added to {venue} on EventFlow as {role.title()}. "
        f"Download the app: {_download()} . Tap 'Continue as Admin' and sign in with this number."
    )


def worker_invite(name: str, venue: str, code: str, valid_till: str | None) -> str:
    text = (
        f"Namaste {name}, you are added to {venue} on EventFlow. "
        f"Download: {_download()} . Tap 'Continue as Worker'. Your code: {code}"
    )
    if valid_till:
        text += f" (works till {valid_till})"
    return text


def client_invite(name: str, venue: str, code: str) -> str:
    return (
        f"Namaste {name} ji, follow your celebration at {venue} on EventFlow. "
        f"Download: {_download()} . Tap 'Continue as Client'. Your code: {code}"
    )


def share(phone: str | None, message: str, any_chat: bool = False) -> dict:
    """WhatsApp link to [phone]; with any_chat and no phone, WhatsApp asks which chat to send it to."""
    if phone:
        url = whatsapp_link(phone, message)
    elif any_chat:
        from urllib.parse import quote

        url = f"https://wa.me/?text={quote(message)}"
    else:
        url = None
    return {"message": message, "whatsapp_url": url}


def receipt_message(name: str, venue: str, amount, receipt_no: str, link: str) -> str:
    from app.services.billing import inr

    return f"Namaste {name} ji, we received {inr(amount)} for your booking at {venue}. Receipt {receipt_no}: {link} . Thank you!"


_DOC_NAMES = {"invoice": "invoice", "confirmation": "booking confirmation"}


def document_message(name: str, venue: str, kind: str, title: str, link: str) -> str:
    return f"Namaste {name} ji, here is the {_DOC_NAMES.get(kind, kind)} for '{title}' at {venue}: {link}"


def enquiry_reply(name: str, venue: str) -> str:
    return f"Namaste {name} ji, thank you for your enquiry at {venue}. We will call you soon."
