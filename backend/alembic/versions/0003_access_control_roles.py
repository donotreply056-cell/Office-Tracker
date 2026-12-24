"""Add configurable admin access roles."""

import sqlalchemy as sa
from alembic import op

revision = "0003_access_roles"
down_revision = "0002_travel_approval"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "access_roles",
        sa.Column("id", sa.Uuid(), nullable=False),
        sa.Column("name", sa.String(length=120), nullable=False),
        sa.Column(
            "description",
            sa.String(length=500),
            server_default="",
            nullable=False,
        ),
        sa.Column("permissions", sa.JSON(), nullable=False),
        sa.Column(
            "created_at",
            sa.DateTime(timezone=True),
            server_default=sa.func.now(),
            nullable=False,
        ),
        sa.Column(
            "updated_at",
            sa.DateTime(timezone=True),
            server_default=sa.func.now(),
            nullable=False,
        ),
        sa.PrimaryKeyConstraint("id"),
    )
    op.create_index(
        "uq_access_roles_name_lower",
        "access_roles",
        [sa.text("lower(name)")],
        unique=True,
    )
    op.add_column("users", sa.Column("access_role_id", sa.Uuid(), nullable=True))
    op.create_foreign_key(
        "fk_users_access_role",
        "users",
        "access_roles",
        ["access_role_id"],
        ["id"],
    )


def downgrade() -> None:
    op.drop_constraint("fk_users_access_role", "users", type_="foreignkey")
    op.drop_column("users", "access_role_id")
    op.drop_index("uq_access_roles_name_lower", table_name="access_roles")
    op.drop_table("access_roles")
