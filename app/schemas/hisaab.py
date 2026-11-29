"""Phase 6 Hisaab (A39-A46)."""

import uuid
from datetime import date, datetime
from decimal import Decimal
from typing import Literal, get_args

from pydantic import BaseModel, ConfigDict, Field, model_validator

from app.schemas.bookings import PayMethod
from app.schemas.venue import ShareOut

OutCategory = Literal["vendor_payment", "staff_pay", "staff_advance", "diesel", "electricity", "repairs", "groceries", "cleaning", "other_out"]
InCategory = Literal["room_rent", "other_in"]
OUT_CATEGORIES = set(get_args(OutCategory))
IN_CATEGORIES = set(get_args(InCategory))


class ORM(BaseModel):
    model_config = ConfigDict(from_attributes=True)


# ---------------------------------------------------------------- day book (A39 / A40)


class EntryIn(BaseModel):
    direction: Literal["in", "out"]
    category: str
    amount: Decimal = Field(gt=0, max_digits=12, decimal_places=2)
    method: PayMethod
    reference: str | None = Field(default=None, max_length=80)
    entry_date: date | None = None
    note: str | None = Field(default=None, max_length=500)
    booking_id: uuid.UUID | None = None
    vendor_id: uuid.UUID | None = None
    worker_id: uuid.UUID | None = None

    @model_validator(mode="after")
    def _category(self):
        allowed = OUT_CATEGORIES if self.direction == "out" else IN_CATEGORIES
        if self.category not in allowed:
            raise ValueError(f"category must be one of: {', '.join(sorted(allowed))}")
        if self.category == "vendor_payment" and not self.vendor_id:
            raise ValueError("vendor_id is needed for a vendor payment")
        if self.category in ("staff_pay", "staff_advance") and not self.worker_id:
            raise ValueError("worker_id is needed for staff pay")
        return self


class EntryOut(ORM):
    id: uuid.UUID
    direction: str
    category: str
    amount: Decimal
    method: str
    reference: str | None
    entry_date: date
    note: str | None
    booking_id: uuid.UUID | None
    vendor_id: uuid.UUID | None
    worker_id: uuid.UUID | None
    has_photo: bool = False
    voided: bool = False
    void_reason: str | None
    created_at: datetime


class DayRow(BaseModel):
    """One line of the day book: a booking payment or a money entry."""

    id: uuid.UUID
    source: Literal["payment", "entry"]
    direction: Literal["in", "out"]
    category: str  # payment kind (advance ...) or entry category
    title: str  # 'Sharma family' / 'Shree Tent House' / 'Diesel'
    method: str
    amount: Decimal
    entry_date: date
    booking_id: uuid.UUID | None = None
    booking_title: str | None = None
    has_photo: bool = False
    voided: bool = False
    note: str | None = None


class HisaabOut(BaseModel):
    start: date
    end: date
    came_in: Decimal
    went_out: Decimal
    cash_in_hand: Decimal
    customers_to_receive: Decimal
    vendors_to_pay: Decimal
    staff_to_pay: Decimal
    entries: list[DayRow]


class VoidIn(BaseModel):
    reason: str = Field(min_length=3, max_length=200)


# ---------------------------------------------------------------- customers (A41)


class DueBooking(BaseModel):
    booking_id: uuid.UUID
    ref: str
    title: str
    customer_name: str
    customer_phone: str | None
    status: str
    start_date: date
    end_date: date
    total: Decimal
    received: Decimal
    balance: Decimal
    overdue_days: int = 0


class DuesOut(BaseModel):
    total: Decimal
    bookings: int
    due_this_week: Decimal
    rows: list[DueBooking]


# ---------------------------------------------------------------- vendors (A42-A44)


class VendorIn(BaseModel):
    name: str = Field(min_length=2, max_length=120)
    work: str | None = Field(default=None, max_length=80)
    phone: str | None = None
    notes: str | None = None


class VendorPatch(BaseModel):
    name: str | None = Field(default=None, min_length=2, max_length=120)
    work: str | None = None
    phone: str | None = None
    notes: str | None = None
    is_active: bool | None = None


class VendorOut(BaseModel):
    id: uuid.UUID
    name: str
    work: str | None
    phone: str | None
    notes: str | None
    is_active: bool
    bills: Decimal
    paid: Decimal
    to_pay: Decimal


class VendorBillIn(BaseModel):
    description: str = Field(min_length=2, max_length=200)
    amount: Decimal = Field(gt=0, max_digits=12, decimal_places=2)
    bill_date: date | None = None
    booking_id: uuid.UUID | None = None


class BillRow(BaseModel):
    id: uuid.UUID
    bill_date: date
    description: str
    amount: Decimal
    unpaid: Decimal
    booking_id: uuid.UUID | None
    booking_title: str | None
    has_photo: bool
    voided: bool


class LedgerRow(BaseModel):
    """A43 ledger, newest first, with the balance after the line."""

    id: uuid.UUID
    kind: Literal["bill", "payment"]
    entry_date: date
    line: str
    amount: Decimal
    balance: Decimal
    method: str | None = None
    has_photo: bool = False
    voided: bool = False


class VendorAccountOut(BaseModel):
    vendor: VendorOut
    bills: list[BillRow]
    ledger: list[LedgerRow]


class VendorPayIn(BaseModel):
    amount: Decimal = Field(gt=0, max_digits=12, decimal_places=2)
    method: PayMethod
    reference: str | None = Field(default=None, max_length=80)
    paid_on: date | None = None
    note: str | None = Field(default=None, max_length=500)
    bill_ids: list[uuid.UUID] = Field(default_factory=list)


class VendorPaid(BaseModel):
    entry: EntryOut
    vendor: VendorOut
    share: ShareOut


# ---------------------------------------------------------------- staff (A45)


class StaffPayRow(BaseModel):
    worker_id: uuid.UUID
    name: str
    employment_type: str
    department: str | None
    has_photo: bool
    pay_amount: Decimal
    pay_unit: str
    units: int  # months (full-time) or days / 1 (one-time)
    earned: Decimal
    paid: Decimal
    advance: Decimal
    due: Decimal
    paid_till: str | None = None  # 'Jan 2027' for full-time
    booking_title: str | None = None


class StaffPayOut(BaseModel):
    to_pay: Decimal
    rows: list[StaffPayRow]


class StaffPayIn(BaseModel):
    worker_id: uuid.UUID
    amount: Decimal = Field(gt=0, max_digits=12, decimal_places=2)
    kind: Literal["pay", "advance"] = "pay"
    method: PayMethod
    reference: str | None = Field(default=None, max_length=80)
    paid_on: date | None = None
    note: str | None = Field(default=None, max_length=500)


# ---------------------------------------------------------------- reports (A46)

ReportKind = Literal["income_expenses", "profit_per_event", "customer_dues", "vendor_dues", "staff_payments", "bookings", "day_book", "dg_diesel"]


class Figure(BaseModel):
    label: str
    value: str


class Bar(BaseModel):
    label: str
    value: Decimal
    value2: Decimal | None = None  # second bar (out) for income/expenses


class ReportOut(BaseModel):
    kind: str
    title: str
    start: date
    end: date
    figures: list[Figure]
    bars: list[Bar]
    columns: list[str]
    rows: list[list[str]]
