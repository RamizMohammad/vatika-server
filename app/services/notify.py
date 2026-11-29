"""Sending OTPs and invites: SMS, WhatsApp, email.

'console' providers just log, for local development. Production uses Twilio
(SMS + WhatsApp template) and SMTP. WhatsApp OTP needs an approved template;
when it is missing or fails we fall back to SMS.
"""

import json
import logging
from email.message import EmailMessage

import aiosmtplib
import httpx

from app.core.config import get_settings

log = logging.getLogger("eventflow.notify")


async def _twilio_send(data: dict) -> None:
    s = get_settings()
    url = f"https://api.twilio.com/2010-04-01/Accounts/{s.twilio_account_sid}/Messages.json"
    async with httpx.AsyncClient(timeout=15) as client:
        r = await client.post(url, data=data, auth=(s.twilio_account_sid, s.twilio_auth_token))
        r.raise_for_status()


async def send_sms(to: str, body: str) -> None:
    s = get_settings()
    if s.sms_provider == "console":
        log.warning("SMS to %s: %s", to, body)
        return
    await _twilio_send({"To": to, "From": s.twilio_sms_from, "Body": body})


async def send_whatsapp_otp(to: str, code: str) -> bool:
    """Returns False when WhatsApp is not available, so the caller can fall back to SMS."""
    s = get_settings()
    if s.whatsapp_provider == "none":
        return False
    if s.whatsapp_provider == "console":
        log.warning("WhatsApp OTP to %s: %s", to, code)
        return True
    if not s.twilio_whatsapp_otp_content_sid:
        return False
    try:
        await _twilio_send(
            {
                "To": f"whatsapp:{to}",
                "From": s.twilio_whatsapp_from,
                "ContentSid": s.twilio_whatsapp_otp_content_sid,
                "ContentVariables": json.dumps({"1": code}),
            }
        )
        return True
    except httpx.HTTPError:
        log.exception("WhatsApp OTP failed, falling back to SMS")
        return False


async def send_email(to: str, subject: str, body: str) -> None:
    s = get_settings()
    if s.email_provider == "console":
        log.warning("Email to %s | %s | %s", to, subject, body)
        return
    msg = EmailMessage()
    msg["From"] = s.smtp_from
    msg["To"] = to
    msg["Subject"] = subject
    msg.set_content(body)
    await aiosmtplib.send(
        msg,
        hostname=s.smtp_host,
        port=s.smtp_port,
        username=s.smtp_username or None,
        password=s.smtp_password or None,
        start_tls=s.smtp_starttls,
    )


async def deliver_otp(channel: str, destination: str, code: str) -> str:
    """Send the code; returns the channel actually used."""
    if channel == "email":
        await send_email(destination, "Your EventFlow code", f"Your EventFlow sign-in code is {code}. It works for 5 minutes.")
        return "email"
    if await send_whatsapp_otp(destination, code):
        return "whatsapp"
    await send_sms(destination, f"{code} is your EventFlow code. It works for 5 minutes. Do not share it.")
    return "sms"
