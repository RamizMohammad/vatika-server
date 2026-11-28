import uuid
from typing import Literal

from pydantic import BaseModel, Field


class DeviceIn(BaseModel):
    device_id: str = Field(min_length=8, max_length=120, description="Stable id the app generates once and keeps")
    platform: Literal["android", "ios", "web"] = "android"
    name: str | None = Field(default=None, max_length=120)


class TokenOut(BaseModel):
    access_token: str
    refresh_token: str | None
    token_type: str = "bearer"
    expires_in: int
    scope: Literal["full", "setup"]


class OtpSentOut(BaseModel):
    challenge_id: uuid.UUID
    sent_to: str  # masked
    channel: str
    expires_in: int
    resend_after: int
    dev_code: str | None = None  # only when OTP_DEBUG_ECHO=true


class VenueBrief(BaseModel):
    slug: str
    name: str
    tagline: str | None
    logo_url: str | None
    brand_color: str
    highlight_color: str | None


class LoginOut(BaseModel):
    tokens: TokenOut
    next_step: Literal["home", "setup_profile", "register_photo", "set_pin"]
    venue: VenueBrief | None = None
    role: str | None = None
    name: str | None = None


# ---------------------------------------------------------------- admin


class AdminOtpRequest(BaseModel):
    identifier: str = Field(description="Phone number or email the venue registered")
    venue: str | None = Field(default=None, description="Venue slug, only if the person works at more than one venue")


class AdminOtpVerify(BaseModel):
    challenge_id: uuid.UUID
    code: str = Field(min_length=4, max_length=8)
    device: DeviceIn


class AdminPasswordLogin(BaseModel):
    identifier: str
    password: str
    venue: str | None = None
    device: DeviceIn


class AdminSetupIn(BaseModel):
    name: str = Field(min_length=2, max_length=120)
    display_name: str | None = Field(default=None, max_length=80)
    email: str | None = None
    password: str = Field(min_length=8, max_length=128)
    device: DeviceIn


# ---------------------------------------------------------------- worker


class WorkerOtpRequest(BaseModel):
    code: str
    phone: str


class WorkerOtpVerify(BaseModel):
    challenge_id: uuid.UUID
    code: str
    device: DeviceIn


class WorkerPinLogin(BaseModel):
    code: str
    pin: str = Field(pattern=r"^\d{4}$")
    device_id: str


class PinIn(BaseModel):
    pin: str = Field(pattern=r"^\d{4}$")


# ---------------------------------------------------------------- client


class ClientOtpRequest(BaseModel):
    code: str
    phone: str


class ClientOtpVerify(BaseModel):
    challenge_id: uuid.UUID
    code: str
    device: DeviceIn


# ---------------------------------------------------------------- common


class RefreshIn(BaseModel):
    refresh_token: str
    device_id: str | None = None


class PlatformLogin(BaseModel):
    email: str
    password: str
