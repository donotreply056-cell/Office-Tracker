"""Add employee day tasks."""

import sqlalchemy as sa
from alembic import op

revision = "0005_day_tasks"
down_revision = "0004_expense_approval"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "day_tasks",
        sa.Column("id", sa.Uuid(), nullable=False),
        sa.Column("employee_id", sa.Uuid(), nullable=False),
        sa.Column("assigned_by_id", sa.Uuid(), nullable=False),
        sa.Column("title", sa.String(length=160), nullable=False),
        sa.Column("description", sa.Text(), server_default="", nullable=False),
        sa.Column("task_date", sa.Date(), nullable=False),
        sa.Column("priority", sa.String(length=16), server_default="NORMAL", nullable=False),
        sa.Column("status", sa.String(length=16), server_default="ASSIGNED", nullable=False),
        sa.Column("created_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False),
        sa.ForeignKeyConstraint(["employee_id"], ["employees.id"]),
        sa.ForeignKeyConstraint(["assigned_by_id"], ["users.id"]),
        sa.PrimaryKeyConstraint("id"),
        sa.CheckConstraint(
            "status in ('ASSIGNED','IN_PROGRESS','COMPLETED','CANCELLED')",
            name="ck_day_tasks_status",
        ),
        sa.CheckConstraint(
            "priority in ('LOW','NORMAL','HIGH','URGENT')",
            name="ck_day_tasks_priority",
        ),
    )
    op.create_index("ix_day_tasks_employee_date", "day_tasks", ["employee_id", "task_date"])


def downgrade() -> None:
    op.drop_index("ix_day_tasks_employee_date", table_name="day_tasks")
    op.drop_table("day_tasks")
