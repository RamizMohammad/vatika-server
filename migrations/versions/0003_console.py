"""Phase 1 (console): plans, platform settings, console sessions, trial and pause dates.

console

Revision ID: 0003
Revises: 0002
Create Date: 2026-11-28 18:10:00

"""
import os
import uuid
from typing import Sequence, Union

import sqlalchemy as sa
from alembic import op
from sqlalchemy.dialects import postgresql

revision: str = "0003"
down_revision: Union[str, Sequence[str], None] = "0002"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

APP_ROLE = os.environ.get("APP_DB_ROLE", "eventflow_app")
NEW_TABLES = ["plans", "platform_settings", "console_sessions", "console_trusted_browsers"]

# Starting plans from screen S09. Edit them later in the console.
SEED_PLANS = [
    # code, name, tagline, price, workers, spaces, storage GB, WhatsApp/month, featured, order
    ("starter", "Starter", "For single-lawn or intimate banquet venues.", 1999, 15, 1, 3, 500, False, 0),
    ("venue", "Venue", "Built for busy multi-space wedding venues.", 4999, 50, 4, 10, 2500, True, 1),
    ("venue_plus", "Venue Plus", "For heritage properties and palace groups.", 8999, None, None, 50, 10000, False, 2),
]


def upgrade() -> None:
    op.create_table(
        "plans",
        sa.Column("code", sa.String(length=40), nullable=False),
        sa.Column("name", sa.String(length=60), nullable=False),
        sa.Column("tagline", sa.String(length=160), nullable=True),
        sa.Column("price_month", sa.Numeric(12, 2), nullable=False),
        sa.Column("max_workers", sa.Integer(), nullable=True),
        sa.Column("max_spaces", sa.Integer(), nullable=True),
        sa.Column("storage_gb", sa.Integer(), nullable=True),
        sa.Column("whatsapp_per_month", sa.Integer(), nullable=True),
        sa.Column("is_featured", sa.Boolean(), nullable=False),
        sa.Column("is_active", sa.Boolean(), nullable=False),
        sa.Column("sort_order", sa.Integer(), nullable=False),
        sa.Column("id", sa.UUID(), nullable=False),
        sa.Column("created_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.PrimaryKeyConstraint("id", name=op.f("pk_plans")),
        sa.UniqueConstraint("code", name=op.f("uq_plans_code")),
    )
    op.create_table(
        "platform_settings",
        sa.Column("key", sa.String(length=60), nullable=False),
        sa.Column("value", postgresql.JSONB(astext_type=sa.Text()), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.Column("updated_by_id", sa.UUID(), nullable=True),
        sa.PrimaryKeyConstraint("key", name=op.f("pk_platform_settings")),
    )
    op.create_table(
        "console_sessions",
        sa.Column("admin_id", sa.UUID(), nullable=False),
        sa.Column("token_hash", sa.String(length=128), nullable=False),
        sa.Column("user_agent", sa.String(length=300), nullable=True),
        sa.Column("ip", sa.String(length=64), nullable=True),
        sa.Column("created_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.Column("last_seen_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("expires_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("revoked_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("id", sa.UUID(), nullable=False),
        sa.ForeignKeyConstraint(["admin_id"], ["super_admins.id"], name=op.f("fk_console_sessions_admin_id_super_admins"), ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("id", name=op.f("pk_console_sessions")),
        sa.UniqueConstraint("token_hash", name=op.f("uq_console_sessions_token_hash")),
    )
    op.create_index(op.f("ix_console_sessions_admin_id"), "console_sessions", ["admin_id"], unique=False)
    op.create_table(
        "console_trusted_browsers",
        sa.Column("admin_id", sa.UUID(), nullable=False),
        sa.Column("token_hash", sa.String(length=128), nullable=False),
        sa.Column("created_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.Column("last_used_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("expires_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("id", sa.UUID(), nullable=False),
        sa.ForeignKeyConstraint(
            ["admin_id"], ["super_admins.id"], name=op.f("fk_console_trusted_browsers_admin_id_super_admins"), ondelete="CASCADE"
        ),
        sa.PrimaryKeyConstraint("id", name=op.f("pk_console_trusted_browsers")),
        sa.UniqueConstraint("token_hash", name=op.f("uq_console_trusted_browsers_token_hash")),
    )
    op.create_index(op.f("ix_console_trusted_browsers_admin_id"), "console_trusted_browsers", ["admin_id"], unique=False)

    op.add_column("tenants", sa.Column("trial_ends_at", sa.DateTime(timezone=True), nullable=True))
    op.add_column("tenants", sa.Column("paused_at", sa.DateTime(timezone=True), nullable=True))
    op.add_column("super_admins", sa.Column("must_change_password", sa.Boolean(), server_default="false", nullable=False))
    op.add_column("super_admins", sa.Column("last_login_at", sa.DateTime(timezone=True), nullable=True))

    plans = sa.table(
        "plans",
        sa.column("id", sa.UUID()), sa.column("code", sa.String()), sa.column("name", sa.String()), sa.column("tagline", sa.String()),
        sa.column("price_month", sa.Numeric()), sa.column("max_workers", sa.Integer()), sa.column("max_spaces", sa.Integer()),
        sa.column("storage_gb", sa.Integer()), sa.column("whatsapp_per_month", sa.Integer()), sa.column("is_featured", sa.Boolean()),
        sa.column("is_active", sa.Boolean()), sa.column("sort_order", sa.Integer()),
    )
    op.bulk_insert(
        plans,
        [
            dict(id=uuid.uuid4(), code=c, name=n, tagline=t, price_month=p, max_workers=w, max_spaces=sp, storage_gb=g,
                 whatsapp_per_month=wa, is_featured=f, is_active=True, sort_order=o)
            for c, n, t, p, w, sp, g, wa, f, o in SEED_PLANS
        ],
    )
    # tenants has FORCE row-level security, which also applies to the owner role: switch to system mode first.
    op.execute("select set_config('app.system', 'on', true)")
    # Venues made before plans existed were on 'trial': move them to 'Venue' with a 30-day trial from creation.
    op.execute("update tenants set plan = 'venue', trial_ends_at = created_at + interval '30 days' where plan = 'trial'")
    op.execute("update tenants set paused_at = updated_at where status = 'paused' and paused_at is null")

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
    op.execute("select set_config('app.system', 'on', true)")
    op.execute("update tenants set plan = 'trial' where trial_ends_at is not null")
    op.drop_column("super_admins", "last_login_at")
    op.drop_column("super_admins", "must_change_password")
    op.drop_column("tenants", "paused_at")
    op.drop_column("tenants", "trial_ends_at")
    op.drop_index(op.f("ix_console_trusted_browsers_admin_id"), table_name="console_trusted_browsers")
    op.drop_table("console_trusted_browsers")
    op.drop_index(op.f("ix_console_sessions_admin_id"), table_name="console_sessions")
    op.drop_table("console_sessions")
    op.drop_table("platform_settings")
    op.drop_table("plans")
