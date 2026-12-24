import enum
import uuid
from datetime import date, datetime
from decimal import Decimal

from sqlalchemy import (
    Boolean,
    CheckConstraint,
    Date,
    DateTime,
    Enum,
    ForeignKey,
    Index,
    Integer,
    JSON,
    Numeric,
    String,
    Text,
    UniqueConstraint,
    Uuid,
    func,
)
from sqlalchemy.orm import Mapped, mapped_column

from app.db import Base


class Role(str, enum.Enum):
    SUPER_ADMIN = "SUPER_ADMIN"
    HR_ADMIN = "HR_ADMIN"
    MANAGER = "MANAGER"
    ACCOUNTS = "ACCOUNTS"
    EMPLOYEE = "EMPLOYEE"


class AttendanceType(str, enum.Enum):
    SIGN_IN = "SIGN_IN"
    SIGN_OUT = "SIGN_OUT"


class ClaimStatus(str, enum.Enum):
    DRAFT = "DRAFT"
    SUBMITTED = "SUBMITTED"
    MANAGER_REJECTED = "MANAGER_REJECTED"
    MANAGER_APPROVED = "MANAGER_APPROVED"
    ACCOUNTS_REJECTED = "ACCOUNTS_REJECTED"
    APPROVED = "APPROVED"
    PAID = "PAID"


class Decision(str, enum.Enum):
    APPROVED = "APPROVED"
    REJECTED = "REJECTED"


class TimestampMixin:
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), nullable=False
    )
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), onupdate=func.now(), nullable=False
    )


class DayTask(TimestampMixin, Base):
    __tablename__ = "day_tasks"
    __table_args__ = (
        Index("ix_day_tasks_employee_date", "employee_id", "task_date"),
        CheckConstraint(
            "status in ('ASSIGNED','IN_PROGRESS','COMPLETED','CANCELLED')",
            name="ck_day_tasks_status",
        ),
        CheckConstraint(
            "priority in ('LOW','NORMAL','HIGH','URGENT')",
            name="ck_day_tasks_priority",
        ),
    )

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True, default=uuid.uuid4)
    employee_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("employees.id"), nullable=False)
    assigned_by_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id"), nullable=False)
    title: Mapped[str] = mapped_column(String(160), nullable=False)
    description: Mapped[str] = mapped_column(Text, default="", nullable=False)
    task_date: Mapped[date] = mapped_column(Date, nullable=False)
    priority: Mapped[str] = mapped_column(String(16), default="NORMAL", nullable=False)
    status: Mapped[str] = mapped_column(String(16), default="ASSIGNED", nullable=False)


class Department(TimestampMixin, Base):
    __tablename__ = "departments"

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True, default=uuid.uuid4)
    name: Mapped[str] = mapped_column(String(120), unique=True, nullable=False)


class Employee(TimestampMixin, Base):
    __tablename__ = "employees"
    __table_args__ = (UniqueConstraint("employee_code"),)

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True, default=uuid.uuid4)
    employee_code: Mapped[str] = mapped_column(String(64), nullable=False)
    full_name: Mapped[str] = mapped_column(String(160), nullable=False)
    email: Mapped[str] = mapped_column(String(254), unique=True, nullable=False)
    department_id: Mapped[uuid.UUID | None] = mapped_column(ForeignKey("departments.id"))
    manager_id: Mapped[uuid.UUID | None] = mapped_column(ForeignKey("employees.id"))
    active: Mapped[bool] = mapped_column(Boolean, default=True, nullable=False)


class User(TimestampMixin, Base):
    __tablename__ = "users"

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True, default=uuid.uuid4)
    employee_id: Mapped[uuid.UUID | None] = mapped_column(
        ForeignKey("employees.id"), unique=True
    )
    access_role_id: Mapped[uuid.UUID | None] = mapped_column(ForeignKey("access_roles.id"))
    username: Mapped[str] = mapped_column(String(120), unique=True, index=True, nullable=False)
    password_hash: Mapped[str] = mapped_column(String(256), nullable=False)
    role: Mapped[Role] = mapped_column(Enum(Role, native_enum=False), nullable=False)
    active: Mapped[bool] = mapped_column(Boolean, default=True, nullable=False)


class AccessRole(TimestampMixin, Base):
    __tablename__ = "access_roles"

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True, default=uuid.uuid4)
    name: Mapped[str] = mapped_column(String(120), nullable=False)
    description: Mapped[str] = mapped_column(String(500), default="", nullable=False)
    permissions: Mapped[list[str]] = mapped_column(JSON, default=list, nullable=False)


Index("uq_access_roles_name_lower", func.lower(AccessRole.name), unique=True)


class Device(TimestampMixin, Base):
    __tablename__ = "devices"
    __table_args__ = (UniqueConstraint("device_uuid"),)

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True, default=uuid.uuid4)
    device_uuid: Mapped[str] = mapped_column(String(128), nullable=False)
    user_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id"), nullable=False)
    display_name: Mapped[str] = mapped_column(String(120), default="", nullable=False)
    platform: Mapped[str] = mapped_column(String(32), default="Android", nullable=False)
    app_version: Mapped[str] = mapped_column(String(40), default="", nullable=False)
    approved_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    revoked_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    token_version: Mapped[int] = mapped_column(Integer, default=0, nullable=False)


class RefreshToken(TimestampMixin, Base):
    __tablename__ = "refresh_tokens"

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True, default=uuid.uuid4)
    user_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id"), nullable=False)
    device_id: Mapped[uuid.UUID | None] = mapped_column(ForeignKey("devices.id"))
    token_hash: Mapped[str] = mapped_column(String(64), unique=True, nullable=False)
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    revoked_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))


class AttendanceEvent(TimestampMixin, Base):
    __tablename__ = "attendance_events"
    __table_args__ = (
        UniqueConstraint("id", "user_id", name="uq_attendance_event_user"),
        Index("ix_attendance_user_recorded", "user_id", "device_timestamp"),
        CheckConstraint("event_type in ('SIGN_IN', 'SIGN_OUT')"),
        CheckConstraint("latitude between -90 and 90"),
        CheckConstraint("longitude between -180 and 180"),
        CheckConstraint("accuracy_m > 0"),
    )

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True)
    user_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id"), nullable=False)
    device_id: Mapped[uuid.UUID | None] = mapped_column(ForeignKey("devices.id"))
    event_type: Mapped[AttendanceType] = mapped_column(
        Enum(AttendanceType, native_enum=False), nullable=False
    )
    device_timestamp: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    timezone: Mapped[str] = mapped_column(String(64), nullable=False)
    received_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), nullable=False
    )
    latitude: Mapped[Decimal] = mapped_column(Numeric(9, 6), nullable=False)
    longitude: Mapped[Decimal] = mapped_column(Numeric(9, 6), nullable=False)
    accuracy_m: Mapped[Decimal] = mapped_column(Numeric(8, 2), nullable=False)
    attachment_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("attachments.id"), nullable=False)
    payload_hash: Mapped[str] = mapped_column(String(64), nullable=False)


class AttendanceCorrection(Base):
    __tablename__ = "attendance_corrections"

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True, default=uuid.uuid4)
    event_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("attendance_events.id"), nullable=False)
    actor_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id"), nullable=False)
    reason: Mapped[str] = mapped_column(Text, nullable=False)
    corrected_timestamp: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    corrected_latitude: Mapped[Decimal | None] = mapped_column(Numeric(9, 6))
    corrected_longitude: Mapped[Decimal | None] = mapped_column(Numeric(9, 6))
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), nullable=False
    )


class TrackingSession(TimestampMixin, Base):
    __tablename__ = "tracking_sessions"
    __table_args__ = (Index("ix_tracking_user_started", "user_id", "started_at"),)

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True)
    user_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id"), nullable=False)
    device_id: Mapped[uuid.UUID | None] = mapped_column(ForeignKey("devices.id"))
    started_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    ended_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    closed_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    raw_distance_km: Mapped[Decimal] = mapped_column(
        Numeric(12, 3), default=Decimal("0"), nullable=False
    )
    validated_distance_km: Mapped[Decimal] = mapped_column(
        Numeric(12, 3), default=Decimal("0"), nullable=False
    )


class Attachment(TimestampMixin, Base):
    __tablename__ = "attachments"
    __table_args__ = (
        CheckConstraint("expected_size > 0"),
        CheckConstraint("purpose in ('ATTENDANCE', 'RECEIPT')"),
        UniqueConstraint("storage_key"),
    )

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True)
    user_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id"), nullable=False)
    filename: Mapped[str] = mapped_column(String(255), nullable=False)
    content_type: Mapped[str] = mapped_column(String(100), nullable=False)
    expected_size: Mapped[int] = mapped_column(Integer, nullable=False)
    expected_sha256: Mapped[str] = mapped_column(String(64), nullable=False)
    storage_key: Mapped[str] = mapped_column(String(80), nullable=False)
    purpose: Mapped[str] = mapped_column(String(16), default="RECEIPT", nullable=False)
    complete: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)


class GPSLocation(Base):
    __tablename__ = "gps_locations"
    __table_args__ = (
        UniqueConstraint("session_id", "sequence_number"),
        Index("ix_gps_session_timestamp", "session_id", "recorded_at"),
        CheckConstraint("sequence_number >= 0"),
        CheckConstraint("latitude between -90 and 90"),
        CheckConstraint("longitude between -180 and 180"),
        CheckConstraint("accuracy_m > 0"),
    )

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True)
    session_id: Mapped[uuid.UUID] = mapped_column(
        ForeignKey("tracking_sessions.id"), nullable=False
    )
    sequence_number: Mapped[int] = mapped_column(Integer, nullable=False)
    recorded_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    latitude: Mapped[Decimal] = mapped_column(Numeric(9, 6), nullable=False)
    longitude: Mapped[Decimal] = mapped_column(Numeric(9, 6), nullable=False)
    accuracy_m: Mapped[Decimal] = mapped_column(Numeric(8, 2), nullable=False)
    speed_mps: Mapped[Decimal | None] = mapped_column(Numeric(8, 2))
    altitude_m: Mapped[Decimal | None] = mapped_column(Numeric(8, 2))
    excluded_reason: Mapped[str | None] = mapped_column(String(80))


class DailyTravelSummary(Base):
    __tablename__ = "daily_travel_summaries"
    __table_args__ = (
        UniqueConstraint("user_id", "travel_date"),
        CheckConstraint("raw_distance_km >= 0"),
        CheckConstraint("validated_distance_km >= 0"),
        CheckConstraint("approved_distance_km is null or approved_distance_km >= 0"),
        CheckConstraint(
            "approval_status in ('PENDING', 'APPROVED', 'REJECTED')",
        ),
    )

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True, default=uuid.uuid4)
    user_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id"), nullable=False)
    travel_date: Mapped[date] = mapped_column(Date, nullable=False)
    raw_distance_km: Mapped[Decimal] = mapped_column(Numeric(12, 3), nullable=False)
    validated_distance_km: Mapped[Decimal] = mapped_column(Numeric(12, 3), nullable=False)
    approved_distance_km: Mapped[Decimal | None] = mapped_column(Numeric(12, 3))
    approval_status: Mapped[str] = mapped_column(
        String(16), default="PENDING", nullable=False
    )
    approved_by_id: Mapped[uuid.UUID | None] = mapped_column(ForeignKey("users.id"))
    approved_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    rejection_comment: Mapped[str | None] = mapped_column(Text)


class ReimbursementRate(Base):
    __tablename__ = "reimbursement_rates"
    __table_args__ = (
        CheckConstraint("rate_per_km >= 0"),
        CheckConstraint("effective_to is null or effective_to >= effective_from"),
    )

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True, default=uuid.uuid4)
    rate_per_km: Mapped[Decimal] = mapped_column(Numeric(12, 4), nullable=False)
    currency: Mapped[str] = mapped_column(String(3), default="INR", nullable=False)
    effective_from: Mapped[date] = mapped_column(Date, nullable=False)
    effective_to: Mapped[date | None] = mapped_column(Date)


class ExpenseCategory(Base):
    __tablename__ = "expense_categories"

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True, default=uuid.uuid4)
    name: Mapped[str] = mapped_column(String(80), unique=True, nullable=False)
    active: Mapped[bool] = mapped_column(Boolean, default=True, nullable=False)


class Expense(TimestampMixin, Base):
    __tablename__ = "expenses"
    __table_args__ = (
        CheckConstraint("amount > 0"),
        CheckConstraint(
            "approval_status in ('PENDING', 'APPROVED', 'REJECTED')",
        ),
        Index("ix_expense_user_date", "user_id", "spent_on"),
    )

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True)
    user_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id"), nullable=False)
    category_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("expense_categories.id"), nullable=False)
    spent_on: Mapped[date] = mapped_column(Date, nullable=False)
    amount: Mapped[Decimal] = mapped_column(Numeric(12, 2), nullable=False)
    currency: Mapped[str] = mapped_column(String(3), nullable=False)
    description: Mapped[str] = mapped_column(String(500), default="", nullable=False)
    payment_mode: Mapped[str] = mapped_column(String(40), nullable=False)
    attachment_id: Mapped[uuid.UUID | None] = mapped_column(ForeignKey("attachments.id"))
    submitted: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    approval_status: Mapped[str] = mapped_column(
        String(16), default="PENDING", nullable=False
    )
    approved_by_id: Mapped[uuid.UUID | None] = mapped_column(ForeignKey("users.id"))
    approved_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    rejection_comment: Mapped[str | None] = mapped_column(Text)


class MonthlyClaim(TimestampMixin, Base):
    __tablename__ = "monthly_claims"
    __table_args__ = (
        UniqueConstraint("user_id", "claim_month", "claim_year"),
        CheckConstraint("claim_month between 1 and 12"),
        CheckConstraint("claim_year between 2000 and 2200"),
        CheckConstraint("total_amount >= 0"),
        Index("ix_claim_status_created", "status", "created_at"),
    )

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True)
    user_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id"), nullable=False)
    claim_month: Mapped[int] = mapped_column(Integer, nullable=False)
    claim_year: Mapped[int] = mapped_column(Integer, nullable=False)
    status: Mapped[ClaimStatus] = mapped_column(
        Enum(ClaimStatus, native_enum=False), default=ClaimStatus.DRAFT, nullable=False
    )
    total_amount: Mapped[Decimal] = mapped_column(Numeric(12, 2), default=Decimal("0"), nullable=False)
    currency: Mapped[str | None] = mapped_column(String(3))
    submitted_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    idempotency_hash: Mapped[str] = mapped_column(String(64), nullable=False)


class ClaimItem(Base):
    __tablename__ = "claim_items"
    __table_args__ = (
        UniqueConstraint("expense_id"),
        UniqueConstraint("travel_summary_id"),
        CheckConstraint("amount > 0"),
    )

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True, default=uuid.uuid4)
    claim_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("monthly_claims.id"), nullable=False)
    expense_id: Mapped[uuid.UUID | None] = mapped_column(ForeignKey("expenses.id"))
    travel_summary_id: Mapped[uuid.UUID | None] = mapped_column(
        ForeignKey("daily_travel_summaries.id")
    )
    description: Mapped[str] = mapped_column(String(300), nullable=False)
    amount: Mapped[Decimal] = mapped_column(Numeric(12, 2), nullable=False)
    currency: Mapped[str] = mapped_column(String(3), nullable=False)
    snapshot: Mapped[dict] = mapped_column(JSON, default=dict, nullable=False)


class Approval(Base):
    __tablename__ = "approvals"
    __table_args__ = (
        CheckConstraint("stage in ('manager', 'accounts')"),
        CheckConstraint("decision in ('APPROVED', 'REJECTED')"),
    )

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True, default=uuid.uuid4)
    claim_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("monthly_claims.id"), nullable=False)
    reviewer_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id"), nullable=False)
    stage: Mapped[str] = mapped_column(String(20), nullable=False)
    decision: Mapped[Decision] = mapped_column(Enum(Decision, native_enum=False), nullable=False)
    comment: Mapped[str] = mapped_column(Text, default="", nullable=False)
    decided_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), nullable=False
    )


class Payment(Base):
    __tablename__ = "payments"
    __table_args__ = (CheckConstraint("amount > 0"),)

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True, default=uuid.uuid4)
    claim_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("monthly_claims.id"), unique=True)
    paid_by_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id"), nullable=False)
    amount: Mapped[Decimal] = mapped_column(Numeric(12, 2), nullable=False)
    currency: Mapped[str] = mapped_column(String(3), nullable=False)
    paid_on: Mapped[date] = mapped_column(Date, nullable=False)
    reference: Mapped[str] = mapped_column(String(120), nullable=False)


class SyncBatch(Base):
    __tablename__ = "sync_batches"

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True, default=uuid.uuid4)
    user_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id"), nullable=False)
    received_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), nullable=False
    )


class SyncRecordLog(Base):
    __tablename__ = "sync_record_logs"
    __table_args__ = (UniqueConstraint("user_id", "record_id", "operation"),)

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True, default=uuid.uuid4)
    user_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id"), nullable=False)
    record_id: Mapped[uuid.UUID] = mapped_column(Uuid, nullable=False)
    operation: Mapped[str] = mapped_column(String(80), nullable=False)
    result: Mapped[str] = mapped_column(String(30), nullable=False)
    logged_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), nullable=False
    )


class AuditLog(Base):
    __tablename__ = "audit_logs"

    id: Mapped[uuid.UUID] = mapped_column(Uuid, primary_key=True, default=uuid.uuid4)
    actor_id: Mapped[uuid.UUID | None] = mapped_column(ForeignKey("users.id"))
    action: Mapped[str] = mapped_column(String(100), nullable=False)
    resource_type: Mapped[str] = mapped_column(String(80), nullable=False)
    resource_id: Mapped[uuid.UUID | None] = mapped_column(Uuid)
    details: Mapped[dict] = mapped_column(JSON, default=dict, nullable=False)
    occurred_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), nullable=False
    )
