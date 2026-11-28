from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.security import utcnow
from app.models import Booking, Space
from app.schemas.bookings import BookingDetailOut, EventOut, EventSpaceOut, RoomBlockOut
from app.schemas.venue import ContactOut


async def booking_detail(session: AsyncSession, b: Booking) -> BookingDetailOut:
    ids = {es.space_id for ev in b.events for es in ev.spaces} | {rb.space_id for rb in b.rooms}
    spaces = {s.id: s for s in (await session.execute(select(Space).where(Space.id.in_(ids)))).scalars().all()} if ids else {}
    events = sorted(b.events, key=lambda e: (e.starts_at, e.sort_order))
    return BookingDetailOut(
        id=b.id,
        ref=b.ref,
        title=b.title,
        customer_name=b.customer_name,
        status=b.status,
        start_date=b.start_date,
        end_date=b.end_date,
        hold_until=b.hold_until,
        hold_expired=bool(b.status == "tentative" and b.hold_until and b.hold_until < utcnow()),
        notes=b.notes,
        client_code=b.client_code,
        client_code_expires_at=b.client_code_expires_at,
        show_photos_to_client=b.show_photos_to_client,
        show_payments_to_client=b.show_payments_to_client,
        invoice_no=b.invoice_no,
        contacts=[ContactOut.model_validate(c) for c in b.contacts],
        events=[
            EventOut(
                id=ev.id,
                title=ev.title,
                event_type=ev.event_type,
                event_date=ev.event_date,
                start_time=ev.start_time,
                end_time=ev.end_time,
                starts_at=ev.starts_at,
                ends_at=ev.ends_at,
                guests=ev.guests,
                notes=ev.notes,
                spaces=[EventSpaceOut(space_id=es.space_id, name=spaces[es.space_id].name, kind=spaces[es.space_id].kind) for es in ev.spaces],
            )
            for ev in events
        ],
        rooms=[
            RoomBlockOut(
                id=rb.id,
                space_id=rb.space_id,
                space_name=spaces[rb.space_id].name,
                check_in=rb.check_in,
                check_out=rb.check_out,
                nights=(rb.check_out - rb.check_in).days,
                rooms=rb.rooms,
                notes=rb.notes,
            )
            for rb in sorted(b.rooms, key=lambda r: r.check_in)
        ],
    )
