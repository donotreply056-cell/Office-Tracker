"""Add travel approval state and claim travel references."""

import sqlalchemy as sa
from alembic import op

revision = "0002_travel_approval"
down_revision = "0001_initial"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.add_column(
        "daily_travel_summaries",
        sa.Column(
            "approval_status",
            sa.String(length=16),
            server_default="PENDING",
            nullable=False,
        ),
    )
    op.add_column(
        "daily_travel_summaries",
        sa.Column("approved_by_id", sa.Uuid(), nullable=True),
    )
    op.add_column(
        "daily_travel_summaries",
        sa.Column("approved_at", sa.DateTime(timezone=True), nullable=True),
    )
    op.add_column(
        "daily_travel_summaries",
        sa.Column("rejection_comment", sa.Text(), nullable=True),
    )
    op.create_foreign_key(
        "fk_daily_travel_approved_by",
        "daily_travel_summaries",
        "users",
        ["approved_by_id"],
        ["id"],
    )
    op.create_check_constraint(
        "ck_daily_travel_approval_status",
        "daily_travel_summaries",
        "approval_status in ('PENDING', 'APPROVED', 'REJECTED')",
    )
    op.add_column(
        "claim_items",
        sa.Column("travel_summary_id", sa.Uuid(), nullable=True),
    )
    op.create_foreign_key(
        "fk_claim_item_travel_summary",
        "claim_items",
        "daily_travel_summaries",
        ["travel_summary_id"],
        ["id"],
    )
    op.create_unique_constraint(
        "uq_claim_item_travel_summary",
        "claim_items",
        ["travel_summary_id"],
    )


def downgrade() -> None:
    op.drop_constraint("uq_claim_item_travel_summary", "claim_items", type_="unique")
    op.drop_constraint("fk_claim_item_travel_summary", "claim_items", type_="foreignkey")
    op.drop_column("claim_items", "travel_summary_id")
    op.drop_constraint(
        "ck_daily_travel_approval_status",
        "daily_travel_summaries",
        type_="check",
    )
    op.drop_constraint(
        "fk_daily_travel_approved_by",
        "daily_travel_summaries",
        type_="foreignkey",
    )
    op.drop_column("daily_travel_summaries", "rejection_comment")
    op.drop_column("daily_travel_summaries", "approved_at")
    op.drop_column("daily_travel_summaries", "approved_by_id")
    op.drop_column("daily_travel_summaries", "approval_status")
