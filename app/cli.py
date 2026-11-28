"""Command line helpers.

    python -m app.cli create-superadmin --email you@loopax.online --name "Mohammad Ramiz"
"""

import argparse
import asyncio
import getpass

from sqlalchemy import select

from app.core.db import scoped_session
from app.core.security import hash_secret
from app.core.text import normalize_email
from app.models import SuperAdmin


async def create_superadmin(email: str, name: str, password: str) -> None:
    async with scoped_session(system=True) as session:
        email = normalize_email(email)
        existing = (await session.execute(select(SuperAdmin).where(SuperAdmin.email == email))).scalar_one_or_none()
        if existing:
            existing.password_hash = hash_secret(password)
            existing.name = name
            existing.is_active = True
            print(f"Updated super admin {email}")
        else:
            session.add(SuperAdmin(email=email, name=name, password_hash=hash_secret(password)))
            print(f"Created super admin {email}")


def main() -> None:
    p = argparse.ArgumentParser(prog="eventflow")
    sub = p.add_subparsers(dest="cmd", required=True)
    c = sub.add_parser("create-superadmin")
    c.add_argument("--email", required=True)
    c.add_argument("--name", required=True)
    c.add_argument("--password", help="omit to be asked")
    args = p.parse_args()
    if args.cmd == "create-superadmin":
        pw = args.password or getpass.getpass("Password: ")
        if len(pw) < 10:
            raise SystemExit("Use at least 10 characters.")
        asyncio.run(create_superadmin(args.email, args.name, pw))


if __name__ == "__main__":
    main()
