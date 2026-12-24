import csv
from datetime import datetime, timezone
from decimal import Decimal
import io
import uuid

from sqlalchemy import select

from app.models import (
    AccessRole,
    AttendanceEvent,
    AttendanceType,
    Attachment,
    ClaimStatus,
    Employee,
    Expense,
    ExpenseCategory,
    MonthlyClaim,
    Role,
    TrackingSession,
    User,
)
from app.security import hash_password
from conftest import TestSession


def test_csv_exports_include_employee_name_for_each_report(client):
    now = datetime.now(timezone.utc)
    report_date = now.date()
    with TestSession.begin() as db:
        user = db.scalar(select(User).where(User.username == "employee"))
        category = ExpenseCategory(name="Report test")
        db.add(category)
        db.flush()
        attachment_id = uuid.uuid4()
        db.add(
            Attachment(
                id=attachment_id,
                user_id=user.id,
                filename="attendance.jpg",
                content_type="image/jpeg",
                expected_size=1,
                expected_sha256="a" * 64,
                storage_key=str(attachment_id),
                purpose="ATTENDANCE",
                complete=True,
            )
        )
        db.add_all(
            [
                AttendanceEvent(
                    id=uuid.uuid4(),
                    user_id=user.id,
                    event_type=AttendanceType.SIGN_IN,
                    device_timestamp=now,
                    timezone="UTC",
                    latitude=Decimal("12.0"),
                    longitude=Decimal("77.0"),
                    accuracy_m=Decimal("5.0"),
                    attachment_id=attachment_id,
                    payload_hash="b" * 64,
                ),
                TrackingSession(
                    id=uuid.uuid4(),
                    user_id=user.id,
                    started_at=now,
                    raw_distance_km=Decimal("1.0"),
                    validated_distance_km=Decimal("0.9"),
                ),
                Expense(
                    id=uuid.uuid4(),
                    user_id=user.id,
                    category_id=category.id,
                    spent_on=report_date,
                    amount=Decimal("50.00"),
                    currency="INR",
                    description="Stationery",
                    payment_mode="CASH",
                ),
                MonthlyClaim(
                    id=uuid.uuid4(),
                    user_id=user.id,
                    claim_month=report_date.month,
                    claim_year=report_date.year,
                    status=ClaimStatus.DRAFT,
                    total_amount=Decimal("50.00"),
                    currency="INR",
                    idempotency_hash="c" * 64,
                ),
            ]
        )
        user_id = user.id

    admin = client.post(
        "/api/v1/auth/login",
        json={
            "username": "admin",
            "password": "admin-password",
            "device_id": "reports-admin",
        },
    )
    assert admin.status_code == 200
    headers = {"Authorization": f"Bearer {admin.json()['access_token']}"}

    for report in ("attendance", "travel", "expenses", "claims"):
        response = client.get(
            "/api/v1/reports/export",
            headers=headers,
            params={
                "report": report,
                "start_date": report_date.isoformat(),
                "end_date": report_date.isoformat(),
            },
        )
        assert response.status_code == 200
        rows = list(csv.DictReader(io.StringIO(response.text)))
        assert len(rows) == 1
        assert rows[0]["employee_user_id"] == str(user_id)
        assert rows[0]["employee_name"] == "Test Employee"


def test_manager_expense_csv_respects_assigned_employee_scope(client):
    report_date = datetime.now(timezone.utc).date()
    with TestSession.begin() as db:
        employee = db.scalar(select(Employee).where(Employee.employee_code == "EMP-TEST"))
        employee_user = db.scalar(select(User).where(User.username == "employee"))
        manager_employee = Employee(
            employee_code="EMP-MANAGER",
            full_name="Manager Name",
            email="manager@example.test",
        )
        outside_employee = Employee(
            employee_code="EMP-OUTSIDE",
            full_name="Outside Employee",
            email="outside@example.test",
        )
        db.add_all([manager_employee, outside_employee])
        db.flush()
        employee.manager_id = manager_employee.id
        reviewer_role = AccessRole(
            name="Expense report reviewer",
            permissions=["reports.expenses"],
        )
        db.add(reviewer_role)
        db.flush()
        manager = User(
            username="manager",
            password_hash=hash_password("manager-password"),
            role=Role.MANAGER,
            employee_id=manager_employee.id,
            access_role_id=reviewer_role.id,
        )
        outside_user = User(
            username="outside",
            password_hash=hash_password("outside-password"),
            role=Role.EMPLOYEE,
            employee_id=outside_employee.id,
        )
        category = ExpenseCategory(name="Manager scope test")
        db.add_all([manager, outside_user, category])
        db.flush()
        db.add_all(
            [
                Expense(
                    id=uuid.uuid4(),
                    user_id=employee_user.id,
                    category_id=category.id,
                    spent_on=report_date,
                    amount=Decimal("10.00"),
                    currency="INR",
                    description="Managed expense",
                    payment_mode="CASH",
                ),
                Expense(
                    id=uuid.uuid4(),
                    user_id=outside_user.id,
                    category_id=category.id,
                    spent_on=report_date,
                    amount=Decimal("20.00"),
                    currency="INR",
                    description="Outside expense",
                    payment_mode="CASH",
                ),
            ]
        )

    login = client.post(
        "/api/v1/auth/login",
        json={
            "username": "manager",
            "password": "manager-password",
            "device_id": "manager-web",
            "platform": "Web",
        },
    )
    assert login.status_code == 200
    response = client.get(
        "/api/v1/reports/export",
        headers={"Authorization": f"Bearer {login.json()['access_token']}"},
        params={
            "report": "expenses",
            "start_date": report_date.isoformat(),
            "end_date": report_date.isoformat(),
        },
    )
    assert response.status_code == 200
    rows = list(csv.DictReader(io.StringIO(response.text)))
    assert len(rows) == 1
    assert rows[0]["employee_name"] == "Test Employee"
