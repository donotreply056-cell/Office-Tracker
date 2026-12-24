"""Add individual expense approval state."""

import sqlalchemy as sa
from alembic import op

revision = "0004_expense_approval"
down_revision = "0003_access_roles"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.add_column(
        "expenses",
        sa.Column(
            "approval_status",
            sa.String(length=16),
            server_default="PENDING",
            nullable=False,
        ),
    )
    op.add_column(
        "expenses",
        sa.Column("approved_by_id", sa.Uuid(), nullable=True),
    )
    op.add_column(
        "expenses",
        sa.Column("approved_at", sa.DateTime(timezone=True), nullable=True),
    )
    op.add_column(
        "expenses",
        sa.Column("rejection_comment", sa.Text(), nullable=True),
    )
    op.create_foreign_key(
        "fk_expenses_approved_by",
        "expenses",
        "users",
        ["approved_by_id"],
        ["id"],
    )
    op.create_check_constraint(
        "ck_expenses_approval_status",
        "expenses",
        "approval_status in ('PENDING', 'APPROVED', 'REJECTED')",
    )
    op.execute(
        """
        UPDATE expenses
        SET approval_status = 'APPROVED'
        WHERE submitted = true
        """
    )
    op.alter_column("expenses", "approval_status", server_default=None)


def downgrade() -> None:
    op.drop_constraint(
        "ck_expenses_approval_status",
        "expenses",
        type_="check",
    )
    op.drop_constraint(
        "fk_expenses_approved_by",
        "expenses",
        type_="foreignkey",
    )
    op.drop_column("expenses", "rejection_comment")
    op.drop_column("expenses", "approved_at")
    op.drop_column("expenses", "approved_by_id")
    op.drop_column("expenses", "approval_status")
