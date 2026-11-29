"""Phase 7: tasks, task links / updates / photos, event schedule and crew, ready-made task lists (row-level security).

Revision ID: 0005
Revises: 0004
"""

import os
from typing import Sequence, Union

import sqlalchemy as sa
from alembic import op
from sqlalchemy.dialects import postgresql

revision: str = "0005"
down_revision: Union[str, Sequence[str], None] = "0004"
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None

NEW_TABLES = ["tasks", "task_links", "task_updates", "task_photos", "schedule_items", "event_crew", "task_lists"]
APP_ROLE = os.environ.get("APP_DB_ROLE", "eventflow_app")


def _cols(name: str, timestamps: bool) -> list:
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


def _table(name: str, *cols, timestamps: bool = True, extra: tuple = ()) -> None:
    op.create_table(name, *_cols(name, timestamps), *cols, sa.PrimaryKeyConstraint("id", name=f"pk_{name}"), *extra)
    op.create_index(f"ix_{name}_tenant_id", name, ["tenant_id"])


def _fk(col: str, table: str, target: str, ondelete: str, nullable: bool = True) -> sa.Column:
    return sa.Column(col, sa.UUID(), sa.ForeignKey(f"{target}.id", name=f"fk_{table}_{col}_{target}", ondelete=ondelete), nullable=nullable)


def upgrade() -> None:
    _table(
        "tasks",
        _fk("booking_id", "tasks", "bookings", "CASCADE"),
        _fk("event_id", "tasks", "booking_events", "CASCADE"),
        _fk("department_id", "tasks", "departments", "SET NULL"),
        sa.Column("title", sa.String(160), nullable=False),
        sa.Column("notes", sa.Text()),
        _fk("assignee_id", "tasks", "workers", "SET NULL"),
        sa.Column("helper_ids", postgresql.JSONB(), nullable=False, server_default=sa.text("'[]'::jsonb")),
        sa.Column("due_at", sa.DateTime(timezone=True)),
        sa.Column("status", sa.String(10), nullable=False, server_default="todo"),
        sa.Column("stuck_reason", sa.String(300)),
        sa.Column("photo_required", sa.Boolean(), nullable=False, server_default=sa.false()),
        sa.Column("family_visible", sa.Boolean(), nullable=False, server_default=sa.false()),
        sa.Column("repeat", sa.String(20)),
        sa.Column("sort_order", sa.Integer(), nullable=False, server_default="0"),
        sa.Column("started_at", sa.DateTime(timezone=True)),
        sa.Column("done_at", sa.DateTime(timezone=True)),
        sa.Column("created_by_id", sa.UUID()),
    )
    op.create_index("ix_tasks_event", "tasks", ["event_id"])
    op.create_index("ix_tasks_due", "tasks", ["tenant_id", "due_at"])
    op.create_index("ix_tasks_department_id", "tasks", ["department_id"])
    op.create_index("ix_tasks_assignee_id", "tasks", ["assignee_id"])

    _table(
        "task_links",
        _fk("task_id", "task_links", "tasks", "CASCADE", False),
        _fk("before_id", "task_links", "tasks", "CASCADE", False),
        timestamps=False,
        extra=(sa.UniqueConstraint("task_id", "before_id", name="uq_task_links_task_id_before_id"),),
    )
    op.create_index("ix_task_links_task_id", "task_links", ["task_id"])
    op.create_index("ix_task_links_before_id", "task_links", ["before_id"])

    _table(
        "task_updates",
        _fk("task_id", "task_updates", "tasks", "CASCADE", False),
        sa.Column("actor_type", sa.String(10), nullable=False),
        sa.Column("actor_id", sa.UUID()),
        sa.Column("actor_name", sa.String(120)),
        sa.Column("kind", sa.String(20), nullable=False),
        sa.Column("status", sa.String(10)),
        sa.Column("text", sa.Text()),
        sa.Column("created_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        timestamps=False,
    )
    op.create_index("ix_task_updates_task_id", "task_updates", ["task_id"])

    _table(
        "task_photos",
        _fk("task_id", "task_photos", "tasks", "CASCADE", False),
        sa.Column("photo_key", sa.String(300), nullable=False),
        sa.Column("taken_by_type", sa.String(10), nullable=False),
        sa.Column("taken_by_id", sa.UUID()),
        sa.Column("taken_by_name", sa.String(120)),
        sa.Column("hidden", sa.Boolean(), nullable=False, server_default=sa.false()),
        sa.Column("approved_at", sa.DateTime(timezone=True)),
        sa.Column("created_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        timestamps=False,
    )
    op.create_index("ix_task_photos_task_id", "task_photos", ["task_id"])

    _table(
        "schedule_items",
        _fk("event_id", "schedule_items", "booking_events", "CASCADE", False),
        sa.Column("at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("title", sa.String(160), nullable=False),
        sa.Column("notes", sa.Text()),
        sa.Column("done", sa.Boolean(), nullable=False, server_default=sa.false()),
    )
    op.create_index("ix_schedule_items_event_id", "schedule_items", ["event_id"])

    _table(
        "event_crew",
        _fk("event_id", "event_crew", "booking_events", "CASCADE", False),
        _fk("worker_id", "event_crew", "workers", "CASCADE", False),
        timestamps=False,
        extra=(sa.UniqueConstraint("event_id", "worker_id", name="uq_event_crew_event_id_worker_id"),),
    )
    op.create_index("ix_event_crew_event_id", "event_crew", ["event_id"])

    _table(
        "task_lists",
        sa.Column("name", sa.String(80), nullable=False),
        sa.Column("event_type", sa.String(30)),
        sa.Column("items", postgresql.JSONB(), nullable=False, server_default=sa.text("'[]'::jsonb")),
        extra=(sa.UniqueConstraint("tenant_id", "name", name="uq_task_lists_tenant_id_name"),),
    )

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
