import math
import uuid
from datetime import date, datetime, time, timedelta, timezone
from decimal import Decimal, ROUND_HALF_UP

from fastapi import APIRouter, Depends, HTTPException, Query, status
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.audit import record_audit
from app.db import get_db
from app.dependencies import get_current_user, require_permission
from app.models import (
    AttendanceEvent,
    AttendanceType,
    ClaimItem,
    Device,
    DailyTravelSummary,
    Employee,
    GPSLocation,
    ReimbursementRate,
    Role,
    TrackingSession,
    User,
)
from app.schemas import (
    GPSBatchRequest,
    GPSBatchResponse,
    GPSRecordResult,
    TravelApprovalQueueItem,
    TravelDecisionRequest,
    TravelSummaryResponse,
    TrackingSessionCloseRequest,
    TrackingSessionCreate,
)


router = APIRouter(tags=["tracking"])
MAX_SPEED_MPS = 33.3
MAX_ACCURACY_METERS = Decimal("100")
MIN_MOVEMENT_METERS = 5.0


def _duty_events_for_session(
    user_id: uuid.UUID, started_at: datetime, db: Session
) -> tuple[AttendanceEvent | None, AttendanceEvent | None]:
    preceding_event = db.scalar(
        select(AttendanceEvent)
        .where(
            AttendanceEvent.user_id == user_id,
            AttendanceEvent.device_timestamp <= started_at,
        )
        .order_by(AttendanceEvent.device_timestamp.desc(), AttendanceEvent.received_at.desc())
        .limit(1)
    )
    sign_out = db.scalar(
        select(AttendanceEvent)
        .where(
            AttendanceEvent.user_id == user_id,
            AttendanceEvent.event_type == AttendanceType.SIGN_OUT,
            AttendanceEvent.device_timestamp >= started_at,
        )
        .order_by(AttendanceEvent.device_timestamp, AttendanceEvent.received_at)
        .limit(1)
    )
    return preceding_event, sign_out


def _distance_km(first: GPSLocation, second: GPSLocation) -> float:
    lat1, lat2 = math.radians(float(first.latitude)), math.radians(float(second.latitude))
    delta_lat = lat2 - lat1
    delta_lon = math.radians(float(second.longitude) - float(first.longitude))
    haversine = (
        math.sin(delta_lat / 2) ** 2
        + math.cos(lat1) * math.cos(lat2) * math.sin(delta_lon / 2) ** 2
    )
    return 6371.0088 * 2 * math.asin(math.sqrt(min(1.0, haversine)))


def _utc(value: datetime) -> datetime:
    return value.replace(tzinfo=timezone.utc) if value.tzinfo is None else value.astimezone(timezone.utc)


def _recalculate_session_distance(session: TrackingSession, db: Session) -> None:
    points = list(
        db.scalars(
            select(GPSLocation)
            .where(GPSLocation.session_id == session.id)
            .order_by(GPSLocation.sequence_number)
        )
    )
    raw_distance_km = 0.0
    validated_distance_km = 0.0
    previous_raw = None
    previous_valid = None
    now = datetime.now(timezone.utc)
    session_started = _utc(session.started_at)
    session_ended = _utc(session.ended_at) if session.ended_at is not None else None
    for point in points:
        if previous_raw is not None:
            raw_distance_km += _distance_km(previous_raw, point)
        recorded_at = _utc(point.recorded_at)
        reason = None
        if (
            recorded_at < session_started
            or recorded_at > now + timedelta(minutes=5)
            or (session_ended is not None and recorded_at > session_ended)
        ):
            reason = "invalid_timestamp"
        elif point.accuracy_m > MAX_ACCURACY_METERS:
            reason = "poor_accuracy"
        elif point.speed_mps is not None and float(point.speed_mps) > MAX_SPEED_MPS:
            reason = "impossible_speed"
        elif previous_valid is not None:
            previous_recorded_at = _utc(previous_valid.recorded_at)
            elapsed = (recorded_at - previous_recorded_at).total_seconds()
            segment_km = _distance_km(previous_valid, point)
            if elapsed <= 0:
                reason = "invalid_timestamp"
            elif segment_km * 1000 / elapsed > MAX_SPEED_MPS:
                reason = "impossible_speed"
            elif segment_km * 1000 < MIN_MOVEMENT_METERS:
                reason = "stationary_drift"
            else:
                validated_distance_km += segment_km
        point.excluded_reason = reason
        if reason is None:
            previous_valid = point
        previous_raw = point

    session.raw_distance_km = Decimal(str(raw_distance_km)).quantize(Decimal("0.001"))
    session.validated_distance_km = Decimal(str(validated_distance_km)).quantize(
        Decimal("0.001")
    )
    session.updated_at = now


def _can_view_session(session: TrackingSession, user: User, db: Session) -> bool:
    if user.role in {Role.SUPER_ADMIN, Role.HR_ADMIN}:
        return True
    if user.role == Role.EMPLOYEE:
        return session.user_id == user.id
    owner = db.get(User, session.user_id)
    if user.role == Role.MANAGER and owner is not None and owner.employee_id is not None:
        employee = db.get(Employee, owner.employee_id)
        return employee is not None and employee.manager_id == user.employee_id
    return False


def _refresh_daily_travel_summary(
    session: TrackingSession,
    actor_id: uuid.UUID,
    db: Session,
) -> None:
    if session.closed_at is None:
        return
    travel_date = _utc(session.started_at).date()
    day_start = datetime.combine(travel_date, time.min, tzinfo=timezone.utc)
    day_end = day_start + timedelta(days=1)
    sessions = list(
        db.scalars(
            select(TrackingSession).where(
                TrackingSession.user_id == session.user_id,
                TrackingSession.started_at >= day_start,
                TrackingSession.started_at < day_end,
                TrackingSession.closed_at.is_not(None),
            )
        )
    )
    if not sessions:
        return
    raw_distance = sum((row.raw_distance_km for row in sessions), Decimal("0")).quantize(
        Decimal("0.001")
    )
    validated_distance = sum(
        (row.validated_distance_km for row in sessions),
        Decimal("0"),
    ).quantize(Decimal("0.001"))
    summary = db.scalar(
        select(DailyTravelSummary)
        .where(
            DailyTravelSummary.user_id == session.user_id,
            DailyTravelSummary.travel_date == travel_date,
        )
        .with_for_update()
    )
    if summary is None:
        db.add(
            DailyTravelSummary(
                user_id=session.user_id,
                travel_date=travel_date,
                raw_distance_km=raw_distance,
                validated_distance_km=validated_distance,
            )
        )
        return
    if (
        summary.raw_distance_km == raw_distance
        and summary.validated_distance_km == validated_distance
    ):
        return
    claimed = db.scalar(
        select(ClaimItem.id).where(ClaimItem.travel_summary_id == summary.id)
    )
    if claimed is not None:
        raise HTTPException(
            status_code=409,
            detail="Claimed travel summary cannot be recalculated",
        )
    summary.raw_distance_km = raw_distance
    summary.validated_distance_km = validated_distance
    summary.approved_distance_km = None
    summary.approval_status = "PENDING"
    summary.approved_by_id = None
    summary.approved_at = None
    summary.rejection_comment = None
    record_audit(
        db,
        actor_id,
        "travel.summary.recalculated",
        "daily_travel_summary",
        summary.id,
        {
            "raw_distance_km": str(raw_distance),
            "validated_distance_km": str(validated_distance),
        },
    )


def _travel_summary_response(
    summary: DailyTravelSummary,
    rate: ReimbursementRate | None = None,
) -> TravelSummaryResponse:
    amount = None
    if rate is not None and summary.approved_distance_km is not None:
        amount = (summary.approved_distance_km * rate.rate_per_km).quantize(
            Decimal("0.01"),
            rounding=ROUND_HALF_UP,
        )
    return TravelSummaryResponse(
        id=summary.id,
        travel_date=summary.travel_date,
        raw_distance_km=summary.raw_distance_km,
        validated_distance_km=summary.validated_distance_km,
        approved_distance_km=summary.approved_distance_km,
        approval_status=summary.approval_status,
        approved_by_id=summary.approved_by_id,
        approved_at=summary.approved_at,
        rejection_comment=summary.rejection_comment,
        rate_per_km=rate.rate_per_km if rate is not None else None,
        currency=rate.currency if rate is not None else None,
        amount=amount,
    )


@router.post("/tracking/sessions", status_code=status.HTTP_201_CREATED)
def create_tracking_session(
    body: TrackingSessionCreate,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> dict:
    existing = db.get(TrackingSession, body.id)
    if existing is not None:
        if (
            existing.user_id != user.id
            or _utc(existing.started_at) != _utc(body.started_at)
            or (
                body.ended_at is not None
                and existing.ended_at is not None
                and _utc(existing.ended_at) != _utc(body.ended_at)
            )
        ):
            raise HTTPException(status_code=409, detail="Session ID conflict")
        if body.ended_at is not None and existing.closed_at is None:
            existing.ended_at = body.ended_at
            existing.closed_at = body.ended_at
            record_audit(db, user.id, "tracking.close", "tracking_session", existing.id)
            db.commit()
        return {"id": str(existing.id), "status": "acknowledged"}
    db.scalar(select(User).where(User.id == user.id).with_for_update())
    preceding_event, sign_out = _duty_events_for_session(user.id, body.started_at, db)
    if preceding_event is None or preceding_event.event_type != AttendanceType.SIGN_IN:
        raise HTTPException(status_code=409, detail="Tracking requires an active duty session")
    if body.started_at > datetime.now(timezone.utc):
        raise HTTPException(status_code=422, detail="Tracking start time cannot be in the future")
    if (
        body.ended_at is not None
        and body.ended_at > datetime.now(timezone.utc) + timedelta(minutes=5)
    ):
        raise HTTPException(status_code=422, detail="Tracking end time cannot be in the future")
    device_id = None
    if body.device_id is not None:
        device = db.scalar(
            select(Device).where(
                Device.user_id == user.id,
                Device.device_uuid == body.device_id,
                Device.approved_at.is_not(None),
                Device.revoked_at.is_(None),
            )
        )
        if device is None:
            raise HTTPException(status_code=403, detail="Device is not active")
        device_id = device.id
    sessions = db.scalars(
        select(TrackingSession).where(TrackingSession.user_id == user.id)
    )
    if any(
        existing.closed_at is None
        or (
            existing.ended_at is not None
            and _utc(existing.ended_at) >= body.started_at
        )
        for existing in sessions
    ):
        raise HTTPException(status_code=409, detail="A tracking session is already active")
    ended_at = (
        _utc(sign_out.device_timestamp)
        if sign_out is not None
        else body.ended_at
    )
    session = TrackingSession(
        id=body.id,
        user_id=user.id,
        device_id=device_id,
        started_at=body.started_at,
        ended_at=ended_at,
        closed_at=ended_at,
    )
    db.add(session)
    record_audit(db, user.id, "tracking.start", "tracking_session", body.id)
    if ended_at is not None:
        record_audit(db, user.id, "tracking.close", "tracking_session", body.id)
    db.commit()
    return {"id": str(body.id), "status": "accepted"}


@router.post("/tracking/sessions/{session_id}/locations/batch", response_model=GPSBatchResponse)
def upload_locations(
    session_id: uuid.UUID,
    body: GPSBatchRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> GPSBatchResponse:
    session = db.get(TrackingSession, session_id)
    if session is None or session.user_id != user.id:
        raise HTTPException(status_code=404, detail="Tracking session not found")
    db.scalar(
        select(TrackingSession)
        .where(TrackingSession.id == session_id)
        .with_for_update()
    )
    travel_date = _utc(session.started_at).date()
    existing_summary = db.scalar(
        select(DailyTravelSummary)
        .where(
            DailyTravelSummary.user_id == session.user_id,
            DailyTravelSummary.travel_date == travel_date,
        )
        .with_for_update()
    )
    summary_is_finalized = existing_summary is not None and db.scalar(
        select(ClaimItem.id).where(ClaimItem.travel_summary_id == existing_summary.id)
    ) is not None
    results: list[GPSRecordResult] = []
    seen_sequences: set[int] = set()
    seen_ids: set[uuid.UUID] = set()
    for point in body.locations:
        if point.id in seen_ids:
            results.append(
                GPSRecordResult(id=point.id, status="rejected", excluded_reason="duplicate_batch_id")
            )
            continue
        seen_ids.add(point.id)
        if point.sequence_number in seen_sequences:
            results.append(
                GPSRecordResult(
                    id=point.id, status="rejected", excluded_reason="duplicate_batch_sequence"
                )
            )
            continue
        seen_sequences.add(point.sequence_number)
        duplicate = db.get(GPSLocation, point.id)
        if duplicate is not None:
            if (
                duplicate.session_id != session_id
                or duplicate.sequence_number != point.sequence_number
                or _utc(duplicate.recorded_at) != _utc(point.recorded_at)
                or duplicate.latitude != point.latitude
                or duplicate.longitude != point.longitude
                or duplicate.accuracy_m != point.accuracy_m
                or duplicate.speed_mps != point.speed_mps
                or duplicate.altitude_m != point.altitude_m
            ):
                results.append(
                    GPSRecordResult(id=point.id, status="rejected", excluded_reason="id_conflict")
                )
            else:
                results.append(
                    GPSRecordResult(
                        id=point.id,
                        status="acknowledged",
                        excluded_reason=duplicate.excluded_reason,
                    )
                )
            continue
        occupied = db.scalar(
            select(GPSLocation).where(
                GPSLocation.session_id == session_id,
                GPSLocation.sequence_number == point.sequence_number,
            )
        )
        if occupied is not None:
            results.append(
                GPSRecordResult(id=point.id, status="rejected", excluded_reason="sequence_conflict")
            )
            continue
        if summary_is_finalized:
            results.append(
                GPSRecordResult(
                    id=point.id,
                    status="rejected",
                    excluded_reason="travel_summary_finalized",
                )
            )
            continue
        row = GPSLocation(
            id=point.id,
            session_id=session_id,
            sequence_number=point.sequence_number,
            recorded_at=point.recorded_at,
            latitude=point.latitude,
            longitude=point.longitude,
            accuracy_m=point.accuracy_m,
            speed_mps=point.speed_mps,
            altitude_m=point.altitude_m,
        )
        db.add(row)
        results.append(GPSRecordResult(id=point.id, status="accepted"))

    if any(result.status == "accepted" for result in results):
        db.flush()
        _recalculate_session_distance(session, db)
        for result in results:
            if result.status == "accepted":
                point = db.get(GPSLocation, result.id)
                result.excluded_reason = point.excluded_reason if point else None
    record_audit(
        db,
        user.id,
        "tracking.locations.upload",
        "tracking_session",
        session_id,
        {"received": len(body.locations), "accepted": sum(r.status == "accepted" for r in results)},
    )
    db.commit()
    return GPSBatchResponse(results=results)


@router.post("/tracking/sessions/{session_id}/close")
def close_tracking_session(
    session_id: uuid.UUID,
    body: TrackingSessionCloseRequest | None = None,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> dict:
    session = db.get(TrackingSession, session_id)
    if session is None or session.user_id != user.id:
        raise HTTPException(status_code=404, detail="Tracking session not found")
    if session.closed_at is None:
        sign_out = db.scalar(
            select(AttendanceEvent)
            .where(
                AttendanceEvent.user_id == user.id,
                AttendanceEvent.event_type == AttendanceType.SIGN_OUT,
                AttendanceEvent.device_timestamp >= session.started_at,
            )
            .order_by(AttendanceEvent.device_timestamp)
            .limit(1)
        )
        requested_end = body.ended_at if body is not None else None
        if requested_end is not None and _utc(requested_end) < _utc(session.started_at):
            raise HTTPException(status_code=422, detail="Tracking end precedes its start")
        if requested_end is not None and _utc(requested_end) > datetime.now(
            timezone.utc
        ) + timedelta(minutes=5):
            raise HTTPException(status_code=422, detail="Tracking end time cannot be in the future")
        ended_at = (
            min(_utc(requested_end), _utc(sign_out.device_timestamp))
            if requested_end is not None and sign_out is not None
            else _utc(sign_out.device_timestamp)
            if sign_out is not None
            else _utc(requested_end)
            if requested_end is not None
            else datetime.now(timezone.utc)
        )
        session.ended_at = ended_at
        session.closed_at = ended_at
        record_audit(db, user.id, "tracking.close", "tracking_session", session_id)
    db.flush()
    _recalculate_session_distance(session, db)
    _refresh_daily_travel_summary(session, user.id, db)
    db.commit()
    return {
        "id": str(session.id),
        "status": "closed",
        "raw_distance_km": session.raw_distance_km,
        "validated_distance_km": session.validated_distance_km,
    }


@router.get("/tracking/my-history")
def tracking_history(
    limit: int = Query(default=100, ge=1, le=500),
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> list[dict]:
    sessions = db.scalars(
        select(TrackingSession)
        .where(TrackingSession.user_id == user.id)
        .order_by(TrackingSession.started_at.desc())
        .limit(limit)
    )
    return [
        {
            "id": str(session.id),
            "started_at": session.started_at,
            "ended_at": session.ended_at,
            "last_received_at": session.updated_at,
            "status": "active" if session.closed_at is None else "closed",
            "validated_distance_km": session.validated_distance_km,
        }
        for session in sessions
    ]


@router.get(
    "/travel/my-approved-summaries",
    response_model=list[TravelSummaryResponse],
)
def my_approved_travel_summaries(
    start_date: date | None = None,
    end_date: date | None = None,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> list[TravelSummaryResponse]:
    if start_date is not None and end_date is not None and end_date < start_date:
        raise HTTPException(status_code=422, detail="end_date must not precede start_date")
    statement = select(DailyTravelSummary).where(
        DailyTravelSummary.user_id == user.id,
        DailyTravelSummary.approval_status == "APPROVED",
        DailyTravelSummary.approved_distance_km.is_not(None),
    )
    if start_date is not None:
        statement = statement.where(DailyTravelSummary.travel_date >= start_date)
    if end_date is not None:
        statement = statement.where(DailyTravelSummary.travel_date <= end_date)
    summaries = db.scalars(
        statement.order_by(DailyTravelSummary.travel_date.desc())
    )
    result = []
    for summary in summaries:
        if db.scalar(
            select(ClaimItem.id).where(ClaimItem.travel_summary_id == summary.id)
        ):
            continue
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
        result.append(_travel_summary_response(summary, rate))
    return result


@router.get(
    "/approvals/travel-queue",
    response_model=list[TravelApprovalQueueItem],
)
def travel_approval_queue(
    user: User = Depends(require_permission("travel.approve")),
    db: Session = Depends(get_db),
) -> list[TravelApprovalQueueItem]:
    statement = (
        select(DailyTravelSummary, User, Employee)
        .join(User, User.id == DailyTravelSummary.user_id)
        .join(Employee, Employee.id == User.employee_id)
        .where(
            DailyTravelSummary.approval_status == "PENDING",
            DailyTravelSummary.validated_distance_km > 0,
        )
    )
    if user.role == Role.MANAGER:
        if user.employee_id is None:
            return []
        statement = statement.where(Employee.manager_id == user.employee_id)
    rows = db.execute(
        statement.order_by(DailyTravelSummary.travel_date, Employee.full_name)
    )
    return [
        TravelApprovalQueueItem(
            summary=_travel_summary_response(summary),
            employee_id=employee.id,
            employee_name=employee.full_name,
        )
        for summary, _owner, employee in rows
    ]


@router.post(
    "/travel/summaries/{summary_id}/manager-decision",
    response_model=TravelSummaryResponse,
)
def decide_travel_summary(
    summary_id: uuid.UUID,
    body: TravelDecisionRequest,
    user: User = Depends(require_permission("travel.approve")),
    db: Session = Depends(get_db),
) -> TravelSummaryResponse:
    summary = db.scalar(
        select(DailyTravelSummary)
        .where(DailyTravelSummary.id == summary_id)
        .with_for_update()
    )
    if summary is None:
        raise HTTPException(status_code=404, detail="Travel summary not found")
    owner = db.get(User, summary.user_id)
    employee = db.get(Employee, owner.employee_id) if owner and owner.employee_id else None
    if user.role == Role.MANAGER and (
        employee is None or employee.manager_id != user.employee_id
    ):
        raise HTTPException(status_code=404, detail="Travel summary not found")
    if summary.approval_status != "PENDING":
        raise HTTPException(status_code=409, detail="Travel summary is no longer pending")
    if db.scalar(
        select(ClaimItem.id).where(ClaimItem.travel_summary_id == summary.id)
    ):
        raise HTTPException(status_code=409, detail="Travel summary is already in a claim")

    if body.decision == "APPROVED":
        approved_distance = body.approved_distance_km
        if approved_distance is None or approved_distance <= 0:
            raise HTTPException(
                status_code=422,
                detail="Approved distance must be greater than zero",
            )
        if approved_distance > summary.validated_distance_km:
            raise HTTPException(
                status_code=422,
                detail="Approved distance cannot exceed validated GPS distance",
            )
        summary.approved_distance_km = approved_distance
        summary.approved_by_id = user.id
        summary.approved_at = datetime.now(timezone.utc)
        summary.rejection_comment = None
        summary.approval_status = "APPROVED"
        action = "travel.summary.approve"
    else:
        summary.approved_distance_km = None
        summary.approved_by_id = None
        summary.approved_at = None
        summary.rejection_comment = body.comment
        summary.approval_status = "REJECTED"
        action = "travel.summary.reject"

    record_audit(
        db,
        user.id,
        action,
        "daily_travel_summary",
        summary.id,
        {
            "decision": body.decision,
            "approved_distance_km": (
                str(summary.approved_distance_km)
                if summary.approved_distance_km is not None
                else None
            ),
            "comment": body.comment,
        },
    )
    db.commit()
    db.refresh(summary)
    rate = None
    if summary.approval_status == "APPROVED":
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
    return _travel_summary_response(summary, rate)


@router.get("/admin/tracking/active")
def active_tracking_sessions(
    user: User = Depends(require_permission("tracking.read")),
    db: Session = Depends(get_db),
) -> list[dict]:
    statement = (
        select(TrackingSession, Employee)
        .join(User, User.id == TrackingSession.user_id)
        .outerjoin(Employee, Employee.id == User.employee_id)
        .where(TrackingSession.closed_at.is_(None))
    )
    sessions = db.execute(statement)
    return [
        {
            "id": str(session.id),
            "user_id": str(session.user_id),
            "employee_id": str(employee.id) if employee else None,
            "employee_name": employee.full_name if employee else None,
            "started_at": session.started_at,
            "last_received_at": session.updated_at,
            "stale": (
                datetime.now(timezone.utc) - _utc(session.updated_at)
            ).total_seconds() > 300,
        }
        for session, employee in sessions
        if _can_view_session(session, user, db)
    ]


@router.get("/admin/tracking")
def admin_tracking_history(
    start_date: date | None = None,
    end_date: date | None = None,
    limit: int = Query(default=200, ge=1, le=500),
    user: User = Depends(require_permission("tracking.read")),
    db: Session = Depends(get_db),
) -> list[dict]:
    if start_date is not None and end_date is not None and end_date < start_date:
        raise HTTPException(status_code=422, detail="end_date must not precede start_date")
    statement = (
        select(TrackingSession, Employee)
        .join(User, User.id == TrackingSession.user_id)
        .outerjoin(Employee, Employee.id == User.employee_id)
    )
    if start_date is not None:
        statement = statement.where(
            TrackingSession.started_at >= datetime.combine(
                start_date, time.min, tzinfo=timezone.utc
            )
        )
    if end_date is not None:
        statement = statement.where(
            TrackingSession.started_at <= datetime.combine(
                end_date, time.max, tzinfo=timezone.utc
            )
        )
    if user.role == Role.MANAGER:
        if user.employee_id is None:
            return []
        statement = (
            statement.where(Employee.manager_id == user.employee_id)
        )
    sessions = db.execute(
        statement.order_by(TrackingSession.started_at.desc()).limit(limit)
    )
    now = datetime.now(timezone.utc)
    return [
        {
            "id": str(session.id),
            "user_id": str(session.user_id),
            "employee_id": str(employee.id) if employee else None,
            "employee_name": employee.full_name if employee else None,
            "started_at": session.started_at,
            "ended_at": session.ended_at,
            "last_received_at": session.updated_at,
            "status": "active" if session.closed_at is None else "closed",
            "stale": (
                session.closed_at is None
                and (now - _utc(session.updated_at)).total_seconds() > 300
            ),
            "validated_distance_km": session.validated_distance_km,
        }
        for session, employee in sessions
    ]


@router.get("/admin/tracking/{session_id}/route")
def tracking_route(
    session_id: uuid.UUID,
    user: User = Depends(require_permission("tracking.read")),
    db: Session = Depends(get_db),
) -> dict:
    session = db.get(TrackingSession, session_id)
    if session is None:
        raise HTTPException(status_code=404, detail="Tracking session not found")
    if not _can_view_session(session, user, db):
        raise HTTPException(status_code=403, detail="Employee access denied")
    points = db.scalars(
        select(GPSLocation)
        .where(GPSLocation.session_id == session_id)
        .order_by(GPSLocation.sequence_number)
    )
    return {
        "session_id": str(session_id),
        "last_received_at": session.updated_at,
        "status": "active" if session.closed_at is None else "closed",
        "locations": [
            {
                "id": str(point.id),
                "sequence_number": point.sequence_number,
                "recorded_at": point.recorded_at,
                "latitude": point.latitude,
                "longitude": point.longitude,
                "accuracy_m": point.accuracy_m,
                "excluded_reason": point.excluded_reason,
            }
            for point in points
        ],
    }


@router.get("/admin/tracking/{session_id}/summary")
def tracking_summary(
    session_id: uuid.UUID,
    user: User = Depends(require_permission("tracking.read")),
    db: Session = Depends(get_db),
) -> dict:
    session = db.get(TrackingSession, session_id)
    if session is None:
        raise HTTPException(status_code=404, detail="Tracking session not found")
    if not _can_view_session(session, user, db):
        raise HTTPException(status_code=403, detail="Employee access denied")
    return {
        "session_id": str(session.id),
        "raw_distance_km": session.raw_distance_km,
        "validated_distance_km": session.validated_distance_km,
        "closed": session.closed_at is not None,
    }
