import re
import uuid
from datetime import date, datetime, timezone
from decimal import Decimal
from typing import Literal

from pydantic import (
    BaseModel,
    ConfigDict,
    Field,
    ValidationInfo,
    field_validator,
    model_validator,
)


class APIModel(BaseModel):
    model_config = ConfigDict(from_attributes=True)


class ProfileResponse(APIModel):
    id: str
    name: str
    email: str
    role: str
    access_role_name: str | None = None
    permissions: list[str] = Field(default_factory=list)


class PermissionResponse(BaseModel):
    key: str
    label: str
    description: str
    group: str


class AccessRoleCreate(BaseModel):
    name: str = Field(min_length=1, max_length=120)
    description: str = Field(default="", max_length=500)
    permissions: list[str] = Field(default_factory=list, max_length=50)

    @field_validator("name")
    @classmethod
    def role_name_must_not_be_blank(cls, value: str) -> str:
        value = value.strip()
        if not value:
            raise ValueError("name must not be blank")
        return value

    @field_validator("permissions")
    @classmethod
    def permissions_must_be_unique(cls, value: list[str]) -> list[str]:
        if len(value) != len(set(value)):
            raise ValueError("permissions must not contain duplicates")
        return value


class AccessRoleUpdate(AccessRoleCreate):
    pass


class AccessRoleResponse(APIModel):
    id: uuid.UUID
    name: str
    description: str
    permissions: list[str]
    assigned_users: int


class UserAccessResponse(BaseModel):
    id: uuid.UUID
    username: str
    name: str
    role: str
    active: bool
    access_role_id: uuid.UUID | None
    access_role_name: str | None


class UserAccessRoleUpdate(BaseModel):
    access_role_id: uuid.UUID | None


class LoginRequest(BaseModel):
    username: str = Field(min_length=1, max_length=120)
    password: str = Field(min_length=1, max_length=1024)
    device_id: str = Field(min_length=1, max_length=128)
    platform: str = Field(default="Android", min_length=1, max_length=32)


class TokenResponse(BaseModel):
    access_token: str
    refresh_token: str
    access_expires_in: int
    refresh_expires_in: int


class LoginResponse(TokenResponse):
    profile: ProfileResponse


class RefreshRequest(BaseModel):
    refresh_token: str = Field(min_length=20, max_length=4096)
    device_id: str = Field(min_length=1, max_length=128)


class DeviceRegistrationRequest(BaseModel):
    device_id: str = Field(min_length=1, max_length=128)
    platform: str = Field(default="Android", min_length=1, max_length=32)
    app_version: str = Field(min_length=1, max_length=40)


class DeviceRegistrationResponse(BaseModel):
    device_id: str
    status: str


class DeviceRevocationRequest(BaseModel):
    device_id: str = Field(min_length=1, max_length=128)


class EmployeeCreate(BaseModel):
    employee_code: str = Field(min_length=1, max_length=64)
    full_name: str = Field(min_length=1, max_length=160)
    email: str = Field(min_length=3, max_length=254)
    department_id: uuid.UUID | None = None
    manager_id: uuid.UUID | None = None

    @field_validator("employee_code", "full_name")
    @classmethod
    def required_text_must_not_be_blank(cls, value: str) -> str:
        value = value.strip()
        if not value:
            raise ValueError("value must not be blank")
        return value

    @field_validator("email")
    @classmethod
    def normalize_email(cls, value: str) -> str:
        value = value.strip().lower()
        if "@" not in value or any(character.isspace() for character in value):
            raise ValueError("email must be a valid address")
        return value


class EmployeeUpdate(EmployeeCreate):
    active: bool = True


class EmployeeResponse(APIModel):
    id: uuid.UUID
    employee_code: str
    full_name: str
    email: str
    department_id: uuid.UUID | None
    manager_id: uuid.UUID | None
    active: bool


class EmployeeLoginAccountUpdate(BaseModel):
    username: str = Field(min_length=3, max_length=120)
    password: str | None = Field(default=None, min_length=12, max_length=128)
    active: bool | None = None

    @field_validator("username")
    @classmethod
    def normalize_login_username(cls, value: str) -> str:
        value = value.strip()
        if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._@+-]{2,119}", value):
            raise ValueError(
                "username must be 3-120 characters and contain only letters, "
                "numbers, dot, underscore, at-sign, plus, or hyphen"
            )
        return value.lower()


class EmployeeLoginAccountResponse(BaseModel):
    configured: bool
    username: str | None
    role: str | None
    active: bool | None
    employee_active: bool


class DepartmentCreate(BaseModel):
    name: str = Field(min_length=1, max_length=120)

    @field_validator("name")
    @classmethod
    def department_name_must_not_be_blank(cls, value: str) -> str:
        value = value.strip()
        if not value:
            raise ValueError("name must not be blank")
        return value


class DepartmentResponse(APIModel):
    id: uuid.UUID
    name: str


class AttendanceEventCreate(BaseModel):
    id: uuid.UUID
    event_type: Literal["SIGN_IN", "SIGN_OUT"]
    device_timestamp: datetime
    timezone: str = Field(min_length=1, max_length=64)
    latitude: Decimal = Field(ge=-90, le=90)
    longitude: Decimal = Field(ge=-180, le=180)
    accuracy_m: Decimal = Field(gt=0, le=10000)
    device_id: str | None = Field(default=None, max_length=128)
    attachment_id: uuid.UUID

    @field_validator("device_timestamp")
    @classmethod
    def timestamp_must_be_timezone_aware(cls, value: datetime) -> datetime:
        if value.tzinfo is None or value.utcoffset() is None:
            raise ValueError("device_timestamp must include a timezone")
        return value.astimezone(timezone.utc)


class AttendanceEventResponse(BaseModel):
    id: uuid.UUID
    status: str
    received_at: datetime


class AttendanceHistoryItem(APIModel):
    id: uuid.UUID
    event_type: str
    device_timestamp: datetime
    received_at: datetime
    latitude: Decimal
    longitude: Decimal
    accuracy_m: Decimal
    attachment_id: uuid.UUID | None


class AdminAttendanceHistoryItem(AttendanceHistoryItem):
    employee_id: uuid.UUID | None
    employee_name: str


class TrackingSessionCreate(BaseModel):
    id: uuid.UUID
    started_at: datetime
    ended_at: datetime | None = None
    device_id: str | None = Field(default=None, max_length=128)

    @field_validator("started_at", "ended_at")
    @classmethod
    def timestamps_must_be_timezone_aware(cls, value: datetime | None) -> datetime | None:
        if value is None:
            return None
        if value.tzinfo is None or value.utcoffset() is None:
            raise ValueError("tracking timestamps must include a timezone")
        return value.astimezone(timezone.utc)

    @model_validator(mode="after")
    def end_must_follow_start(self) -> "TrackingSessionCreate":
        if self.ended_at is not None and self.ended_at < self.started_at:
            raise ValueError("ended_at must not precede started_at")
        return self


class TrackingSessionCloseRequest(BaseModel):
    ended_at: datetime | None = None

    @field_validator("ended_at")
    @classmethod
    def end_timestamp_must_be_timezone_aware(
        cls,
        value: datetime | None,
    ) -> datetime | None:
        if value is None:
            return None
        if value.tzinfo is None or value.utcoffset() is None:
            raise ValueError("ended_at must include a timezone")
        return value.astimezone(timezone.utc)


class GPSPointCreate(BaseModel):
    id: uuid.UUID
    sequence_number: int = Field(ge=0)
    recorded_at: datetime
    latitude: Decimal = Field(ge=-90, le=90)
    longitude: Decimal = Field(ge=-180, le=180)
    accuracy_m: Decimal = Field(gt=0, le=10000)
    speed_mps: Decimal | None = Field(default=None, ge=0, le=100)
    altitude_m: Decimal | None = Field(default=None, ge=-1000, le=10000)

    @field_validator("recorded_at")
    @classmethod
    def timestamp_must_be_timezone_aware(cls, value: datetime) -> datetime:
        if value.tzinfo is None or value.utcoffset() is None:
            raise ValueError("recorded_at must include a timezone")
        return value.astimezone(timezone.utc)


class GPSBatchRequest(BaseModel):
    locations: list[GPSPointCreate] = Field(min_length=1, max_length=500)


class GPSRecordResult(BaseModel):
    id: uuid.UUID
    status: str
    excluded_reason: str | None = None


class GPSBatchResponse(BaseModel):
    results: list[GPSRecordResult]


class AttachmentInitiateRequest(BaseModel):
    id: uuid.UUID
    filename: str = Field(min_length=1, max_length=255)
    content_type: Literal["image/jpeg", "image/png", "application/pdf"]
    purpose: Literal["ATTENDANCE", "RECEIPT"] = "RECEIPT"
    size_bytes: int = Field(gt=0)
    sha256: str = Field(pattern=r"^[a-fA-F0-9]{64}$")

    @model_validator(mode="after")
    def attendance_attachment_must_be_an_image(self) -> "AttachmentInitiateRequest":
        if self.purpose == "ATTENDANCE" and self.content_type not in {
            "image/jpeg",
            "image/png",
        }:
            raise ValueError("Attendance evidence must be a JPEG or PNG image")
        return self


class AttachmentResponse(BaseModel):
    id: uuid.UUID
    status: str
    content_type: str
    size_bytes: int
    sha256: str


class ExpenseCreate(BaseModel):
    id: uuid.UUID
    spent_on: date
    category_id: uuid.UUID
    amount: Decimal = Field(gt=0, max_digits=12, decimal_places=2)
    currency: str = Field(pattern=r"^[A-Z]{3}$")
    description: str = Field(default="", max_length=500)
    payment_mode: str = Field(min_length=1, max_length=40)
    attachment_id: uuid.UUID | None = None


class ExpenseUpdate(BaseModel):
    spent_on: date
    category_id: uuid.UUID
    amount: Decimal = Field(gt=0, max_digits=12, decimal_places=2)
    currency: str = Field(pattern=r"^[A-Z]{3}$")
    description: str = Field(default="", max_length=500)
    payment_mode: str = Field(min_length=1, max_length=40)
    attachment_id: uuid.UUID | None = None


class ExpenseResponse(APIModel):
    id: uuid.UUID
    spent_on: date
    category_id: uuid.UUID
    amount: Decimal
    currency: str
    description: str
    payment_mode: str
    attachment_id: uuid.UUID | None
    submitted: bool
    approval_status: str
    approved_by_id: uuid.UUID | None
    approved_at: datetime | None
    rejection_comment: str | None


class AdminExpenseResponse(ExpenseResponse):
    user_id: uuid.UUID
    employee_id: uuid.UUID | None
    employee_code: str | None
    employee_name: str
    category_name: str


class ClaimResponse(APIModel):
    id: uuid.UUID
    claim_month: int
    claim_year: int
    status: str
    total_amount: Decimal
    currency: str | None
    submitted_at: datetime | None
    rejection_comment: str | None = None


class ClaimDecisionRequest(BaseModel):
    decision: Literal["APPROVED", "REJECTED"]
    comment: str = Field(default="", max_length=2000)


class PaymentCreate(BaseModel):
    amount: Decimal = Field(gt=0, max_digits=12, decimal_places=2)
    paid_on: date
    reference: str = Field(min_length=1, max_length=120)


class AdminPayableClaimResponse(ClaimResponse):
    user_id: uuid.UUID
    employee_id: uuid.UUID | None
    employee_code: str | None
    employee_name: str


class AdminPaymentResponse(BaseModel):
    id: uuid.UUID
    claim_id: uuid.UUID
    user_id: uuid.UUID
    employee_id: uuid.UUID | None
    employee_code: str | None
    employee_name: str
    amount: Decimal
    currency: str
    paid_on: date
    reference: str
    paid_by_id: uuid.UUID


class ExpenseCategoryResponse(APIModel):
    id: uuid.UUID
    name: str


class ClaimItemInput(BaseModel):
    description: str = Field(min_length=1, max_length=300)
    amount: Decimal = Field(gt=0, max_digits=12, decimal_places=2)
    currency: str = Field(pattern=r"^[A-Z]{3}$")
    snapshot: dict = Field(default_factory=dict)
    expense_id: uuid.UUID | None = None
    travel_summary_id: uuid.UUID | None = None

    @model_validator(mode="after")
    def item_has_at_most_one_source(self) -> "ClaimItemInput":
        if self.expense_id is not None and self.travel_summary_id is not None:
            raise ValueError("A claim item cannot reference both an expense and travel")
        return self


class ClaimCreate(BaseModel):
    id: uuid.UUID
    claim_month: int = Field(ge=1, le=12)
    claim_year: int = Field(ge=2000, le=2200)
    items: list[ClaimItemInput] = Field(default_factory=list, max_length=200)


class ClaimUpdate(BaseModel):
    items: list[ClaimItemInput] = Field(min_length=1, max_length=200)


class AttendanceCorrectionCreate(BaseModel):
    reason: str = Field(min_length=1, max_length=2000)
    corrected_timestamp: datetime | None = None
    corrected_latitude: Decimal | None = Field(default=None, ge=-90, le=90)
    corrected_longitude: Decimal | None = Field(default=None, ge=-180, le=180)

    @field_validator("reason")
    @classmethod
    def correction_reason_must_not_be_blank(cls, value: str) -> str:
        value = value.strip()
        if not value:
            raise ValueError("reason must not be blank")
        return value

    @field_validator("corrected_timestamp")
    @classmethod
    def corrected_timestamp_must_be_timezone_aware(
        cls, value: datetime | None
    ) -> datetime | None:
        if value is not None:
            if value.tzinfo is None or value.utcoffset() is None:
                raise ValueError("corrected_timestamp must include a timezone")
            return value.astimezone(timezone.utc)
        return value


class ExpenseCategoryCreate(BaseModel):
    name: str = Field(min_length=1, max_length=80)

    @field_validator("name")
    @classmethod
    def category_name_must_not_be_blank(cls, value: str) -> str:
        value = value.strip()
        if not value:
            raise ValueError("name must not be blank")
        return value


class ReimbursementRateCreate(BaseModel):
    rate_per_km: Decimal = Field(ge=0, max_digits=12, decimal_places=4)
    currency: str = Field(default="INR", pattern=r"^[A-Z]{3}$")
    effective_from: date
    effective_to: date | None = None

    @field_validator("effective_to")
    @classmethod
    def effective_to_must_not_precede_start(
        cls, value: date | None, info: ValidationInfo
    ) -> date | None:
        start = info.data.get("effective_from")
        if value is not None and start is not None and value < start:
            raise ValueError("effective_to must not precede effective_from")
        return value


class ReimbursementRateResponse(APIModel):
    id: uuid.UUID
    rate_per_km: Decimal
    currency: str
    effective_from: date
    effective_to: date | None


class ClaimItemResponse(APIModel):
    id: uuid.UUID
    expense_id: uuid.UUID | None
    travel_summary_id: uuid.UUID | None
    description: str
    amount: Decimal
    currency: str
    snapshot: dict


class TravelSummaryResponse(APIModel):
    id: uuid.UUID
    travel_date: date
    raw_distance_km: Decimal
    validated_distance_km: Decimal
    approved_distance_km: Decimal | None
    approval_status: str
    approved_by_id: uuid.UUID | None
    approved_at: datetime | None
    rejection_comment: str | None
    rate_per_km: Decimal | None = None
    currency: str | None = None
    amount: Decimal | None = None


class TravelApprovalQueueItem(BaseModel):
    summary: TravelSummaryResponse
    employee_id: uuid.UUID
    employee_name: str


class TravelDecisionRequest(BaseModel):
    decision: Literal["APPROVED", "REJECTED"]
    approved_distance_km: Decimal | None = Field(default=None, ge=0, max_digits=12, decimal_places=3)
    comment: str = Field(default="", max_length=2000)

    @model_validator(mode="after")
    def validate_decision(self) -> "TravelDecisionRequest":
        self.comment = self.comment.strip()
        if self.decision == "APPROVED" and self.approved_distance_km is None:
            raise ValueError("approved_distance_km is required when approving travel")
        if self.decision == "REJECTED" and not self.comment:
            raise ValueError("A rejection comment is required")
        return self
