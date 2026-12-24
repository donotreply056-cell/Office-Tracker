import csv
import io
from datetime import date, datetime, time, timezone
from decimal import Decimal

from fastapi import APIRouter, Depends, HTTPException, Query
from fastapi.responses import StreamingResponse
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.db import get_db
from app.dependencies import get_current_user, require_permission
from app.models import (
    AttendanceEvent,
    AuditLog,
    ClaimStatus,
    Employee,
    Expense,
    MonthlyClaim,
    ReimbursementRate,
    Role,
    TrackingSession,
    User,
)
from app.rbac import has_permission


router = APIRouter(tags=["reports"])


def _scope_user_ids(user: User, db: Session):
    if user.role in {Role.SUPER_ADMIN, Role.HR_ADMIN, Role.ACCOUNTS}:
        return None
    if user.role == Role.MANAGER and user.employee_id is not None:
        return (
            select(User.id)
            .join(Employee, Employee.id == User.employee_id)
            .where(Employee.manager_id == user.employee_id)
        )
    return [user.id]


def _date_range(start_date: date, end_date: date) -> tuple[datetime, datetime]:
    if end_date < start_date:
        raise HTTPException(status_code=422, detail="end_date must not precede start_date")
    if (end_date - start_date).days > 366:
        raise HTTPException(status_code=422, detail="Report date range cannot exceed 366 days")
    return (
        datetime.combine(start_date, time.min, tzinfo=timezone.utc),
        datetime.combine(end_date, time.max, tzinfo=timezone.utc),
    )


def _safe_csv_text(value: str) -> str:
    if value.startswith(("=", "+", "-", "@", "\t", "\r")):
        return "'" + value
    return value


def _export_employee_name(employee: Employee | None, user: User) -> str:
    return _safe_csv_text(employee.full_name if employee else user.username)


@router.get("/reports/attendance")
def attendance_report(
    start_date: date,
    end_date: date,
    user: User = Depends(
        require_permission("reports.attendance")
    ),
    db: Session = Depends(get_db),
) -> dict:
    start, end = _date_range(start_date, end_date)
    statement = select(AttendanceEvent).where(
        AttendanceEvent.device_timestamp >= start,
        AttendanceEvent.device_timestamp <= end,
    )
    scope = _scope_user_ids(user, db)
    if scope is not None:
        statement = statement.where(AttendanceEvent.user_id.in_(scope))
    events = list(db.scalars(statement))
    return {
        "start_date": start_date,
        "end_date": end_date,
        "sign_ins": sum(event.event_type.value == "SIGN_IN" for event in events),
        "sign_outs": sum(event.event_type.value == "SIGN_OUT" for event in events),
        "event_count": len(events),
    }


@router.get("/reports/travel")
def travel_report(
    start_date: date,
    end_date: date,
    user: User = Depends(
        require_permission("reports.travel")
    ),
    db: Session = Depends(get_db),
) -> dict:
    start, end = _date_range(start_date, end_date)
    statement = select(TrackingSession).where(
        TrackingSession.started_at >= start,
        TrackingSession.started_at <= end,
    )
    scope = _scope_user_ids(user, db)
    if scope is not None:
        statement = statement.where(TrackingSession.user_id.in_(scope))
    sessions = list(db.scalars(statement))
    return {
        "start_date": start_date,
        "end_date": end_date,
        "session_count": len(sessions),
        "raw_distance_km": sum(
            (session.raw_distance_km for session in sessions), Decimal("0")
        ),
        "validated_distance_km": sum(
            (session.validated_distance_km for session in sessions), Decimal("0")
        ),
    }


@router.get("/reports/petrol")
def petrol_report(
    start_date: date,
    end_date: date,
    user: User = Depends(
        require_permission("reports.petrol")
    ),
    db: Session = Depends(get_db),
) -> dict:
    start, end = _date_range(start_date, end_date)
    statement = select(TrackingSession).where(
        TrackingSession.started_at >= start,
        TrackingSession.started_at <= end,
    )
    scope = _scope_user_ids(user, db)
    if scope is not None:
        statement = statement.where(TrackingSession.user_id.in_(scope))
    sessions = list(db.scalars(statement))
    rates = list(
        db.scalars(
            select(ReimbursementRate)
            .where(ReimbursementRate.effective_from <= end_date)
            .order_by(ReimbursementRate.effective_from.desc())
        )
    )
    distance = Decimal("0")
    amounts: dict[str, Decimal] = {}
    missing_rate = False
    for session in sessions:
        session_date = (
            session.started_at.replace(tzinfo=timezone.utc)
            if session.started_at.tzinfo is None
            else session.started_at.astimezone(timezone.utc)
        ).date()
        rate = next(
            (
                item
                for item in rates
                if item.effective_from <= session_date
                and (item.effective_to is None or item.effective_to >= session_date)
            ),
            None,
        )
        distance += session.validated_distance_km
        if rate is None:
            missing_rate = True
        else:
            amounts[rate.currency] = amounts.get(rate.currency, Decimal("0")) + (
                session.validated_distance_km * rate.rate_per_km
            )
    currency = next(iter(amounts)) if len(amounts) == 1 and not missing_rate else None
    return {
        "validated_distance_km": distance,
        "currency": currency,
        "estimated_amount": amounts[currency] if currency is not None else None,
        "estimated_amount_by_currency": None if missing_rate else amounts,
        "warning": (
            "One or more effective-dated reimbursement rates are missing"
            if missing_rate
            else "Rates use multiple currencies; totals are shown by currency"
            if len(amounts) > 1
            else "Estimate uses validated GPS distance and is not an approved reimbursement"
        ),
    }


@router.get("/reports/expenses")
def expenses_report(
    start_date: date,
    end_date: date,
    user: User = Depends(require_permission("reports.expenses")),
    db: Session = Depends(get_db),
) -> dict:
    _date_range(start_date, end_date)
    statement = select(Expense).where(
        Expense.spent_on >= start_date,
        Expense.spent_on <= end_date,
    )
    scope = _scope_user_ids(user, db)
    if scope is not None:
        statement = statement.where(Expense.user_id.in_(scope))
    expenses = list(db.scalars(statement))
    totals: dict[str, Decimal] = {}
    for expense in expenses:
        totals[expense.currency] = totals.get(expense.currency, Decimal("0")) + expense.amount
    return {
        "start_date": start_date,
        "end_date": end_date,
        "expense_count": len(expenses),
        "totals_by_currency": totals,
    }


@router.get("/reports/claims")
def claims_report(
    start_date: date,
    end_date: date,
    user: User = Depends(
        require_permission("reports.claims")
    ),
    db: Session = Depends(get_db),
) -> dict:
    start, end = _date_range(start_date, end_date)
    statement = select(MonthlyClaim).where(
        MonthlyClaim.created_at >= start,
        MonthlyClaim.created_at <= end,
    )
    scope = _scope_user_ids(user, db)
    if scope is not None:
        statement = statement.where(MonthlyClaim.user_id.in_(scope))
    claims = list(db.scalars(statement))
    return {
        "claim_count": len(claims),
        "count_by_status": {
            status.value: sum(claim.status == status for claim in claims)
            for status in ClaimStatus
        },
        "totals_by_currency": {
            currency: sum(
                (claim.total_amount for claim in claims if claim.currency == currency),
                Decimal("0"),
            )
            for currency in {claim.currency for claim in claims if claim.currency is not None}
        },
    }


@router.get("/reports/export")
def export_report(
    report: str,
    start_date: date,
    end_date: date,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> StreamingResponse:
    if report not in {"attendance", "travel", "expenses", "claims"}:
        raise HTTPException(status_code=422, detail="Unsupported report")
    permission = f"reports.{report}"
    if not has_permission(user, permission, db):
        raise HTTPException(status_code=403, detail="Report access denied")

    start, end = _date_range(start_date, end_date)
    scope = _scope_user_ids(user, db)
    output = io.StringIO(newline="")
    writer = csv.writer(output)
    if report == "attendance":
        statement = (
            select(AttendanceEvent, User, Employee)
            .join(User, User.id == AttendanceEvent.user_id)
            .outerjoin(Employee, Employee.id == User.employee_id)
            .where(
                AttendanceEvent.device_timestamp >= start,
                AttendanceEvent.device_timestamp <= end,
            )
        )
        if scope is not None:
            statement = statement.where(AttendanceEvent.user_id.in_(scope))
        writer.writerow(
            [
                "event_id",
                "employee_user_id",
                "employee_name",
                "event_type",
                "device_timestamp",
                "received_at",
            ]
        )
        for event, owner, employee in db.execute(
            statement.order_by(AttendanceEvent.device_timestamp)
        ):
            writer.writerow(
                [
                    event.id,
                    event.user_id,
                    _export_employee_name(employee, owner),
                    event.event_type.value,
                    event.device_timestamp.isoformat(),
                    event.received_at.isoformat(),
                ]
            )
    elif report == "travel":
        statement = (
            select(TrackingSession, User, Employee)
            .join(User, User.id == TrackingSession.user_id)
            .outerjoin(Employee, Employee.id == User.employee_id)
            .where(
                TrackingSession.started_at >= start,
                TrackingSession.started_at <= end,
            )
        )
        if scope is not None:
            statement = statement.where(TrackingSession.user_id.in_(scope))
        writer.writerow(
            [
                "session_id",
                "employee_user_id",
                "employee_name",
                "raw_distance_km",
                "validated_distance_km",
            ]
        )
        for session, owner, employee in db.execute(
            statement.order_by(TrackingSession.started_at)
        ):
            writer.writerow(
                [
                    session.id,
                    session.user_id,
                    _export_employee_name(employee, owner),
                    session.raw_distance_km,
                    session.validated_distance_km,
                ]
            )
    elif report == "expenses":
        statement = (
            select(Expense, User, Employee)
            .join(User, User.id == Expense.user_id)
            .outerjoin(Employee, Employee.id == User.employee_id)
            .where(
                Expense.spent_on >= start_date,
                Expense.spent_on <= end_date,
            )
        )
        if scope is not None:
            statement = statement.where(Expense.user_id.in_(scope))
        writer.writerow(
            [
                "expense_id",
                "employee_user_id",
                "employee_name",
                "date",
                "amount",
                "currency",
                "description",
            ]
        )
        for expense, owner, employee in db.execute(
            statement.order_by(Expense.spent_on)
        ):
            writer.writerow(
                [
                    expense.id,
                    expense.user_id,
                    _export_employee_name(employee, owner),
                    expense.spent_on.isoformat(),
                    expense.amount,
                    expense.currency,
                    _safe_csv_text(expense.description),
                ]
            )
    else:
        statement = (
            select(MonthlyClaim, User, Employee)
            .join(User, User.id == MonthlyClaim.user_id)
            .outerjoin(Employee, Employee.id == User.employee_id)
            .where(
                MonthlyClaim.created_at >= start,
                MonthlyClaim.created_at <= end,
            )
        )
        if scope is not None:
            statement = statement.where(MonthlyClaim.user_id.in_(scope))
        writer.writerow(
                [
                    "claim_id",
                    "employee_user_id",
                    "employee_name",
                    "period",
                    "status",
                    "amount",
                    "currency",
                ]
        )
        for claim, owner, employee in db.execute(
            statement.order_by(MonthlyClaim.created_at)
        ):
            writer.writerow(
                [
                    claim.id,
                    claim.user_id,
                    _export_employee_name(employee, owner),
                    f"{claim.claim_year:04d}-{claim.claim_month:02d}",
                    claim.status.value,
                    claim.total_amount,
                    claim.currency,
                ]
            )
    output.seek(0)
    return StreamingResponse(
        iter([output.getvalue()]),
        media_type="text/csv",
        headers={"Content-Disposition": f'attachment; filename="officetrack-{report}.csv"'},
    )


@router.get("/admin/audit-logs")
def audit_logs(
    limit: int = Query(default=100, ge=1, le=500),
    user: User = Depends(require_permission("audit.read")),
    db: Session = Depends(get_db),
) -> list[dict]:
    return [
        {
            "id": str(item.id),
            "actor_id": str(item.actor_id) if item.actor_id else None,
            "action": item.action,
            "resource_type": item.resource_type,
            "resource_id": str(item.resource_id) if item.resource_id else None,
            "occurred_at": item.occurred_at,
        }
        for item in db.scalars(
            select(AuditLog).order_by(AuditLog.occurred_at.desc()).limit(limit)
        )
    ]
