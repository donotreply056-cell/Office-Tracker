import hashlib
import json
import uuid
from datetime import datetime, timezone

from fastapi import APIRouter, Depends, HTTPException, Query, status
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.audit import record_audit
from app.db import get_db
from app.dependencies import get_current_user, require_permission
from app.models import (
    AttendanceEvent,
    AttendanceCorrection,
    AttendanceType,
    Attachment,
    Device,
    Employee,
    Role,
    User,
)
from app.schemas import (
    AttendanceEventCreate,
    AttendanceEventResponse,
    AdminAttendanceHistoryItem,
    AttendanceHistoryItem,
    AttendanceCorrectionCreate,
)


router = APIRouter(tags=["attendance"])


def _event_payload_hash(event: AttendanceEventCreate) -> str:
    encoded = json.dumps(event.model_dump(mode="json"), sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(encoded.encode("utf-8")).hexdigest()


def _visible_employee_ids(user: User, db: Session) -> set[uuid.UUID]:
    if user.role in {Role.SUPER_ADMIN, Role.HR_ADMIN}:
        return set(db.scalars(select(Employee.id)))
    if user.role == Role.MANAGER and user.employee_id is not None:
        return set(
            db.scalars(select(Employee.id).where(Employee.manager_id == user.employee_id))
        )
    return set()


@router.post(
    "/attendance/events",
    response_model=AttendanceEventResponse,
    status_code=status.HTTP_202_ACCEPTED,
)
def create_attendance_event(
    body: AttendanceEventCreate,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> AttendanceEventResponse:
    payload_hash = _event_payload_hash(body)
    existing = db.get(AttendanceEvent, body.id)
    if existing is not None:
        if existing.user_id != user.id or existing.payload_hash != payload_hash:
            raise HTTPException(status_code=status.HTTP_409_CONFLICT, detail="Event ID conflict")
        return AttendanceEventResponse(
            id=existing.id, status="acknowledged", received_at=existing.received_at
        )

    db.scalar(select(User).where(User.id == user.id).with_for_update())
    existing = db.get(AttendanceEvent, body.id)
    if existing is not None:
        if existing.user_id != user.id or existing.payload_hash != payload_hash:
            raise HTTPException(status_code=status.HTTP_409_CONFLICT, detail="Event ID conflict")
        return AttendanceEventResponse(
            id=existing.id, status="acknowledged", received_at=existing.received_at
        )
    device = None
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
            raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Device is not active")
    attachment = None
    if body.attachment_id is not None:
        attachment = db.get(Attachment, body.attachment_id)
        if (
            attachment is None
            or attachment.user_id != user.id
            or not attachment.complete
            or attachment.purpose != "ATTENDANCE"
        ):
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Invalid attachment")

    latest = db.scalar(
        select(AttendanceEvent)
        .where(AttendanceEvent.user_id == user.id)
        .order_by(AttendanceEvent.received_at.desc(), AttendanceEvent.created_at.desc())
        .limit(1)
    )
    is_active = latest is not None and latest.event_type == AttendanceType.SIGN_IN
    if body.event_type == "SIGN_IN" and is_active:
        raise HTTPException(status_code=status.HTTP_409_CONFLICT, detail="Duty session is already active")
    if body.event_type == "SIGN_OUT" and not is_active:
        raise HTTPException(status_code=status.HTTP_409_CONFLICT, detail="No active duty session")

    record = AttendanceEvent(
        id=body.id,
        user_id=user.id,
        device_id=device.id if device else None,
        event_type=AttendanceType(body.event_type),
        device_timestamp=body.device_timestamp,
        received_at=datetime.now(timezone.utc),
        timezone=body.timezone,
        latitude=body.latitude,
        longitude=body.longitude,
        accuracy_m=body.accuracy_m,
        attachment_id=body.attachment_id,
        payload_hash=payload_hash,
    )
    db.add(record)
    if body.event_type == "SIGN_OUT":
        from app.models import TrackingSession

        for tracking_session in db.scalars(
            select(TrackingSession).where(
                TrackingSession.user_id == user.id,
                TrackingSession.closed_at.is_(None),
                TrackingSession.started_at <= body.device_timestamp,
            )
        ):
            tracking_session.ended_at = body.device_timestamp
            tracking_session.closed_at = body.device_timestamp
            record_audit(
                db,
                user.id,
                "tracking.close_at_sign_out",
                "tracking_session",
                tracking_session.id,
            )
    db.flush()
    record_audit(db, user.id, "attendance.create", "attendance_event", body.id)
    db.commit()
    return AttendanceEventResponse(id=record.id, status="accepted", received_at=record.received_at)


@router.get("/attendance/my-history", response_model=list[AttendanceHistoryItem])
def my_attendance_history(
    limit: int = Query(default=100, ge=1, le=500),
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> list[AttendanceHistoryItem]:
    rows = db.scalars(
        select(AttendanceEvent)
        .where(AttendanceEvent.user_id == user.id)
        .order_by(AttendanceEvent.device_timestamp.desc())
        .limit(limit)
    )
    return [
        AttendanceHistoryItem(
            id=row.id,
            event_type=row.event_type.value,
            device_timestamp=row.device_timestamp,
            received_at=row.received_at,
            latitude=row.latitude,
            longitude=row.longitude,
            accuracy_m=row.accuracy_m,
            attachment_id=row.attachment_id,
        )
        for row in rows
    ]


@router.get("/admin/attendance", response_model=list[AdminAttendanceHistoryItem])
def admin_attendance(
    employee_id: uuid.UUID | None = None,
    limit: int = Query(default=100, ge=1, le=500),
    user: User = Depends(
        require_permission("attendance.read")
    ),
    db: Session = Depends(get_db),
) -> list[AdminAttendanceHistoryItem]:
    visible = _visible_employee_ids(user, db)
    statement = (
        select(AttendanceEvent, User, Employee)
        .join(User, User.id == AttendanceEvent.user_id)
        .outerjoin(Employee, Employee.id == User.employee_id)
    )
    if user.role == Role.MANAGER:
        if employee_id is not None and employee_id not in visible:
            raise HTTPException(status_code=403, detail="Employee access denied")
        statement = statement.where(User.employee_id.in_(visible))
    elif employee_id is not None:
        statement = statement.where(User.employee_id == employee_id)
    rows = db.execute(
        statement.order_by(AttendanceEvent.device_timestamp.desc()).limit(limit)
    )
    return [
        AdminAttendanceHistoryItem(
            id=event.id,
            event_type=event.event_type.value,
            device_timestamp=event.device_timestamp,
            received_at=event.received_at,
            latitude=event.latitude,
            longitude=event.longitude,
            accuracy_m=event.accuracy_m,
            attachment_id=event.attachment_id,
            employee_id=employee.id if employee else None,
            employee_name=employee.full_name if employee else owner.username,
        )
        for event, owner, employee in rows
    ]


@router.get("/admin/attendance/{event_id}", response_model=AdminAttendanceHistoryItem)
def attendance_detail(
    event_id: uuid.UUID,
    user: User = Depends(
        require_permission("attendance.read")
    ),
    db: Session = Depends(get_db),
) -> AdminAttendanceHistoryItem:
    row = db.get(AttendanceEvent, event_id)
    if row is None:
        raise HTTPException(status_code=404, detail="Attendance event not found")
    owner = db.get(User, row.user_id)
    if owner is None:
        raise HTTPException(status_code=404, detail="Attendance event not found")
    if user.role == Role.MANAGER:
        visible = _visible_employee_ids(user, db)
        if owner.employee_id not in visible:
            raise HTTPException(status_code=403, detail="Employee access denied")
    employee = db.get(Employee, owner.employee_id) if owner.employee_id else None
    return AdminAttendanceHistoryItem(
        id=row.id,
        event_type=row.event_type.value,
        device_timestamp=row.device_timestamp,
        received_at=row.received_at,
        latitude=row.latitude,
        longitude=row.longitude,
        accuracy_m=row.accuracy_m,
        attachment_id=row.attachment_id,
        employee_id=employee.id if employee else None,
        employee_name=employee.full_name if employee else owner.username,
    )


@router.post("/admin/attendance/{event_id}/corrections", status_code=201)
def create_attendance_correction(
    event_id: uuid.UUID,
    body: AttendanceCorrectionCreate,
    user: User = Depends(
        require_permission("attendance.correct")
    ),
    db: Session = Depends(get_db),
) -> dict:
    event = db.get(AttendanceEvent, event_id)
    if event is None:
        raise HTTPException(status_code=404, detail="Attendance event not found")
    owner = db.get(User, event.user_id)
    if owner is None:
        raise HTTPException(status_code=404, detail="Attendance event not found")
    if user.role == Role.MANAGER and owner.employee_id not in _visible_employee_ids(user, db):
        raise HTTPException(status_code=403, detail="Employee access denied")
    correction = AttendanceCorrection(
        event_id=event_id,
        actor_id=user.id,
        reason=body.reason.strip(),
        corrected_timestamp=body.corrected_timestamp,
        corrected_latitude=body.corrected_latitude,
        corrected_longitude=body.corrected_longitude,
    )
    db.add(correction)
    db.flush()
    record_audit(db, user.id, "attendance.correct", "attendance_event", event_id)
    db.commit()
    return {
        "id": str(correction.id),
        "event_id": str(event_id),
        "created_at": correction.created_at,
    }


@router.get("/admin/attendance/{event_id}/corrections")
def list_attendance_corrections(
    event_id: uuid.UUID,
    user: User = Depends(
        require_permission("attendance.read")
    ),
    db: Session = Depends(get_db),
) -> list[dict]:
    event = db.get(AttendanceEvent, event_id)
    if event is None:
        raise HTTPException(status_code=404, detail="Attendance event not found")
    owner = db.get(User, event.user_id)
    if owner is None:
        raise HTTPException(status_code=404, detail="Attendance event not found")
    if user.role == Role.MANAGER and owner.employee_id not in _visible_employee_ids(user, db):
        raise HTTPException(status_code=403, detail="Employee access denied")
    return [
        {
            "id": str(correction.id),
            "reason": correction.reason,
            "corrected_timestamp": correction.corrected_timestamp,
            "corrected_latitude": correction.corrected_latitude,
            "corrected_longitude": correction.corrected_longitude,
            "created_at": correction.created_at,
        }
        for correction in db.scalars(
            select(AttendanceCorrection)
            .where(AttendanceCorrection.event_id == event_id)
            .order_by(AttendanceCorrection.created_at)
        )
    ]
