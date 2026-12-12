"""Forms on the EventFlow product website (eventflow.mohammadramiz.in). 'website' is a honeypot."""

from typing import Literal

from pydantic import BaseModel, EmailStr, Field


class DemoRequestIn(BaseModel):
    """'Book a demo' on the product website: a venue owner who wants EventFlow."""

    name: str = Field(min_length=2, max_length=120)
    phone: str
    venue: str = Field(min_length=2, max_length=160)
    city: str = Field(min_length=2, max_length=80)
    email: EmailStr | None = None
    venue_type: str | None = Field(default=None, max_length=60)
    events_per_month: str | None = Field(default=None, max_length=20)
    call_time: str | None = Field(default=None, max_length=30)
    message: str | None = Field(default=None, max_length=2000)
    website: str | None = None


class AccountDeletionIn(BaseModel):
    """'Delete my account' on the product website (Play Console data deletion URL)."""

    name: str = Field(min_length=2, max_length=120)
    contact: str = Field(min_length=5, max_length=200)
    role: Literal["owner", "staff", "worker", "family"]
    venue: str | None = Field(default=None, max_length=200)
    details: str | None = Field(default=None, max_length=2000)
    website: str | None = None
