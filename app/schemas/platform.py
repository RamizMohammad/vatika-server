import uuid
from datetime import datetime

from pydantic import BaseModel, ConfigDict, Field

from app.schemas.venue import DepartmentIn, ShareOut, SpaceIn

DEFAULT_DEPARTMENTS = [
    ("Catering", "खानपान"),
    ("Banquet Hall", "बैंक्वेट हॉल"),
    ("Lawn", "लॉन"),
    ("Building", "भवन"),
    ("Light", "लाइट"),
    ("DG", "जनरेटर"),
    ("Flower Decoration", "फूल सजावट"),
]


class OwnerIn(BaseModel):
    name: str = Field(min_length=2, max_length=120)
    phone: str
    email: str | None = None


class TenantCreate(BaseModel):
    name: str = Field(min_length=2, max_length=120)
    slug: str | None = Field(default=None, pattern=r"^[a-z0-9-]{3,60}$")
    code_prefix: str | None = Field(default=None, pattern=r"^[A-Z]{2,4}$")
    tagline: str | None = None
    business_type: str = "banquet_hall"
    address: str | None = None
    phone: str | None = None
    email: str | None = None
    website: str | None = None
    gstin: str | None = Field(default=None, pattern=r"^[0-9A-Z]{15}$")
    brand_color: str = "#6C4CF1"
    highlight_color: str | None = None
    plan: str = "venue"  # plans.code
    trial: bool = True  # free trial for the platform's trial_days
    spaces: list[SpaceIn] = Field(default_factory=list)
    departments: list[DepartmentIn] | None = None  # None = default list
    owner: OwnerIn


class TenantPatch(BaseModel):
    name: str | None = None
    tagline: str | None = None
    address: str | None = None
    phone: str | None = None
    email: str | None = None
    website: str | None = None
    gstin: str | None = Field(default=None, pattern=r"^[0-9A-Z]{15}$")
    brand_color: str | None = None
    highlight_color: str | None = None
    plan: str | None = None
    status: str | None = Field(default=None, pattern=r"^(active|paused)$")


class BrandingOut(BaseModel):
    slug: str
    name: str
    tagline: str | None
    logo_url: str | None
    brand_color: str
    highlight_color: str | None
    on_brand_text: str
    easy_to_read: bool


class TenantOut(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: uuid.UUID
    slug: str
    code_prefix: str
    name: str
    tagline: str | None
    business_type: str
    address: str | None
    phone: str | None
    email: str | None
    website: str | None
    gstin: str | None
    status: str
    plan: str
    trial_ends_at: datetime | None = None
    brand_color: str
    highlight_color: str | None
    created_at: datetime
    branding: BrandingOut | None = None
    owner_status: str | None = None


class TenantCreated(BaseModel):
    tenant: TenantOut
    owner_invite: ShareOut
