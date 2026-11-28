import uuid
from dataclasses import dataclass
from datetime import timedelta

from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import get_settings
from app.core.db import scoped_session
from app.core.errors import bad_request, too_many
from app.core.security import new_otp, otp_hash, otp_matches, utcnow
from app.models import OtpChallenge
from app.services.notify import deliver_otp


@dataclass
class IssuedOtp:
    challenge: OtpChallenge
    channel_used: str
    code: str  # only returned to the client when OTP_DEBUG_ECHO is on


async def issue_otp(
    session: AsyncSession,
    *,
    purpose: str,
    channel: str,
    destination: str,
    subject_type: str,
    subject_id: uuid.UUID | None,
    tenant_id: uuid.UUID | None,
) -> IssuedOtp:
    """Create and send a code. Must run in a system-scoped session (otp_challenges has no RLS)."""
    s = get_settings()
    now = utcnow()

    recent = (
        await session.execute(
            select(func.count(), func.max(OtpChallenge.created_at)).where(
                OtpChallenge.destination == destination,
                OtpChallenge.created_at > now - timedelta(hours=1),
            )
        )
    ).one()
    count, last = recent
    if count >= s.otp_max_per_hour:
        raise too_many("otp_limit", "Too many codes asked. Try again after some time.")
    if last and (now - last).total_seconds() < s.otp_resend_cooldown_seconds:
        wait = s.otp_resend_cooldown_seconds - int((now - last).total_seconds())
        raise too_many("otp_wait", f"Please wait {wait} seconds before asking again.", retry_after=wait)

    code = new_otp()
    challenge = OtpChallenge(
        id=uuid.uuid4(),
        purpose=purpose,
        channel=channel,
        destination=destination,
        code_hash="",
        tenant_id=tenant_id,
        subject_type=subject_type,
        subject_id=subject_id,
        expires_at=now + timedelta(seconds=s.otp_ttl_seconds),
    )
    challenge.code_hash = otp_hash(challenge.id, code)
    session.add(challenge)
    await session.flush()
    used = await deliver_otp(channel, destination, code)
    challenge.channel = used
    return IssuedOtp(challenge=challenge, channel_used=used, code=code)


@dataclass(frozen=True)
class VerifiedOtp:
    id: uuid.UUID
    destination: str
    tenant_id: uuid.UUID | None
    subject_type: str
    subject_id: uuid.UUID | None


async def consume_otp(challenge_id: uuid.UUID, code: str, purpose: str) -> VerifiedOtp:
    """Check a code in its OWN transaction, so a wrong try is counted even though we then raise."""
    s = get_settings()
    error = None
    async with scoped_session(system=True) as session:
        ch = await session.get(OtpChallenge, challenge_id, with_for_update=True)
        if ch is None or ch.purpose != purpose:
            error = bad_request("otp_invalid", "This code is not right. Try again.")
        elif ch.consumed_at is not None:
            error = bad_request("otp_used", "This code was already used. Ask for a new code.")
        elif ch.expires_at < utcnow():
            error = bad_request("otp_expired", "This code has expired. Ask for a new code.")
        elif ch.attempts >= s.otp_max_attempts:
            error = too_many("otp_attempts", "Too many wrong tries. Ask for a new code.")
        else:
            ch.attempts += 1
            if otp_matches(ch.id, code.strip(), ch.code_hash):
                ch.consumed_at = utcnow()
                result = VerifiedOtp(ch.id, ch.destination, ch.tenant_id, ch.subject_type, ch.subject_id)
            else:
                left = s.otp_max_attempts - ch.attempts
                error = bad_request("otp_invalid", "This code is not right. Try again.", attempts_left=left)
    if error:
        raise error
    return result
