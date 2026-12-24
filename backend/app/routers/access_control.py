import uuid

from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import func, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from app.audit import record_audit
from app.db import get_db
from app.dependencies import get_current_user, require_roles
from app.models import AccessRole, Device, Employee, RefreshToken, Role, User
from app.rbac import PERMISSIONS, PERMISSION_BY_KEY
from app.schemas import (
    AccessRoleCreate,
    AccessRoleResponse,
    AccessRoleUpdate,
    PermissionResponse,
    UserAccessResponse,
    UserAccessRoleUpdate,
)


router = APIRouter(prefix="/admin/access-control", tags=["access control"])


def _assigned_user_count(access_role_id: uuid.UUID, db: Session) -> int:
    return int(
        db.scalar(
            select(func.count(User.id)).where(User.access_role_id == access_role_id)
        )
        or 0
    )


def _role_response(access_role: AccessRole, db: Session) -> AccessRoleResponse:
    return AccessRoleResponse(
        id=access_role.id,
        name=access_role.name,
        description=access_role.description,
        permissions=access_role.permissions,
        assigned_users=_assigned_user_count(access_role.id, db),
    )


def _user_response(user: User, employee: Employee | None, role: AccessRole | None) -> UserAccessResponse:
    return UserAccessResponse(
        id=user.id,
        username=user.username,
        name=employee.full_name if employee else user.username,
        role=user.role.value,
        active=user.active,
        access_role_id=role.id if role else None,
        access_role_name=role.name if role else None,
    )


def _validated_permissions(permissions: list[str]) -> list[str]:
    unknown = sorted(set(permissions) - set(PERMISSION_BY_KEY))
    if unknown:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_CONTENT,
            detail=f"Unknown permissions: {', '.join(unknown)}",
        )
    return sorted(permissions)


def _invalidate_user_sessions(user_id: uuid.UUID, db: Session) -> None:
    now = func.now()
    for device in db.scalars(
        select(Device).where(Device.user_id == user_id).with_for_update()
    ):
        device.token_version += 1
    for token in db.scalars(
        select(RefreshToken)
        .where(
            RefreshToken.user_id == user_id,
            RefreshToken.revoked_at.is_(None),
        )
        .with_for_update()
    ):
        token.revoked_at = now


def _invalidate_role_users(access_role_id: uuid.UUID, db: Session) -> None:
    for user_id in db.scalars(
        select(User.id)
        .where(User.access_role_id == access_role_id)
        .with_for_update()
    ):
        _invalidate_user_sessions(user_id, db)


@router.get("/permissions", response_model=list[PermissionResponse])
def list_permissions(
    _user: User = Depends(require_roles(Role.SUPER_ADMIN)),
) -> list[PermissionResponse]:
    return [PermissionResponse(**permission.__dict__) for permission in PERMISSIONS]


@router.get("/roles", response_model=list[AccessRoleResponse])
def list_roles(
    _user: User = Depends(require_roles(Role.SUPER_ADMIN)),
    db: Session = Depends(get_db),
) -> list[AccessRoleResponse]:
    return [
        _role_response(role, db)
        for role in db.scalars(select(AccessRole).order_by(AccessRole.name))
    ]


@router.post(
    "/roles",
    response_model=AccessRoleResponse,
    status_code=status.HTTP_201_CREATED,
)
def create_role(
    body: AccessRoleCreate,
    user: User = Depends(require_roles(Role.SUPER_ADMIN)),
    db: Session = Depends(get_db),
) -> AccessRoleResponse:
    name = body.name.strip()
    if db.scalar(
        select(AccessRole.id).where(func.lower(AccessRole.name) == name.casefold())
    ):
        raise HTTPException(status_code=409, detail="Role name already exists")
    access_role = AccessRole(
        name=name,
        description=body.description.strip(),
        permissions=_validated_permissions(body.permissions),
    )
    db.add(access_role)
    try:
        db.flush()
    except IntegrityError:
        db.rollback()
        raise HTTPException(status_code=409, detail="Role name already exists") from None
    record_audit(
        db,
        user.id,
        "access_role.create",
        "access_role",
        access_role.id,
        {"permissions": access_role.permissions},
    )
    try:
        db.commit()
    except IntegrityError:
        db.rollback()
        raise HTTPException(status_code=409, detail="Role name already exists") from None
    db.refresh(access_role)
    return _role_response(access_role, db)


@router.put("/roles/{access_role_id}", response_model=AccessRoleResponse)
def update_role(
    access_role_id: uuid.UUID,
    body: AccessRoleUpdate,
    user: User = Depends(require_roles(Role.SUPER_ADMIN)),
    db: Session = Depends(get_db),
) -> AccessRoleResponse:
    access_role = db.scalar(
        select(AccessRole)
        .where(AccessRole.id == access_role_id)
        .with_for_update()
    )
    if access_role is None:
        raise HTTPException(status_code=404, detail="Role not found")
    name = body.name.strip()
    if db.scalar(
        select(AccessRole.id).where(
            func.lower(AccessRole.name) == name.casefold(),
            AccessRole.id != access_role.id,
        )
    ):
        raise HTTPException(status_code=409, detail="Role name already exists")
    permissions = _validated_permissions(body.permissions)
    changed = (
        access_role.name != name
        or access_role.description != body.description.strip()
        or access_role.permissions != permissions
    )
    access_role.name = name
    access_role.description = body.description.strip()
    access_role.permissions = permissions
    if changed:
        _invalidate_role_users(access_role.id, db)
    record_audit(
        db,
        user.id,
        "access_role.update",
        "access_role",
        access_role.id,
        {"permissions": permissions},
    )
    try:
        db.commit()
    except IntegrityError:
        db.rollback()
        raise HTTPException(status_code=409, detail="Role name already exists") from None
    db.refresh(access_role)
    return _role_response(access_role, db)


@router.delete("/roles/{access_role_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_role(
    access_role_id: uuid.UUID,
    user: User = Depends(require_roles(Role.SUPER_ADMIN)),
    db: Session = Depends(get_db),
) -> None:
    access_role = db.scalar(
        select(AccessRole)
        .where(AccessRole.id == access_role_id)
        .with_for_update()
    )
    if access_role is None:
        raise HTTPException(status_code=404, detail="Role not found")
    if _assigned_user_count(access_role.id, db) > 0:
        raise HTTPException(
            status_code=409,
            detail="Reassign users before deleting this role",
        )
    record_audit(db, user.id, "access_role.delete", "access_role", access_role.id)
    db.delete(access_role)
    try:
        db.commit()
    except IntegrityError:
        db.rollback()
        raise HTTPException(
            status_code=409,
            detail="Reassign users before deleting this role",
        ) from None


@router.get("/users", response_model=list[UserAccessResponse])
def list_users(
    _user: User = Depends(require_roles(Role.SUPER_ADMIN)),
    db: Session = Depends(get_db),
) -> list[UserAccessResponse]:
    rows = db.execute(
        select(User, Employee, AccessRole)
        .outerjoin(Employee, Employee.id == User.employee_id)
        .outerjoin(AccessRole, AccessRole.id == User.access_role_id)
        .order_by(User.username)
    )
    return [_user_response(account, employee, role) for account, employee, role in rows]


@router.put("/users/{user_id}/role", response_model=UserAccessResponse)
def assign_user_role(
    user_id: uuid.UUID,
    body: UserAccessRoleUpdate,
    actor: User = Depends(require_roles(Role.SUPER_ADMIN)),
    db: Session = Depends(get_db),
) -> UserAccessResponse:
    account = db.scalar(
        select(User).where(User.id == user_id).with_for_update()
    )
    if account is None:
        raise HTTPException(status_code=404, detail="User not found")
    if account.role in {Role.SUPER_ADMIN, Role.EMPLOYEE}:
        raise HTTPException(
            status_code=409,
            detail="Super administrator and employee role assignments are protected",
        )

    access_role = None
    if body.access_role_id is not None:
        access_role = db.scalar(
            select(AccessRole)
            .where(AccessRole.id == body.access_role_id)
            .with_for_update()
        )
        if access_role is None:
            raise HTTPException(status_code=404, detail="Role not found")

    previous_role_id = account.access_role_id
    if previous_role_id != body.access_role_id:
        account.access_role_id = body.access_role_id
        _invalidate_user_sessions(account.id, db)
    record_audit(
        db,
        actor.id,
        "access_role.assign",
        "user",
        account.id,
        {
            "previous_access_role_id": (
                str(previous_role_id) if previous_role_id else None
            ),
            "access_role_id": str(body.access_role_id) if body.access_role_id else None,
        },
    )
    try:
        db.commit()
    except IntegrityError:
        db.rollback()
        raise HTTPException(status_code=409, detail="Role assignment is no longer available") from None
    employee = db.get(Employee, account.employee_id) if account.employee_id else None
    return _user_response(account, employee, access_role)
