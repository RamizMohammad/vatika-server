"""Console drafts: the Add venue wizard is saved as it is filled in and opens again where it was left.

Revision ID: 0007
Revises: 0006
"""

import os
from typing import Sequence, Union

import sqlalchemy as sa
from alembic import op
from sqlalchemy.dialects import postgresql

revision: str = "0007"
down_revision: Union[str, Sequence[str], None] = "0006"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

APP_ROLE = os.environ.get("APP_DB_ROLE", "eventflow_app")


def upgrade() -> None:
    # A platform table (no venue), like console_sessions: no row-level security.
    op.create_table(
        "console_drafts",
        sa.Column("admin_id", sa.UUID(), nullable=False),
        sa.Column("kind", sa.String(length=40), nullable=False),
        sa.Column("step", sa.Integer(), server_default="1", nullable=False),
        sa.Column("data", postgresql.JSONB(astext_type=sa.Text()), server_default=sa.text("'{}'::jsonb"), nullable=False),
        sa.Column("logo_key", sa.String(length=300), nullable=True),
        sa.Column("updated_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.ForeignKeyConstraint(["admin_id"], ["super_admins.id"], name=op.f("fk_console_drafts_admin_id_super_admins"), ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("admin_id", "kind", name=op.f("pk_console_drafts")),
    )
    op.execute(
        f"""
        do $$ begin
          if exists (select 1 from pg_roles where rolname = '{APP_ROLE}') then
            grant select, insert, update, delete on console_drafts to {APP_ROLE};
          end if;
        end $$;
        """
    )


def downgrade() -> None:
    op.drop_table("console_drafts")
