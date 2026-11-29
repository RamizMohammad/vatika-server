"""Phase 6 Hisaab: vendors, vendor bills, money entries (day book), with row-level security.

Revision ID: 0004
Revises: 0003
"""

import os
from typing import Sequence, Union

import sqlalchemy as sa
from alembic import op

revision: str = "0004"
down_revision: Union[str, Sequence[str], None] = "0003"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

NEW_TABLES = ["vendors", "vendor_bills", "money_entries"]
APP_ROLE = os.environ.get("APP_DB_ROLE", "eventflow_app")


def _base(name: str, *cols: sa.Column, uniques: tuple = ()) -> None:
    op.create_table(
        name,
        sa.Column("id", sa.UUID(), nullable=False),
        sa.Column("tenant_id", sa.UUID(), nullable=False),
        *cols,
        sa.Column("created_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.ForeignKeyConstraint(["tenant_id"], ["tenants.id"], name=f"fk_{name}_tenant_id_tenants", ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("id", name=f"pk_{name}"),
        *uniques,
    )
    op.create_index(f"ix_{name}_tenant_id", name, ["tenant_id"])


def upgrade() -> None:
    _base(
        "vendors",
        sa.Column("name", sa.String(120), nullable=False),
        sa.Column("work", sa.String(80)),
        sa.Column("phone", sa.String(20)),
        sa.Column("notes", sa.Text()),
        sa.Column("is_active", sa.Boolean(), nullable=False, server_default=sa.true()),
        uniques=(sa.UniqueConstraint("tenant_id", "name", name="uq_vendors_tenant_id_name"),),
    )
    _base(
        "vendor_bills",
        sa.Column("vendor_id", sa.UUID(), sa.ForeignKey("vendors.id", name="fk_vendor_bills_vendor_id_vendors", ondelete="CASCADE"), nullable=False),
        sa.Column("booking_id", sa.UUID(), sa.ForeignKey("bookings.id", name="fk_vendor_bills_booking_id_bookings", ondelete="SET NULL")),
        sa.Column("bill_date", sa.Date(), nullable=False),
        sa.Column("description", sa.String(200), nullable=False),
        sa.Column("amount", sa.Numeric(12, 2), nullable=False),
        sa.Column("photo_key", sa.String(300)),
        sa.Column("created_by_id", sa.UUID()),
        sa.Column("voided_at", sa.DateTime(timezone=True)),
        sa.Column("void_reason", sa.String(200)),
    )
    op.create_index("ix_vendor_bills_vendor_date", "vendor_bills", ["vendor_id", "bill_date"])
    _base(
        "money_entries",
        sa.Column("direction", sa.String(4), nullable=False),
        sa.Column("category", sa.String(30), nullable=False),
        sa.Column("amount", sa.Numeric(12, 2), nullable=False),
        sa.Column("method", sa.String(20), nullable=False),
        sa.Column("reference", sa.String(80)),
        sa.Column("entry_date", sa.Date(), nullable=False),
        sa.Column("note", sa.Text()),
        sa.Column("booking_id", sa.UUID(), sa.ForeignKey("bookings.id", name="fk_money_entries_booking_id_bookings", ondelete="SET NULL")),
        sa.Column("vendor_id", sa.UUID(), sa.ForeignKey("vendors.id", name="fk_money_entries_vendor_id_vendors", ondelete="SET NULL")),
        sa.Column("worker_id", sa.UUID(), sa.ForeignKey("workers.id", name="fk_money_entries_worker_id_workers", ondelete="SET NULL")),
        sa.Column("photo_key", sa.String(300)),
        sa.Column("created_by_id", sa.UUID()),
        sa.Column("voided_at", sa.DateTime(timezone=True)),
        sa.Column("void_reason", sa.String(200)),
    )
    op.create_index("ix_money_entries_date", "money_entries", ["tenant_id", "entry_date"])
    op.create_index("ix_money_entries_vendor_id", "money_entries", ["vendor_id"])
    op.create_index("ix_money_entries_worker_id", "money_entries", ["worker_id"])

    for table in NEW_TABLES:
        op.execute(f"alter table {table} enable row level security")
        op.execute(f"alter table {table} force row level security")
        op.execute(
            f"create policy tenant_isolation on {table} "
            f"using (app_is_system() or tenant_id = app_current_tenant()) "
            f"with check (app_is_system() or tenant_id = app_current_tenant())"
        )
    op.execute(
        f"""
        do $$ begin
          if exists (select 1 from pg_roles where rolname = '{APP_ROLE}') then
            grant select, insert, update, delete on {", ".join(NEW_TABLES)} to {APP_ROLE};
          end if;
        end $$;
        """
    )


def downgrade() -> None:
    for table in NEW_TABLES:
        op.execute(f"drop policy if exists tenant_isolation on {table}")
    op.drop_table("money_entries")
    op.drop_table("vendor_bills")
    op.drop_table("vendors")
