import hashlib
import json
import uuid
from datetime import date, datetime, timedelta, timezone
from decimal import Decimal, ROUND_HALF_UP
from typing import Literal

from fastapi import APIRouter, Depends, HTTPException, Query, Response, status
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.audit import record_audit
from app.db import get_db
from app.dependencies import get_current_user, require_permission
from app.models import (
    Approval,
    Attachment,
    ClaimItem,
    ClaimStatus,
    DailyTravelSummary,
    Decision,
    Employee,
    Expense,
    ExpenseCategory,
    MonthlyClaim,
    Payment,
    ReimbursementRate,
    Role,
    TrackingSession,
    User,
)
from app.rbac import has_permission
from app.schemas import (
    AdminExpenseResponse,
    AdminPayableClaimResponse,
    AdminPaymentResponse,
    ClaimCreate,
    ClaimDecisionRequest,
    ClaimItemInput,
    ClaimItemResponse,
    ClaimResponse,
    ClaimUpdate,
    ExpenseCategoryResponse,
    ExpenseCategoryCreate,
    ExpenseCreate,
    ExpenseResponse,
    ExpenseUpdate,
    PaymentCreate,
    ReimbursementRateCreate,
    ReimbursementRateResponse,
)


router = APIRouter(tags=["expenses and claims"])


def _validate_attachment(
    attachment_id: uuid.UUID | None, user: User, db: Session
) -> None:
    if attachment_id is None:
        return
    attachment = db.get(Attachment, attachment_id)
    if (
        attachment is None
        or attachment.user_id != user.id
        or not attachment.complete
        or attachment.purpose != "RECEIPT"
    ):
        raise HTTPException(status_code=400, detail="Invalid or incomplete receipt attachment")


def _claim_response(claim: MonthlyClaim, db: Session) -> ClaimResponse:
    rejection = db.scalar(
        select(Approval)
        .where(
            Approval.claim_id == claim.id,
            Approval.decision == Decision.REJECTED,
        )
        .order_by(Approval.decided_at.desc())
        .limit(1)
    )
    return ClaimResponse(
        id=claim.id,
        claim_month=claim.claim_month,
        claim_year=claim.claim_year,
        status=claim.status.value,
        total_amount=claim.total_amount,
        currency=claim.currency,
        submitted_at=claim.submitted_at,
        rejection_comment=rejection.comment if rejection is not None else None,
    )


def _owned_claim(claim_id: uuid.UUID, user: User, db: Session) -> MonthlyClaim:
    claim = db.get(MonthlyClaim, claim_id)
    if claim is None or claim.user_id != user.id:
        raise HTTPException(status_code=404, detail="Claim not found")
    return claim


def _can_view_claim(claim: MonthlyClaim, user: User, db: Session) -> bool:
    if claim.user_id == user.id:
        return True
    if not has_permission(user, "claims.read", db):
        return False
    if user.role in {Role.SUPER_ADMIN, Role.HR_ADMIN, Role.ACCOUNTS}:
        return True
    return user.role == Role.MANAGER and _is_assigned_manager(user, claim, db)


def _claim_items(claim_id: uuid.UUID, db: Session) -> list[ClaimItem]:
    return list(
        db.scalars(select(ClaimItem).where(ClaimItem.claim_id == claim_id).order_by(ClaimItem.id))
    )


def _replace_claim_items(
    claim: MonthlyClaim,
    items: list[ClaimItemInput],
    user: User,
    db: Session,
) -> None:
    prepared_items: list[dict] = []
    seen_expense_ids: set[uuid.UUID] = set()
    seen_travel_ids: set[uuid.UUID] = set()
    for item in items:
        if item.expense_id is None and item.travel_summary_id is None:
            prepared_items.append(
                {
                    "expense_id": None,
                    "travel_summary_id": None,
                    "description": item.description,
                    "amount": item.amount,
                    "currency": item.currency,
                    "snapshot": item.snapshot,
                }
            )
            continue
        if item.travel_summary_id is not None:
            summary_id = item.travel_summary_id
            if summary_id in seen_travel_ids:
                raise HTTPException(
                    status_code=409,
                    detail="Travel summary appears more than once in the claim",
                )
            seen_travel_ids.add(summary_id)
            summary = db.scalar(
                select(DailyTravelSummary)
                .where(DailyTravelSummary.id == summary_id)
                .with_for_update()
            )
            if (
                summary is None
                or summary.user_id != user.id
                or summary.approval_status != "APPROVED"
                or summary.approved_distance_km is None
                or summary.travel_date.month != claim.claim_month
                or summary.travel_date.year != claim.claim_year
            ):
                raise HTTPException(
                    status_code=400,
                    detail="Claim travel summary is unavailable",
                )
            day_start = datetime.combine(
                summary.travel_date,
                datetime.min.time(),
                tzinfo=timezone.utc,
            )
            day_end = day_start + timedelta(days=1)
            open_session = db.scalar(
                select(TrackingSession.id).where(
                    TrackingSession.user_id == user.id,
                    TrackingSession.started_at >= day_start,
                    TrackingSession.started_at < day_end,
                    TrackingSession.closed_at.is_(None),
                )
            )
            if open_session is not None:
                raise HTTPException(
                    status_code=409,
                    detail="Travel summary cannot be claimed while a tracking session is open",
                )
            existing_item = db.scalar(
                select(ClaimItem)
                .join(MonthlyClaim, MonthlyClaim.id == ClaimItem.claim_id)
                .where(
                    ClaimItem.travel_summary_id == summary.id,
                    MonthlyClaim.id != claim.id,
                )
            )
            if existing_item is not None:
                raise HTTPException(
                    status_code=409,
                    detail="Travel summary is already included in a claim",
                )
            rate = db.scalar(
                select(ReimbursementRate)
                .where(
                    ReimbursementRate.effective_from <= summary.travel_date,
                    (ReimbursementRate.effective_to.is_(None))
                    | (ReimbursementRate.effective_to >= summary.travel_date),
                )
                .order_by(ReimbursementRate.effective_from.desc())
                .limit(1)
            )
            if rate is None:
                raise HTTPException(
                    status_code=400,
                    detail="No reimbursement rate applies to this travel date",
                )
            amount = (summary.approved_distance_km * rate.rate_per_km).quantize(
                Decimal("0.01"),
                rounding=ROUND_HALF_UP,
            )
            if amount <= 0:
                raise HTTPException(
                    status_code=400,
                    detail="Approved travel has no reimbursable amount",
                )
            prepared_items.append(
                {
                    "expense_id": None,
                    "travel_summary_id": summary.id,
                    "description": f"Travel reimbursement - {summary.travel_date.isoformat()}",
                    "amount": amount,
                    "currency": rate.currency,
                    "snapshot": {
                        "travel_summary_id": str(summary.id),
                        "travel_date": summary.travel_date.isoformat(),
                        "approved_distance_km": str(summary.approved_distance_km),
                        "rate_id": str(rate.id),
                        "rate_per_km": str(rate.rate_per_km),
                    },
                }
            )
            continue
        if item.expense_id is None:
            raise HTTPException(status_code=422, detail="Claim source is invalid")
        if item.expense_id in seen_expense_ids:
            raise HTTPException(status_code=409, detail="Expense appears more than once in the claim")
        seen_expense_ids.add(item.expense_id)
        expense = db.scalar(
            select(Expense).where(Expense.id == item.expense_id).with_for_update()
        )
        if (
            expense is None
            or expense.user_id != user.id
            or expense.submitted
            or expense.spent_on.month != claim.claim_month
            or expense.spent_on.year != claim.claim_year
        ):
            raise HTTPException(status_code=400, detail="Claim expense is unavailable")
        if expense.approval_status != "APPROVED":
            raise HTTPException(
                status_code=409,
                detail="Claim expenses must be approved before submission",
            )
        existing_item = db.scalar(
            select(ClaimItem)
            .join(MonthlyClaim, MonthlyClaim.id == ClaimItem.claim_id)
            .where(
                ClaimItem.expense_id == expense.id,
                MonthlyClaim.id != claim.id,
            )
        )
        if existing_item is not None:
            raise HTTPException(status_code=409, detail="Expense is already included in a claim")
        category = db.get(ExpenseCategory, expense.category_id)
        prepared_items.append(
            {
                "expense_id": expense.id,
                "travel_summary_id": None,
                "description": category.name if category is not None else item.description,
                "amount": expense.amount,
                "currency": expense.currency,
                "snapshot": {
                    "expense_id": str(expense.id),
                    "category": category.name if category is not None else None,
                    "receipt_attachment_id": (
                        str(expense.attachment_id) if expense.attachment_id else None
                    ),
                    "description": expense.description,
                    "spent_on": expense.spent_on.isoformat(),
                },
            }
        )
    currencies = {item["currency"] for item in prepared_items}
    if len(currencies) > 1:
        raise HTTPException(status_code=400, detail="A claim cannot mix currencies")
    total_amount = sum((item["amount"] for item in prepared_items), Decimal("0"))
    if total_amount > Decimal("9999999999.99"):
        raise HTTPException(status_code=400, detail="Claim total exceeds the supported amount")
    for existing in _claim_items(claim.id, db):
        db.delete(existing)
    db.flush()
    for item in prepared_items:
        db.add(ClaimItem(claim_id=claim.id, **item))
    db.flush()
    claim.currency = next(iter(currencies), None)
    claim.total_amount = total_amount


def _is_assigned_manager(user: User, claim: MonthlyClaim, db: Session) -> bool:
    if user.employee_id is None:
        return False
    owner = db.get(User, claim.user_id)
    if owner is None or owner.employee_id is None:
        return False
    employee = db.get(Employee, owner.employee_id)
    return employee is not None and employee.manager_id == user.employee_id


@router.get("/expenses/categories", response_model=list[ExpenseCategoryResponse])
def expense_categories(
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> list[ExpenseCategoryResponse]:
    return [
        ExpenseCategoryResponse(id=category.id, name=category.name)
        for category in db.scalars(
            select(ExpenseCategory)
            .where(ExpenseCategory.active.is_(True))
            .order_by(ExpenseCategory.name)
        )
    ]


@router.post("/admin/expenses/categories", response_model=ExpenseCategoryResponse, status_code=201)
def create_expense_category(
    body: ExpenseCategoryCreate,
    user: User = Depends(require_permission("categories.manage")),
    db: Session = Depends(get_db),
) -> ExpenseCategoryResponse:
    category = ExpenseCategory(name=body.name.strip())
    if db.scalar(select(ExpenseCategory.id).where(ExpenseCategory.name == category.name)):
        raise HTTPException(status_code=409, detail="Expense category already exists")
    db.add(category)
    db.flush()
    record_audit(db, user.id, "expense_category.create", "expense_category")
    db.commit()
    db.refresh(category)
    return ExpenseCategoryResponse(id=category.id, name=category.name)


@router.get(
    "/admin/reimbursement-rates",
    response_model=list[ReimbursementRateResponse],
)
def list_reimbursement_rates(
    user: User = Depends(require_permission("rates.read")),
    db: Session = Depends(get_db),
) -> list[ReimbursementRateResponse]:
    return [
        ReimbursementRateResponse.model_validate(rate)
        for rate in db.scalars(
            select(ReimbursementRate).order_by(
                ReimbursementRate.effective_from.desc()
            )
        )
    ]


@router.post(
    "/admin/reimbursement-rates",
    response_model=ReimbursementRateResponse,
    status_code=status.HTTP_201_CREATED,
)
def create_reimbursement_rate(
    body: ReimbursementRateCreate,
    user: User = Depends(require_permission("rates.manage")),
    db: Session = Depends(get_db),
) -> ReimbursementRateResponse:
    effective_to = body.effective_to or date.max
    overlaps = db.scalar(
        select(ReimbursementRate.id).where(
            ReimbursementRate.currency == body.currency,
            ReimbursementRate.effective_from <= effective_to,
            (ReimbursementRate.effective_to.is_(None))
            | (ReimbursementRate.effective_to >= body.effective_from),
        )
    )
    if overlaps is not None:
        raise HTTPException(status_code=409, detail="Rate period overlaps an existing policy")
    rate = ReimbursementRate(**body.model_dump())
    db.add(rate)
    db.flush()
    record_audit(db, user.id, "reimbursement_rate.create", "reimbursement_rate", rate.id)
    db.commit()
    db.refresh(rate)
    return ReimbursementRateResponse.model_validate(rate)


@router.post("/expenses", response_model=ExpenseResponse, status_code=status.HTTP_201_CREATED)
def create_expense(
    body: ExpenseCreate,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> ExpenseResponse:
    db.scalar(select(User).where(User.id == user.id).with_for_update())
    existing = db.get(Expense, body.id)
    if existing is not None:
        if (
            existing.user_id != user.id
            or existing.spent_on != body.spent_on
            or existing.category_id != body.category_id
            or existing.amount != body.amount
            or existing.currency != body.currency
            or existing.description != body.description
            or existing.payment_mode != body.payment_mode
            or existing.attachment_id != body.attachment_id
        ):
            raise HTTPException(status_code=409, detail="Expense ID conflict")
        return ExpenseResponse.model_validate(existing)
    category = db.get(ExpenseCategory, body.category_id)
    if category is None or not category.active:
        raise HTTPException(status_code=400, detail="Expense category is unavailable")
    _validate_attachment(body.attachment_id, user, db)
    expense = Expense(id=body.id, user_id=user.id, **body.model_dump(exclude={"id"}))
    db.add(expense)
    record_audit(db, user.id, "expense.create", "expense", expense.id)
    db.commit()
    db.refresh(expense)
    return ExpenseResponse.model_validate(expense)


@router.put("/expenses/{expense_id}", response_model=ExpenseResponse)
def update_expense(
    expense_id: uuid.UUID,
    body: ExpenseUpdate,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> ExpenseResponse:
    expense = db.scalar(
        select(Expense).where(Expense.id == expense_id).with_for_update()
    )
    if expense is None or expense.user_id != user.id:
        raise HTTPException(status_code=404, detail="Expense not found")
    if expense.submitted:
        raise HTTPException(status_code=409, detail="Submitted expenses cannot be edited")
    category = db.get(ExpenseCategory, body.category_id)
    if category is None or not category.active:
        raise HTTPException(status_code=400, detail="Expense category is unavailable")
    _validate_attachment(body.attachment_id, user, db)
    updates = body.model_dump()
    changed = any(getattr(expense, key) != value for key, value in updates.items())
    for key, value in updates.items():
        setattr(expense, key, value)
    if changed:
        expense.approval_status = "PENDING"
        expense.approved_by_id = None
        expense.approved_at = None
        expense.rejection_comment = None
    record_audit(db, user.id, "expense.update", "expense", expense.id)
    db.commit()
    db.refresh(expense)
    return ExpenseResponse.model_validate(expense)


@router.get("/expenses/my-expenses", response_model=list[ExpenseResponse])
def my_expenses(
    limit: int = Query(default=100, ge=1, le=500),
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> list[ExpenseResponse]:
    return [
        ExpenseResponse.model_validate(expense)
        for expense in db.scalars(
            select(Expense)
            .where(Expense.user_id == user.id)
            .order_by(Expense.spent_on.desc())
            .limit(limit)
        )
    ]


@router.delete(
    "/expenses/{expense_id}",
    status_code=status.HTTP_204_NO_CONTENT,
)
def delete_expense(
    expense_id: uuid.UUID,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> Response:
    expense = db.scalar(
        select(Expense)
        .where(Expense.id == expense_id, Expense.user_id == user.id)
        .with_for_update()
    )
    if expense is None:
        return Response(status_code=status.HTTP_204_NO_CONTENT)
    if expense.submitted:
        raise HTTPException(status_code=409, detail="Submitted expenses cannot be deleted")
    if db.scalar(select(ClaimItem.id).where(ClaimItem.expense_id == expense.id)):
        raise HTTPException(status_code=409, detail="Claimed expenses cannot be deleted")
    record_audit(db, user.id, "expense.delete", "expense", expense.id)
    db.delete(expense)
    db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.get("/admin/expenses", response_model=list[AdminExpenseResponse])
def admin_expenses(
    employee_id: uuid.UUID | None = None,
    approval_status: Literal["PENDING", "APPROVED", "REJECTED"] | None = None,
    start_date: date | None = None,
    end_date: date | None = None,
    limit: int = Query(default=100, ge=1, le=500),
    user: User = Depends(require_permission("expenses.read")),
    db: Session = Depends(get_db),
) -> list[AdminExpenseResponse]:
    if start_date is not None and end_date is not None and end_date < start_date:
        raise HTTPException(status_code=422, detail="end_date must not precede start_date")
    statement = (
        select(Expense, User, Employee, ExpenseCategory)
        .join(User, User.id == Expense.user_id)
        .outerjoin(Employee, Employee.id == User.employee_id)
        .join(ExpenseCategory, ExpenseCategory.id == Expense.category_id)
    )
    if employee_id is not None:
        statement = statement.where(User.employee_id == employee_id)
    if approval_status is not None:
        statement = statement.where(Expense.approval_status == approval_status)
    if start_date is not None:
        statement = statement.where(Expense.spent_on >= start_date)
    if end_date is not None:
        statement = statement.where(Expense.spent_on <= end_date)
    return [
        AdminExpenseResponse(
            **ExpenseResponse.model_validate(expense).model_dump(),
            user_id=owner.id,
            employee_id=owner.employee_id,
            employee_code=employee.employee_code if employee else None,
            employee_name=employee.full_name if employee else owner.username,
            category_name=category.name,
        )
        for expense, owner, employee, category in db.execute(
            statement.order_by(Expense.spent_on.desc(), Expense.id).limit(limit)
        )
    ]


@router.post(
    "/admin/expenses/{expense_id}/decision",
    response_model=AdminExpenseResponse,
)
def decide_expense(
    expense_id: uuid.UUID,
    body: ClaimDecisionRequest,
    user: User = Depends(require_permission("expenses.approve")),
    db: Session = Depends(get_db),
) -> AdminExpenseResponse:
    if user.role not in {Role.SUPER_ADMIN, Role.ACCOUNTS}:
        raise HTTPException(status_code=403, detail="Accounts role required")
    if body.decision == "REJECTED" and not body.comment.strip():
        raise HTTPException(status_code=422, detail="Rejection requires a comment")
    expense = db.scalar(
        select(Expense).where(Expense.id == expense_id).with_for_update()
    )
    if expense is None:
        raise HTTPException(status_code=404, detail="Expense not found")
    if expense.submitted:
        raise HTTPException(
            status_code=409,
            detail="An expense already included in a claim cannot be reviewed",
        )
    if expense.approval_status != "PENDING":
        raise HTTPException(status_code=409, detail="Expense is not awaiting review")

    expense.approval_status = body.decision
    expense.approved_by_id = user.id
    expense.approved_at = datetime.now(timezone.utc)
    expense.rejection_comment = (
        body.comment.strip() if body.decision == "REJECTED" else None
    )
    record_audit(
        db,
        user.id,
        f"expense.{body.decision.lower()}",
        "expense",
        expense.id,
        {"decision": body.decision},
    )
    db.commit()
    db.refresh(expense)
    owner = db.get(User, expense.user_id)
    if owner is None:
        raise HTTPException(status_code=404, detail="Expense owner not found")
    employee = db.get(Employee, owner.employee_id) if owner.employee_id else None
    category = db.get(ExpenseCategory, expense.category_id)
    if category is None:
        raise HTTPException(status_code=404, detail="Expense category not found")
    return AdminExpenseResponse(
        **ExpenseResponse.model_validate(expense).model_dump(),
        user_id=owner.id,
        employee_id=owner.employee_id,
        employee_code=employee.employee_code if employee else None,
        employee_name=employee.full_name if employee else owner.username,
        category_name=category.name,
    )


@router.post("/claims", response_model=ClaimResponse, status_code=status.HTTP_201_CREATED)
def create_claim(
    body: ClaimCreate,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> ClaimResponse:
    db.scalar(select(User).where(User.id == user.id).with_for_update())
    idempotency_hash = hashlib.sha256(
        json.dumps(body.model_dump(mode="json"), sort_keys=True, separators=(",", ":")).encode(
            "utf-8"
        )
    ).hexdigest()
    existing = db.get(MonthlyClaim, body.id)
    if existing is not None:
        if (
            existing.user_id != user.id
            or existing.claim_month != body.claim_month
            or existing.claim_year != body.claim_year
            or existing.idempotency_hash != idempotency_hash
        ):
            raise HTTPException(status_code=409, detail="Claim ID conflict")
        return _claim_response(existing, db)
    duplicate_period = db.scalar(
        select(MonthlyClaim).where(
            MonthlyClaim.user_id == user.id,
            MonthlyClaim.claim_month == body.claim_month,
            MonthlyClaim.claim_year == body.claim_year,
        )
    )
    if duplicate_period is not None:
        raise HTTPException(status_code=409, detail="Monthly claim already exists")
    claim = MonthlyClaim(
        id=body.id,
        user_id=user.id,
        claim_month=body.claim_month,
        claim_year=body.claim_year,
        status=ClaimStatus.DRAFT,
        total_amount=Decimal("0"),
        idempotency_hash=idempotency_hash,
    )
    db.add(claim)
    db.flush()
    _replace_claim_items(claim, body.items, user, db)
    record_audit(db, user.id, "claim.create", "claim", claim.id)
    db.commit()
    db.refresh(claim)
    return _claim_response(claim, db)


@router.put("/claims/{claim_id}", response_model=ClaimResponse)
def update_claim(
    claim_id: uuid.UUID,
    body: ClaimUpdate,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> ClaimResponse:
    claim = db.scalar(
        select(MonthlyClaim)
        .where(MonthlyClaim.id == claim_id, MonthlyClaim.user_id == user.id)
        .with_for_update()
    )
    if claim is None:
        raise HTTPException(status_code=404, detail="Claim not found")
    if claim.status not in {
        ClaimStatus.DRAFT,
        ClaimStatus.MANAGER_REJECTED,
        ClaimStatus.ACCOUNTS_REJECTED,
    }:
        raise HTTPException(status_code=409, detail="Submitted claims cannot be edited")
    for existing in _claim_items(claim.id, db):
        if existing.expense_id is not None:
            expense = db.get(Expense, existing.expense_id)
            if expense is not None:
                expense.submitted = False
    _replace_claim_items(claim, body.items, user, db)
    claim.status = ClaimStatus.DRAFT
    claim.submitted_at = None
    record_audit(db, user.id, "claim.update", "claim", claim.id)
    db.commit()
    db.refresh(claim)
    return _claim_response(claim, db)


@router.get("/claims/my-claims", response_model=list[ClaimResponse])
def my_claims(
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> list[ClaimResponse]:
    return [
        _claim_response(claim, db)
        for claim in db.scalars(
            select(MonthlyClaim)
            .where(MonthlyClaim.user_id == user.id)
            .order_by(MonthlyClaim.claim_year.desc(), MonthlyClaim.claim_month.desc())
        )
    ]


@router.get("/claims/{claim_id}", response_model=ClaimResponse)
def claim_detail(
    claim_id: uuid.UUID,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> ClaimResponse:
    claim = db.get(MonthlyClaim, claim_id)
    if claim is None or not _can_view_claim(claim, user, db):
        raise HTTPException(status_code=404, detail="Claim not found")
    return _claim_response(claim, db)


@router.get("/claims/{claim_id}/items", response_model=list[ClaimItemResponse])
def claim_items(
    claim_id: uuid.UUID,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> list[ClaimItemResponse]:
    claim = db.get(MonthlyClaim, claim_id)
    if claim is None or not _can_view_claim(claim, user, db):
        raise HTTPException(status_code=404, detail="Claim not found")
    return [
        ClaimItemResponse.model_validate(item)
        for item in _claim_items(claim.id, db)
    ]


@router.post("/claims/{claim_id}/submit", response_model=ClaimResponse)
def submit_claim(
    claim_id: uuid.UUID,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> ClaimResponse:
    claim = db.scalar(
        select(MonthlyClaim)
        .where(MonthlyClaim.id == claim_id, MonthlyClaim.user_id == user.id)
        .with_for_update()
    )
    if claim is None:
        raise HTTPException(status_code=404, detail="Claim not found")
    if claim.status not in {
        ClaimStatus.DRAFT,
        ClaimStatus.MANAGER_REJECTED,
        ClaimStatus.ACCOUNTS_REJECTED,
    }:
        if claim.submitted_at is not None:
            return _claim_response(claim, db)
        raise HTTPException(status_code=409, detail="Claim is not eligible for submission")
    items = _claim_items(claim.id, db)
    if not items:
        raise HTTPException(status_code=400, detail="A claim requires at least one item")
    for item in items:
        if item.expense_id is None:
            if item.travel_summary_id is not None:
                summary = db.scalar(
                    select(DailyTravelSummary)
                    .where(DailyTravelSummary.id == item.travel_summary_id)
                    .with_for_update()
                )
                if (
                    summary is None
                    or summary.user_id != user.id
                    or summary.approval_status != "APPROVED"
                    or summary.approved_distance_km is None
                    or summary.travel_date.month != claim.claim_month
                    or summary.travel_date.year != claim.claim_year
                ):
                    raise HTTPException(
                        status_code=409,
                        detail="Claim travel summary is unavailable",
                    )
            continue
        expense = db.scalar(
            select(Expense).where(Expense.id == item.expense_id).with_for_update()
        )
        if expense is None or expense.user_id != user.id:
            raise HTTPException(status_code=409, detail="Claim expense is unavailable")
        if expense.approval_status != "APPROVED":
            raise HTTPException(
                status_code=409,
                detail="Only approved expenses can be included in a claim",
            )
        if (
            expense.spent_on.month != claim.claim_month
            or expense.spent_on.year != claim.claim_year
        ):
            raise HTTPException(status_code=409, detail="Claim expense is outside the claim period")
        if expense.submitted:
            existing_claim_item = db.scalar(
                select(ClaimItem).where(
                    ClaimItem.expense_id == expense.id,
                    ClaimItem.claim_id == claim.id,
                )
            )
            if existing_claim_item is None:
                raise HTTPException(status_code=409, detail="Expense is already claimed")
        category = db.get(ExpenseCategory, expense.category_id)
        item.description = category.name if category is not None else item.description
        item.amount = expense.amount
        item.currency = expense.currency
        item.snapshot = {
            "expense_id": str(expense.id),
            "category": category.name if category is not None else None,
            "receipt_attachment_id": (
                str(expense.attachment_id) if expense.attachment_id else None
            ),
            "description": expense.description,
            "spent_on": expense.spent_on.isoformat(),
        }
        expense.submitted = True
    currencies = {item.currency for item in items}
    if len(currencies) != 1:
        raise HTTPException(status_code=400, detail="A claim cannot mix currencies")
    claim.currency = next(iter(currencies))
    claim.total_amount = sum((item.amount for item in items), Decimal("0"))
    if claim.total_amount > Decimal("9999999999.99"):
        raise HTTPException(status_code=400, detail="Claim total exceeds the supported amount")
    claim.status = ClaimStatus.SUBMITTED
    claim.submitted_at = datetime.now(timezone.utc)
    record_audit(db, user.id, "claim.submit", "claim", claim.id)
    db.commit()
    db.refresh(claim)
    return _claim_response(claim, db)


def _decide_claim(
    claim_id: uuid.UUID,
    stage: str,
    body: ClaimDecisionRequest,
    user: User,
    db: Session,
) -> ClaimResponse:
    claim = db.scalar(
        select(MonthlyClaim).where(MonthlyClaim.id == claim_id).with_for_update()
    )
    if claim is None:
        raise HTTPException(status_code=404, detail="Claim not found")
    if body.decision == "REJECTED" and not body.comment.strip():
        raise HTTPException(status_code=422, detail="Rejection requires a comment")
    if stage == "manager":
        if not has_permission(user, "claims.manager_review", db) or (
            user.role == Role.MANAGER and not _is_assigned_manager(user, claim, db)
        ):
            raise HTTPException(status_code=403, detail="Claim is outside assigned team")
        if claim.status != ClaimStatus.SUBMITTED:
            raise HTTPException(status_code=409, detail="Claim is not awaiting manager review")
        claim.status = (
            ClaimStatus.MANAGER_APPROVED
            if body.decision == "APPROVED"
            else ClaimStatus.MANAGER_REJECTED
        )
    else:
        if not has_permission(user, "claims.accounts_review", db):
            raise HTTPException(status_code=403, detail="Accounts role required")
        if claim.status != ClaimStatus.MANAGER_APPROVED:
            raise HTTPException(status_code=409, detail="Claim is not awaiting accounts review")
        claim.status = (
            ClaimStatus.APPROVED
            if body.decision == "APPROVED"
            else ClaimStatus.ACCOUNTS_REJECTED
        )
    db.add(
        Approval(
            claim_id=claim.id,
            reviewer_id=user.id,
            stage=stage,
            decision=Decision(body.decision),
            comment=body.comment.strip(),
        )
    )
    record_audit(
        db,
        user.id,
        f"claim.{stage}_decision",
        "claim",
        claim.id,
        {"decision": body.decision},
    )
    db.commit()
    db.refresh(claim)
    return _claim_response(claim, db)


@router.post("/claims/{claim_id}/manager-decision", response_model=ClaimResponse)
def manager_decision(
    claim_id: uuid.UUID,
    body: ClaimDecisionRequest,
    user: User = Depends(require_permission("claims.manager_review")),
    db: Session = Depends(get_db),
) -> ClaimResponse:
    return _decide_claim(claim_id, "manager", body, user, db)


@router.get("/approvals/manager-queue")
def manager_approval_queue(
    user: User = Depends(require_permission("claims.manager_review")),
    db: Session = Depends(get_db),
) -> list[dict]:
    if user.role == Role.MANAGER and user.employee_id is None:
        return []
    statement = (
        select(MonthlyClaim, Employee)
        .join(User, User.id == MonthlyClaim.user_id)
        .join(Employee, Employee.id == User.employee_id)
        .where(MonthlyClaim.status == ClaimStatus.SUBMITTED)
        .order_by(MonthlyClaim.submitted_at)
    )
    if user.role == Role.MANAGER:
        statement = statement.where(Employee.manager_id == user.employee_id)
    return [
        {
            "claim": _claim_response(claim, db).model_dump(mode="json"),
            "employee_id": str(employee.id),
            "employee_name": employee.full_name,
        }
        for claim, employee in db.execute(statement)
    ]


@router.post("/claims/{claim_id}/accounts-decision", response_model=ClaimResponse)
def accounts_decision(
    claim_id: uuid.UUID,
    body: ClaimDecisionRequest,
    user: User = Depends(require_permission("claims.accounts_review")),
    db: Session = Depends(get_db),
) -> ClaimResponse:
    return _decide_claim(claim_id, "accounts", body, user, db)


@router.get("/approvals/accounts-queue")
def accounts_approval_queue(
    user: User = Depends(require_permission("claims.accounts_review")),
    db: Session = Depends(get_db),
) -> list[dict]:
    statement = (
        select(MonthlyClaim, Employee)
        .join(User, User.id == MonthlyClaim.user_id)
        .join(Employee, Employee.id == User.employee_id)
        .where(MonthlyClaim.status == ClaimStatus.MANAGER_APPROVED)
        .order_by(MonthlyClaim.submitted_at)
    )
    return [
        {
            "claim": _claim_response(claim, db).model_dump(mode="json"),
            "employee_id": str(employee.id),
            "employee_name": employee.full_name,
        }
        for claim, employee in db.execute(statement)
    ]


@router.post("/claims/{claim_id}/payment", status_code=status.HTTP_201_CREATED)
def record_payment(
    claim_id: uuid.UUID,
    body: PaymentCreate,
    user: User = Depends(require_permission("payments.manage")),
    db: Session = Depends(get_db),
) -> dict:
    claim = db.scalar(
        select(MonthlyClaim).where(MonthlyClaim.id == claim_id).with_for_update()
    )
    if claim is None:
        raise HTTPException(status_code=404, detail="Claim not found")
    if claim.status != ClaimStatus.APPROVED:
        raise HTTPException(status_code=409, detail="Only approved claims can be paid")
    if body.amount != claim.total_amount:
        raise HTTPException(status_code=400, detail="Payment must match the approved claim amount")
    payment = Payment(
        claim_id=claim.id,
        paid_by_id=user.id,
        amount=body.amount,
        currency=claim.currency,
        paid_on=body.paid_on,
        reference=body.reference,
    )
    claim.status = ClaimStatus.PAID
    db.add(payment)
    record_audit(db, user.id, "claim.payment", "claim", claim.id)
    db.commit()
    db.refresh(payment)
    return {
        "id": str(payment.id),
        "claim_id": str(payment.claim_id),
        "amount": payment.amount,
        "currency": payment.currency,
        "paid_on": payment.paid_on,
        "reference": payment.reference,
    }


@router.get("/payments/queue", response_model=list[AdminPayableClaimResponse])
def payment_queue(
    limit: int = Query(default=100, ge=1, le=500),
    user: User = Depends(require_permission("payments.view")),
    db: Session = Depends(get_db),
) -> list[AdminPayableClaimResponse]:
    statement = (
        select(MonthlyClaim, User, Employee)
        .join(User, User.id == MonthlyClaim.user_id)
        .outerjoin(Employee, Employee.id == User.employee_id)
        .where(MonthlyClaim.status == ClaimStatus.APPROVED)
        .order_by(MonthlyClaim.submitted_at)
        .limit(limit)
    )
    return [
        AdminPayableClaimResponse(
            **_claim_response(claim, db).model_dump(),
            user_id=owner.id,
            employee_id=owner.employee_id,
            employee_code=employee.employee_code if employee else None,
            employee_name=employee.full_name if employee else owner.username,
        )
        for claim, owner, employee in db.execute(statement)
    ]


@router.get("/admin/payments", response_model=list[AdminPaymentResponse])
def admin_payments(
    start_date: date | None = None,
    end_date: date | None = None,
    limit: int = Query(default=100, ge=1, le=500),
    user: User = Depends(require_permission("payments.view")),
    db: Session = Depends(get_db),
) -> list[AdminPaymentResponse]:
    if start_date is not None and end_date is not None and end_date < start_date:
        raise HTTPException(status_code=422, detail="end_date must not precede start_date")
    statement = (
        select(Payment, MonthlyClaim, User, Employee)
        .join(MonthlyClaim, MonthlyClaim.id == Payment.claim_id)
        .join(User, User.id == MonthlyClaim.user_id)
        .outerjoin(Employee, Employee.id == User.employee_id)
    )
    if start_date is not None:
        statement = statement.where(Payment.paid_on >= start_date)
    if end_date is not None:
        statement = statement.where(Payment.paid_on <= end_date)
    return [
        AdminPaymentResponse(
            id=payment.id,
            claim_id=claim.id,
            user_id=owner.id,
            employee_id=owner.employee_id,
            employee_code=employee.employee_code if employee else None,
            employee_name=employee.full_name if employee else owner.username,
            amount=payment.amount,
            currency=payment.currency,
            paid_on=payment.paid_on,
            reference=payment.reference,
            paid_by_id=payment.paid_by_id,
        )
        for payment, claim, owner, employee in db.execute(
            statement.order_by(Payment.paid_on.desc(), Payment.id).limit(limit)
        )
    ]


@router.get("/claims/{claim_id}/payments")
def claim_payments(
    claim_id: uuid.UUID,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> list[dict]:
    claim = db.get(MonthlyClaim, claim_id)
    if claim is None:
        raise HTTPException(status_code=404, detail="Claim not found")
    if claim.user_id != user.id and not has_permission(user, "payments.view", db):
        raise HTTPException(status_code=404, detail="Claim not found")
    if not _can_view_claim(claim, user, db):
        raise HTTPException(status_code=404, detail="Claim not found")
    return [
        {
            "id": str(payment.id),
            "amount": payment.amount,
            "currency": payment.currency,
            "paid_on": payment.paid_on,
            "reference": payment.reference,
        }
        for payment in db.scalars(select(Payment).where(Payment.claim_id == claim.id))
    ]
