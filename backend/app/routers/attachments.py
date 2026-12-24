import hashlib
import os
import tempfile
import uuid
from pathlib import Path

from fastapi import APIRouter, Depends, HTTPException, Request, Response, status
from fastapi.responses import FileResponse
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.audit import record_audit
from app.core.config import get_settings
from app.db import get_db
from app.dependencies import get_current_user
from app.models import Attachment, AttendanceEvent, Employee, Expense, Role, User
from app.rbac import has_permission
from app.schemas import AttachmentInitiateRequest, AttachmentResponse


router = APIRouter(tags=["attachments"])


def _can_access_attachment(attachment: Attachment, user: User, db: Session) -> bool:
    if attachment.user_id == user.id:
        return True
    if attachment.purpose == "ATTENDANCE":
        if not has_permission(user, "attendance.read", db):
            return False
    elif not (
        has_permission(user, "expenses.read", db)
        or has_permission(user, "claims.read", db)
    ):
        return False
    if user.role in {Role.SUPER_ADMIN, Role.HR_ADMIN, Role.ACCOUNTS}:
        return attachment.purpose == "RECEIPT" or user.role != Role.ACCOUNTS
    if user.role != Role.MANAGER:
        return False
    owner = db.get(User, attachment.user_id)
    if owner is None or owner.employee_id is None:
        return False
    employee = db.get(Employee, owner.employee_id)
    return employee is not None and employee.manager_id == user.employee_id


def _signature_is_valid(content_type: str, prefix: bytes) -> bool:
    if content_type == "image/jpeg":
        return prefix.startswith(b"\xff\xd8\xff")
    if content_type == "image/png":
        return prefix.startswith(b"\x89PNG\r\n\x1a\n")
    if content_type == "application/pdf":
        return prefix.startswith(b"%PDF-")
    return False


def _safe_filename(filename: str, attachment_id: uuid.UUID) -> str:
    sanitized = Path(filename.replace("\\", "/")).name
    sanitized = "".join(character for character in sanitized if ord(character) >= 32)
    return sanitized or str(attachment_id)


@router.delete(
    "/attachments/{attachment_id}",
    status_code=status.HTTP_204_NO_CONTENT,
)
def delete_attachment(
    attachment_id: uuid.UUID,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> Response:
    attachment = db.scalar(
        select(Attachment)
        .where(Attachment.id == attachment_id, Attachment.user_id == user.id)
        .with_for_update()
    )
    if attachment is None:
        return Response(status_code=status.HTTP_204_NO_CONTENT)
    if (
        db.scalar(select(AttendanceEvent.id).where(AttendanceEvent.attachment_id == attachment.id))
        or db.scalar(select(Expense.id).where(Expense.attachment_id == attachment.id))
    ):
        raise HTTPException(status_code=409, detail="Attachment is still in use")

    if attachment.complete:
        path = Path(get_settings().attachment_directory).resolve() / attachment.storage_key
        try:
            path.unlink(missing_ok=True)
        except OSError as exception:
            raise HTTPException(
                status_code=500,
                detail="Unable to remove attachment content",
            ) from exception
    record_audit(db, user.id, "attachment.delete", "attachment", attachment.id)
    db.delete(attachment)
    db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.post(
    "/attachments/initiate",
    response_model=AttachmentResponse,
    status_code=status.HTTP_201_CREATED,
)
def initiate_attachment(
    body: AttachmentInitiateRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> AttachmentResponse:
    settings = get_settings()
    if body.size_bytes > settings.max_attachment_bytes:
        raise HTTPException(status_code=413, detail="Attachment exceeds the configured size limit")
    existing = db.get(Attachment, body.id)
    if existing is not None:
        if (
            existing.user_id != user.id
            or existing.expected_size != body.size_bytes
            or existing.expected_sha256 != body.sha256.lower()
            or existing.content_type != body.content_type
            or existing.purpose != body.purpose
            or existing.filename != _safe_filename(body.filename, body.id)
        ):
            raise HTTPException(status_code=409, detail="Attachment ID conflict")
        return AttachmentResponse(
            id=existing.id,
            status="complete" if existing.complete else "pending",
            content_type=existing.content_type,
            size_bytes=existing.expected_size,
            sha256=existing.expected_sha256,
        )
    attachment = Attachment(
        id=body.id,
        user_id=user.id,
        filename=_safe_filename(body.filename, body.id),
        content_type=body.content_type,
        expected_size=body.size_bytes,
        expected_sha256=body.sha256.lower(),
        storage_key=f"{body.id.hex}.blob",
        purpose=body.purpose,
    )
    db.add(attachment)
    record_audit(db, user.id, "attachment.initiate", "attachment", body.id)
    db.commit()
    return AttachmentResponse(
        id=attachment.id,
        status="pending",
        content_type=attachment.content_type,
        size_bytes=attachment.expected_size,
        sha256=attachment.expected_sha256,
    )


@router.put("/attachments/{attachment_id}/content", status_code=status.HTTP_204_NO_CONTENT)
async def upload_attachment_content(
    attachment_id: uuid.UUID,
    request: Request,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> Response:
    attachment = db.get(Attachment, attachment_id)
    if attachment is None or attachment.user_id != user.id:
        raise HTTPException(status_code=404, detail="Attachment not found")
    if attachment.complete:
        return Response(status_code=status.HTTP_204_NO_CONTENT)
    if request.headers.get("content-type", "").split(";", 1)[0].strip().lower() != attachment.content_type:
        raise HTTPException(status_code=415, detail="Content type does not match upload metadata")

    directory = Path(get_settings().attachment_directory).resolve()
    directory.mkdir(parents=True, exist_ok=True)
    temporary_path: Path | None = None
    digest = hashlib.sha256()
    total = 0
    prefix = bytearray()
    try:
        with tempfile.NamedTemporaryFile(dir=directory, delete=False) as temporary:
            temporary_path = Path(temporary.name)
            async for chunk in request.stream():
                if not chunk:
                    continue
                total += len(chunk)
                if total > attachment.expected_size or total > get_settings().max_attachment_bytes:
                    raise HTTPException(status_code=413, detail="Attachment exceeds declared size")
                if len(prefix) < 16:
                    prefix.extend(chunk[: 16 - len(prefix)])
                digest.update(chunk)
                temporary.write(chunk)
            temporary.flush()
            os.fsync(temporary.fileno())
        if total != attachment.expected_size:
            raise HTTPException(status_code=400, detail="Attachment size does not match metadata")
        if not _signature_is_valid(attachment.content_type, bytes(prefix)):
            raise HTTPException(status_code=400, detail="File signature does not match content type")
        if digest.hexdigest() != attachment.expected_sha256:
            raise HTTPException(status_code=400, detail="Attachment checksum mismatch")
        destination = directory / attachment.storage_key
        os.replace(temporary_path, destination)
        temporary_path = None
        attachment.complete = True
        record_audit(db, user.id, "attachment.complete", "attachment", attachment.id)
        db.commit()
    finally:
        if temporary_path is not None:
            temporary_path.unlink(missing_ok=True)
    return Response(status_code=status.HTTP_204_NO_CONTENT)


def _attachment_response(attachment: Attachment) -> AttachmentResponse:
    return AttachmentResponse(
        id=attachment.id,
        status="complete" if attachment.complete else "pending",
        content_type=attachment.content_type,
        size_bytes=attachment.expected_size,
        sha256=attachment.expected_sha256,
    )


@router.get("/attachments/{attachment_id}", response_model=AttachmentResponse)
def attachment_metadata(
    attachment_id: uuid.UUID,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> AttachmentResponse:
    attachment = db.get(Attachment, attachment_id)
    if attachment is None or not _can_access_attachment(attachment, user, db):
        raise HTTPException(status_code=404, detail="Attachment not found")
    return _attachment_response(attachment)


@router.get("/attachments/{attachment_id}/download")
def download_attachment(
    attachment_id: uuid.UUID,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> FileResponse:
    attachment = db.get(Attachment, attachment_id)
    if attachment is None or not _can_access_attachment(attachment, user, db):
        raise HTTPException(status_code=404, detail="Attachment not found")
    if not attachment.complete:
        raise HTTPException(status_code=409, detail="Attachment upload is incomplete")
    path = Path(get_settings().attachment_directory).resolve() / attachment.storage_key
    if not path.is_file():
        raise HTTPException(status_code=404, detail="Attachment content is unavailable")
    record_audit(db, user.id, "attachment.download", "attachment", attachment_id)
    db.commit()
    return FileResponse(
        path=path,
        media_type=attachment.content_type,
        filename=attachment.filename,
        headers={"Cache-Control": "private, no-store"},
    )
