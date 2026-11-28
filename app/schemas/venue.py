import uuid
from datetime import date, datetime
from decimal import Decimal
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field, model_validator


class ORM(BaseModel):
    model_config = ConfigDict(from_attributes=True)


class ShareOut(BaseModel):
    message: str
    whatsapp_url: str | None


# ---------------------------------------------------------------- departments and spaces


class DepartmentIn(BaseModel):
    name: str = Field(min_length=2, max_length=80)
    name_hi: str | None = None
    color: str | None = None
    icon: str | None = None
    sort_order: int = 0


class DepartmentPatch(BaseModel):
    name: str | None = None
    name_hi: str | None = None
    color: str | None = None
    icon: str | None = None
    sort_order: int | None = None
    head_worker_id: uuid.UUID | None = None
    is_active: bool | None = None


class DepartmentOut(ORM):
    id: uuid.UUID
    name: str
    name_hi: str | None
    color: str | None
    icon: str | None
    head_worker_id: uuid.UUID | None
    sort_order: int
    is_active: bool


class SpaceIn(BaseModel):
    name: str = Field(min_length=2, max_length=80)
    kind: Literal["hall", "lawn", "rooms", "other"]
    capacity: int | None = Field(default=None, ge=0)
    room_count: int | None = Field(default=None, ge=1)
    base_price: Decimal | None = Field(default=None, ge=0)

    @model_validator(mode="after")
    def _rooms(self):
        if self.kind == "rooms" and not self.room_count:
            raise ValueError("room_count is needed for rooms")
        return self


class SpacePatch(BaseModel):
    name: str | None = None
    capacity: int | None = None
    room_count: int | None = None
    base_price: Decimal | None = None
    is_active: bool | None = None


class SpaceOut(ORM):
    id: uuid.UUID
    name: str
    kind: str
    capacity: int | None
    room_count: int | None
    base_price: Decimal | None
    is_active: bool


# ---------------------------------------------------------------- staff (owner / manager / accountant)


class StaffInvite(BaseModel):
    role: Literal["manager", "accountant"]
    name: str = Field(min_length=2, max_length=120)
    phone: str
    email: str | None = None
    permission_overrides: dict[str, bool] = Field(default_factory=dict)


class StaffPatch(BaseModel):
    role: Literal["manager", "accountant"] | None = None
    permission_overrides: dict[str, bool] | None = None
    status: Literal["active", "disabled"] | None = None


class StaffOut(ORM):
    id: uuid.UUID
    role: str
    status: str
    name: str
    display_name: str | None
    phone: str | None
    email: str | None
    permission_overrides: dict
    last_login_at: datetime | None


class StaffInvited(BaseModel):
    staff: StaffOut
    invite: ShareOut


# ---------------------------------------------------------------- workers


class WorkerCreate(BaseModel):
    employment_type: Literal["full_time", "one_time"]
    name: str = Field(min_length=2, max_length=120)
    phone: str
    department_id: uuid.UUID | None = None
    job_title: str | None = None
    is_outside_vendor: bool = False
    vendor_name: str | None = None
    # One-time: either a booking (code ends after its last day) or a date.
    booking_id: uuid.UUID | None = None
    valid_until_date: date | None = None
    pay_amount: Decimal | None = Field(default=None, ge=0)
    pay_unit: Literal["per_day", "per_event", "fixed", "per_month"] | None = None

    @model_validator(mode="after")
    def _one_time(self):
        if self.employment_type == "one_time" and not (self.booking_id or self.valid_until_date):
            raise ValueError("One-time workers need a booking or a 'valid until' date")
        return self


class WorkerPatch(BaseModel):
    name: str | None = None
    department_id: uuid.UUID | None = None
    job_title: str | None = None
    is_outside_vendor: bool | None = None
    vendor_name: str | None = None
    booking_id: uuid.UUID | None = None
    valid_until_date: date | None = None
    pay_amount: Decimal | None = None
    pay_unit: Literal["per_day", "per_event", "fixed", "per_month"] | None = None
    status: Literal["active", "disabled"] | None = None


class WorkerOut(ORM):
    id: uuid.UUID
    code: str
    employment_type: str
    status: str
    name: str
    phone: str
    department_id: uuid.UUID | None
    department_name: str | None = None
    job_title: str | None
    is_outside_vendor: bool
    vendor_name: str | None
    booking_id: uuid.UUID | None
    valid_until: datetime | None
    pay_amount: Decimal | None
    pay_unit: str | None
    has_photo: bool = False
    has_pin: bool = False
    is_expired: bool = False
    last_login_at: datetime | None
    device_name: str | None = None  # filled on GET /admin/workers/{id} only (A50 'Signed in on')


class WorkerCreated(BaseModel):
    worker: WorkerOut
    invite: ShareOut


# ---------------------------------------------------------------- bookings (Phase 3 minimum)


class ContactIn(BaseModel):
    name: str = Field(min_length=2, max_length=120)
    phone: str


class ContactOut(ORM):
    id: uuid.UUID
    name: str
    phone: str
    is_primary: bool
    last_login_at: datetime | None


class BookingCreate(BaseModel):
    title: str = Field(min_length=2, max_length=160)
    customer_name: str = Field(min_length=2, max_length=120)
    customer_phone: str
    status: Literal["tentative", "confirmed"] = "tentative"
    start_date: date
    end_date: date

    @model_validator(mode="after")
    def _dates(self):
        if self.end_date < self.start_date:
            raise ValueError("end_date is before start_date")
        return self


class BookingPatch(BaseModel):
    title: str | None = None
    status: Literal["tentative", "confirmed", "completed", "cancelled"] | None = None
    start_date: date | None = None
    end_date: date | None = None
    show_photos_to_client: bool | None = None
    show_payments_to_client: bool | None = None


class BookingOut(ORM):
    id: uuid.UUID
    ref: str
    title: str
    customer_name: str
    status: str
    start_date: date
    end_date: date
    client_code: str
    client_code_expires_at: datetime
    show_photos_to_client: bool
    show_payments_to_client: bool
    contacts: list[ContactOut]


class ClientAccessOut(BaseModel):
    client_code: str
    valid_until: datetime
    contacts: list[ContactOut]
    invite: ShareOut


# ---------------------------------------------------------------- permissions


class RolePermissions(BaseModel):
    manager: list[str]
    accountant: list[str]


class PermissionsOut(BaseModel):
    all_permissions: list[str]
    owner_only: list[str]
    roles: RolePermissions
