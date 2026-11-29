"""Phase 9: in-app updates (notifications) and the DG log (row-level security).

Revision ID: 0006
Revises: 0005
"""

import os
from typing import Sequence, Union

import sqlalchemy as sa
from alembic import op
from sqlalchemy.dialects import postgresql

revision: str = "0006"
down_revision: Union[str, Sequence[str], None] = "0005"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

NEW_TABLES = ["notifications", "dg_entries"]
APP_ROLE = os.environ.get("APP_DB_ROLE", "eventflow_app")


def _base(name: str, timestamps: bool) -> list:
    cols = [
        sa.Column("id", sa.UUID(), nullable=False),
        sa.Column("tenant_id", sa.UUID(), sa.ForeignKey("tenants.id", name=f"fk_{name}_tenant_id_tenants", ondelete="CASCADE"), nullable=False),
    ]
    if timestamps:
        cols += [
            sa.Column("created_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
            sa.Column("updated_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        ]
    return cols


def _fk(col: str, table: str, target: str, ondelete: str) -> sa.Column:
    return sa.Column(col, sa.UUID(), sa.ForeignKey(f"{target}.id", name=f"fk_{table}_{col}_{target}", ondelete=ondelete))


def upgrade() -> None:
    op.create_table(
        "notifications",
        *_base("notifications", False),
        sa.Column("audience", sa.String(10), nullable=False),
        sa.Column("kind", sa.String(30), nullable=False),
        sa.Column("title", sa.String(160), nullable=False),
        sa.Column("line", sa.String(300)),
        _fk("booking_id", "notifications", "bookings", "CASCADE"),
        sa.Column("ref_type", sa.String(20)),
        sa.Column("ref_id", sa.UUID()),
        sa.Column("perm", sa.String(40)),
        sa.Column("read_by", postgresql.JSONB(), nullable=False, server_default=sa.text("'[]'::jsonb")),
        sa.Column("created_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.PrimaryKeyConstraint("id", name="pk_notifications"),
    )
    op.create_index("ix_notifications_tenant_id", "notifications", ["tenant_id"])
    op.create_index("ix_notifications_booking_id", "notifications", ["booking_id"])
    op.create_index("ix_notifications_feed", "notifications", ["tenant_id", "audience", "created_at"])

    op.create_table(
        "dg_entries",
        *_base("dg_entries", True),
        sa.Column("kind", sa.String(10), nullable=False),
        sa.Column("entry_date", sa.Date(), nullable=False),
        sa.Column("meter_start", sa.Numeric(10, 1)),
        sa.Column("meter_end", sa.Numeric(10, 1)),
        sa.Column("hours", sa.Numeric(8, 2)),
        sa.Column("litres", sa.Numeric(10, 2)),
        sa.Column("amount", sa.Numeric(12, 2)),
        sa.Column("result", sa.String(10)),
        _fk("booking_id", "dg_entries", "bookings", "SET NULL"),
        _fk("event_id", "dg_entries", "booking_events", "SET NULL"),
        _fk("money_entry_id", "dg_entries", "money_entries", "SET NULL"),
        sa.Column("note", sa.Text()),
        sa.Column("photo_key", sa.String(300)),
        sa.Column("by_name", sa.String(120)),
        sa.Column("created_by_id", sa.UUID()),
        sa.Column("resolved_at", sa.DateTime(timezone=True)),
        sa.PrimaryKeyConstraint("id", name="pk_dg_entries"),
    )
    op.create_index("ix_dg_entries_tenant_id", "dg_entries", ["tenant_id"])
    op.create_index("ix_dg_entries_date", "dg_entries", ["tenant_id", "entry_date"])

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
    for table in reversed(NEW_TABLES):
        op.drop_table(table)
