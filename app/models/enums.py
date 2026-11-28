from enum import StrEnum


class TenantStatus(StrEnum):
    active = "active"
    paused = "paused"


class StaffRole(StrEnum):
    owner = "owner"
    manager = "manager"
    accountant = "accountant"


class AccountStatus(StrEnum):
    invited = "invited"  # created, has not signed in yet
    active = "active"
    disabled = "disabled"


class EmploymentType(StrEnum):
    full_time = "full_time"
    one_time = "one_time"


class PayUnit(StrEnum):
    per_day = "per_day"
    per_event = "per_event"
    fixed = "fixed"
    per_month = "per_month"


class SpaceKind(StrEnum):
    hall = "hall"
    lawn = "lawn"
    rooms = "rooms"
    other = "other"


class BookingStatus(StrEnum):
    tentative = "tentative"
    confirmed = "confirmed"
    completed = "completed"
    cancelled = "cancelled"


class PrincipalType(StrEnum):
    platform = "platform"
    admin = "admin"
    worker = "worker"
    client = "client"


class OtpChannel(StrEnum):
    sms = "sms"
    whatsapp = "whatsapp"
    email = "email"


class OtpPurpose(StrEnum):
    admin_login = "admin_login"
    worker_login = "worker_login"
    client_login = "client_login"
