"""Phase 4 request / response models: events, rooms, availability, bill, payments, enquiries."""

import uuid
from datetime import date, datetime, time
from decimal import Decimal
from typing import Literal

from pydantic import BaseModel, EmailStr, Field, model_validator

from app.schemas.venue import ContactOut, ShareOut

EventType = Literal["wedding", "reception", "engagement", "mehendi", "haldi", "sangeet", "birthday", "anniversary", "corporate", "religious", "other"]
Category = Literal["space", "rooms", "catering", "decoration", "lighting", "sound", "staff", "extra", "other"]
PayMethod = Literal["cash", "upi", "bank", "cheque", "other"]
PayKind = Literal["advance", "installment", "final", "refund"]
EnquiryStatus = Literal["new", "called", "visit_planned", "booked", "lost"]
EnquirySource = Literal["website", "whatsapp", "phone", "walk_in", "other"]


# ---------------------------------------------------------------- events and rooms


class EventIn(BaseModel):
    title: str = Field(min_length=2, max_length=120)
    event_type: EventType = "other"
    event_date: date
    start_time: time
    end_time: time  # earlier than start_time means it ends after midnight
    guests: int | None = Field(default=None, ge=0)
    notes: str | None = None
    space_ids: list[uuid.UUID] = Field(default_factory=list, description="Halls / lawns (not rooms)")


class EventPatch(BaseModel):
    title: str | None = None
    event_type: EventType | None = None
    event_date: date | None = None
    start_time: time | None = None
    end_time: time | None = None
    guests: int | None = None
    notes: str | None = None
    space_ids: list[uuid.UUID] | None = None


class EventSpaceOut(BaseModel):
    space_id: uuid.UUID
    name: str
    kind: str


class EventOut(BaseModel):
    id: uuid.UUID
    title: str
    event_type: str
    event_date: date
    start_time: time
    end_time: time
    starts_at: datetime
    ends_at: datetime
    guests: int | None
    notes: str | None
    spaces: list[EventSpaceOut]


class RoomBlockIn(BaseModel):
    space_id: uuid.UUID
    check_in: date
    check_out: date
    rooms: int = Field(ge=1)
    notes: str | None = None

    @model_validator(mode="after")
    def _dates(self):
        if self.check_out <= self.check_in:
            raise ValueError("check_out must be after check_in")
        return self


class RoomBlockOut(BaseModel):
    id: uuid.UUID
    space_id: uuid.UUID
    space_name: str
    check_in: date
    check_out: date
    nights: int
    rooms: int
    notes: str | None


class BookingDetailOut(BaseModel):
    id: uuid.UUID
    ref: str
    title: str
    customer_name: str
    status: str
    start_date: date
    end_date: date
    hold_until: datetime | None
    hold_expired: bool
    notes: str | None
    client_code: str
    client_code_expires_at: datetime
    show_photos_to_client: bool
    show_payments_to_client: bool
    invoice_no: str | None
    contacts: list[ContactOut]
    events: list[EventOut]
    rooms: list[RoomBlockOut]


class BookingCreateV2(BaseModel):
    """Create a booking with its events and rooms in one go (all clash-checked together)."""

    title: str = Field(min_length=2, max_length=160)
    customer_name: str = Field(min_length=2, max_length=120)
    customer_phone: str
    status: Literal["tentative", "confirmed"] = "tentative"
    notes: str | None = None
    events: list[EventIn] = Field(default_factory=list)
    rooms: list[RoomBlockIn] = Field(default_factory=list)
    # Only when there are no events yet (e.g. an enquiry turned into a booking)
    start_date: date | None = None
    end_date: date | None = None
    enquiry_id: uuid.UUID | None = None

    @model_validator(mode="after")
    def _something(self):
        if not self.events and not self.rooms and not self.start_date:
            raise ValueError("Add at least one event, rooms, or a start_date")
        if self.start_date and self.end_date and self.end_date < self.start_date:
            raise ValueError("end_date is before start_date")
        return self


class HoldIn(BaseModel):
    days: int = Field(ge=1, le=60)


class Clash(BaseModel):
    space_id: uuid.UUID
    space_name: str
    booking_id: uuid.UUID
    booking_ref: str
    booking_title: str
    event_title: str
    starts_at: datetime
    ends_at: datetime
    status: str


# ---------------------------------------------------------------- availability (calendar)


class SlotOut(BaseModel):
    space_id: uuid.UUID
    booking_id: uuid.UUID
    booking_ref: str
    booking_title: str
    event_id: uuid.UUID
    event_title: str
    starts_at: datetime
    ends_at: datetime
    status: str
    hold_until: datetime | None


class RoomNightBooking(BaseModel):
    booking_id: uuid.UUID
    title: str
    customer_name: str
    rooms: int


class RoomNightOut(BaseModel):
    space_id: uuid.UUID
    total: int
    booked: int
    free: int
    bookings: list[RoomNightBooking] = Field(default_factory=list)


class DayOut(BaseModel):
    date: date
    slots: list[SlotOut]
    rooms: list[RoomNightOut]


class AvailabilityOut(BaseModel):
    start: date
    end: date
    days: list[DayOut]


class CheckOut(BaseModel):
    free: bool
    clashes: list[Clash]


# ---------------------------------------------------------------- bill


class LineItemIn(BaseModel):
    event_id: uuid.UUID | None = None
    category: Category = "other"
    description: str = Field(min_length=1, max_length=200)
    quantity: Decimal = Field(default=Decimal(1), gt=0, max_digits=12, decimal_places=2)
    unit: str | None = Field(default=None, max_length=20)
    unit_price: Decimal = Field(ge=0, max_digits=12, decimal_places=2)
    tax_rate: Decimal | None = Field(default=None, ge=0, le=28, description="GST %. Empty = venue default")
    sort_order: int = 0


class LineItemPatch(BaseModel):
    event_id: uuid.UUID | None = None
    category: Category | None = None
    description: str | None = None
    quantity: Decimal | None = Field(default=None, gt=0)
    unit: str | None = None
    unit_price: Decimal | None = Field(default=None, ge=0)
    tax_rate: Decimal | None = Field(default=None, ge=0, le=28)
    sort_order: int | None = None


class LineItemOut(BaseModel):
    id: uuid.UUID
    event_id: uuid.UUID | None
    category: str
    description: str
    quantity: Decimal
    unit: str | None
    unit_price: Decimal
    tax_rate: Decimal
    amount: Decimal
    tax: Decimal


class BillGroup(BaseModel):
    event_id: uuid.UUID | None
    title: str
    event_date: date | None
    items: list[LineItemOut]
    subtotal: Decimal


class PaymentIn(BaseModel):
    amount: Decimal = Field(gt=0, max_digits=12, decimal_places=2)
    kind: PayKind = "installment"
    method: PayMethod
    reference: str | None = Field(default=None, max_length=80)
    paid_on: date | None = None
    note: str | None = None


class PaymentOut(BaseModel):
    id: uuid.UUID
    kind: str
    amount: Decimal
    method: str
    reference: str | None
    paid_on: date
    note: str | None
    receipt_no: str
    voided: bool
    void_reason: str | None
    created_at: datetime


class Totals(BaseModel):
    subtotal: Decimal
    tax_total: Decimal
    discount: Decimal
    total: Decimal
    received: Decimal
    balance: Decimal


class BillOut(BaseModel):
    booking_id: uuid.UUID
    ref: str
    title: str
    customer_name: str
    invoice_no: str | None
    gst_enabled: bool
    groups: list[BillGroup]
    totals: Totals
    payments: list[PaymentOut]


class DiscountIn(BaseModel):
    discount_amount: Decimal = Field(ge=0, max_digits=12, decimal_places=2)


class VoidIn(BaseModel):
    reason: str = Field(min_length=3, max_length=200)


class PaymentCreated(BaseModel):
    payment: PaymentOut
    totals: Totals
    overpaid: bool
    receipt: ShareOut


class ClientBillOut(BaseModel):
    totals: Totals
    payments: list[PaymentOut]
    invoice_url: str
    receipt_urls: dict[str, str]


# ---------------------------------------------------------------- enquiries


class PublicEnquiryIn(BaseModel):
    """What the website form sends. 'website' is a hidden honeypot field; bots fill it, people do not."""

    name: str = Field(min_length=2, max_length=120)
    phone: str
    email: EmailStr | None = None
    occasion: str | None = Field(default=None, max_length=60)
    event_date: date | None = None
    guests: int | None = Field(default=None, ge=0, le=100000)
    space_pref: str | None = Field(default=None, max_length=120)
    message: str | None = Field(default=None, max_length=2000)
    website: str | None = None


class EnquiryIn(BaseModel):
    source: EnquirySource = "phone"
    name: str = Field(min_length=2, max_length=120)
    phone: str
    email: EmailStr | None = None
    occasion: str | None = None
    event_date: date | None = None
    guests: int | None = Field(default=None, ge=0)
    space_pref: str | None = None
    message: str | None = None


class EnquiryPatch(BaseModel):
    status: EnquiryStatus | None = None
    lost_reason: str | None = None
    occasion: str | None = None
    event_date: date | None = None
    guests: int | None = None
    space_pref: str | None = None


class NoteIn(BaseModel):
    text: str = Field(min_length=1, max_length=2000)


class NoteOut(BaseModel):
    id: uuid.UUID
    text: str
    author_name: str | None
    created_at: datetime


class EnquiryOut(BaseModel):
    id: uuid.UUID
    source: str
    status: str
    name: str
    phone: str
    email: str | None
    occasion: str | None
    event_date: date | None
    guests: int | None
    space_pref: str | None
    message: str | None
    lost_reason: str | None
    booking_id: uuid.UUID | None
    created_at: datetime
    notes: list[NoteOut]
    free_spaces: list[str] = Field(default_factory=list, description="Halls/lawns with no event on event_date")
    booked_spaces: list[str] = Field(default_factory=list)
    whatsapp_url: str | None = None


class EnquiryConvert(BaseModel):
    title: str | None = None
    status: Literal["tentative", "confirmed"] = "tentative"


class EnquirySummary(BaseModel):
    new: int
    called: int
    visit_planned: int
    booked: int
    lost: int
