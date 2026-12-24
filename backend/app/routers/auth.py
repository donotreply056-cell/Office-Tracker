import uuid
from datetime import datetime, timezone

from fastapi import APIRouter, Depends, HTTPException, Response, status
from fastapi.security import HTTPAuthorizationCredentials
from sqlalchemy import func, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from app.audit import record_audit
from app.core.config import get_settings
from app.db import get_db
from app.dependencies import (
    bearer,
    get_current_user,
    get_registration_user,
    require_permission,
)
from app.models import AccessRole, Department, Device, Employee, RefreshToken, Role, User
from app.rbac import permissions_for_user
from app.security import decode_access_token
from app.schemas import (
    DeviceRegistrationRequest,
    DeviceRegistrationResponse,
    DeviceRevocationRequest,
    DepartmentCreate,
    DepartmentResponse,
    EmployeeCreate,
    EmployeeLoginAccountResponse,
    EmployeeLoginAccountUpdate,
    EmployeeResponse,
    EmployeeUpdate,
    LoginRequest,
    LoginResponse,
    ProfileResponse,
    RefreshRequest,
    TokenResponse,
)
from app.security import (
    hash_password,
    issue_tokens,
    refresh_token_hash,
    verify_password,
)


router = APIRouter(tags=["authentication"])


def profile_for(user: User, db: Session) -> ProfileResponse:
    employee = db.get(Employee, user.employee_id) if user.employee_id else None
    access_role = db.get(AccessRole, user.access_role_id) if user.access_role_id else None
    return ProfileResponse(
        id=str(employee.id if employee else user.id),
        name=employee.full_name if employee else user.username,
        email=employee.email if employee else user.username,
        role=user.role.value,
        access_role_name=access_role.name if access_role else None,
        permissions=sorted(permissions_for_user(user, db)),
    )


def issue_and_store(user: User, device: Device, db: Session) -> tuple[str, str, int, int]:
    settings = get_settings()
    access, refresh, refresh_expiry = issue_tokens(
        user.id, device.device_uuid, device.token_version
    )
    db.add(
        RefreshToken(
            user_id=user.id,
            device_id=device.id,
            token_hash=refresh_token_hash(refresh),
            expires_at=refresh_expiry,
        )
    )
    return (
        access,
        refresh,
        settings.access_token_minutes * 60,
        settings.refresh_token_days * 86400,
    )


@router.post("/auth/login", response_model=LoginResponse)
def login(body: LoginRequest, db: Session = Depends(get_db)) -> LoginResponse:
    user = db.scalar(select(User).where(User.username == body.username))
    if user is None or not user.active or not verify_password(body.password, user.password_hash):
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Invalid credentials")
    if body.platform == "Web" and user.role == Role.EMPLOYEE:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Employee accounts must use a registered mobile device",
        )
    employee = db.get(Employee, user.employee_id) if user.employee_id else None
    if user.employee_id is not None and (employee is None or not employee.active):
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Invalid credentials")

    db.scalar(select(User).where(User.id == user.id).with_for_update())
    device = db.scalar(
        select(Device).where(Device.device_uuid == body.device_id).with_for_update()
    )
    if device is not None and device.user_id != user.id:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Device is registered to another account",
        )
    if device is not None and device.revoked_at is not None:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Device is revoked")
    if device is None:
        is_first_admin_device = (
            user.role == Role.SUPER_ADMIN
            and db.scalar(select(Device.id).where(Device.user_id == user.id)) is None
        )
        is_admin_web_device = body.platform == "Web" and user.role != Role.EMPLOYEE
        approved_at = (
            datetime.now(timezone.utc)
            if is_first_admin_device or is_admin_web_device
            else None
        )
        device = Device(
            user_id=user.id,
            device_uuid=body.device_id,
            platform=body.platform,
            approved_at=approved_at,
        )
        db.add(device)
        db.flush()
    else:
        device.platform = body.platform
        if body.platform == "Web" and user.role != Role.EMPLOYEE:
            device.approved_at = device.approved_at or datetime.now(timezone.utc)
    tokens = issue_and_store(user, device, db)
    record_audit(db, user.id, "auth.login", "user", user.id)
    db.commit()
    return LoginResponse(
        access_token=tokens[0],
        refresh_token=tokens[1],
        access_expires_in=tokens[2],
        refresh_expires_in=tokens[3],
        profile=profile_for(user, db),
    )


@router.post("/auth/refresh", response_model=TokenResponse)
def refresh(body: RefreshRequest, db: Session = Depends(get_db)) -> TokenResponse:
    stored = db.scalar(
        select(RefreshToken).where(
            RefreshToken.token_hash == refresh_token_hash(body.refresh_token)
        ).with_for_update()
    )
    now = datetime.now(timezone.utc)
    if stored is None:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Invalid refresh token")
    expires_at = (
        stored.expires_at
        if stored.expires_at.tzinfo is not None
        else stored.expires_at.replace(tzinfo=timezone.utc)
    )
    if stored.revoked_at is not None or expires_at <= now or stored.device_id is None:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Invalid refresh token")
    device = db.get(Device, stored.device_id)
    user = db.get(User, stored.user_id)
    if (
        device is None
        or device.device_uuid != body.device_id
        or device.approved_at is None
        or device.revoked_at is not None
        or user is None
        or not user.active
    ):
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Invalid refresh token")

    stored.revoked_at = now
    tokens = issue_and_store(user, device, db)
    record_audit(db, user.id, "auth.refresh", "device", device.id)
    db.commit()
    return TokenResponse(
        access_token=tokens[0],
        refresh_token=tokens[1],
        access_expires_in=tokens[2],
        refresh_expires_in=tokens[3],
    )


@router.post("/auth/logout", status_code=status.HTTP_204_NO_CONTENT)
def logout(
    credentials: HTTPAuthorizationCredentials = Depends(bearer),
    user: User = Depends(get_registration_user),
    db: Session = Depends(get_db),
) -> Response:
    now = datetime.now(timezone.utc)
    claims = decode_access_token(credentials.credentials)
    device = db.scalar(
        select(Device).where(
            Device.user_id == user.id,
            Device.device_uuid == claims["device"],
        )
    )
    tokens = db.scalars(
        select(RefreshToken).where(
            RefreshToken.user_id == user.id,
            RefreshToken.device_id == (device.id if device else None),
            RefreshToken.revoked_at.is_(None),
        )
    )
    for token in tokens:
        token.revoked_at = now
    if device is not None:
        device.token_version += 1
    record_audit(db, user.id, "auth.logout", "device", device.id if device else None)
    db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.get("/auth/me", response_model=ProfileResponse)
def me(
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> ProfileResponse:
    return profile_for(user, db)


@router.post("/devices/register", response_model=DeviceRegistrationResponse)
def register_device(
    body: DeviceRegistrationRequest,
    user: User = Depends(get_registration_user),
    db: Session = Depends(get_db),
) -> DeviceRegistrationResponse:
    device = db.scalar(
        select(Device).where(Device.user_id == user.id, Device.device_uuid == body.device_id)
    )
    if device is None or device.revoked_at is not None:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Device is not active")
    device.platform = body.platform
    device.app_version = body.app_version
    record_audit(db, user.id, "device.register", "device", device.id)
    db.commit()
    return DeviceRegistrationResponse(
        device_id=device.device_uuid,
        status="ACTIVE" if device.approved_at is not None else "PENDING",
    )


@router.post("/devices/revoke", status_code=status.HTTP_204_NO_CONTENT)
def revoke_device(
    body: DeviceRevocationRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> Response:
    device = db.scalar(select(Device).where(Device.device_uuid == body.device_id))
    if device is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Device not found")
    if device.user_id != user.id and user.role != Role.SUPER_ADMIN:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Device access denied")
    now = datetime.now(timezone.utc)
    device.revoked_at = now
    for token in db.scalars(
        select(RefreshToken).where(
            RefreshToken.device_id == device.id,
            RefreshToken.revoked_at.is_(None),
        )
    ):
        token.revoked_at = now
    record_audit(db, user.id, "device.revoke", "device", device.id)
    db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.post("/admin/devices/{device_id}/approve", response_model=DeviceRegistrationResponse)
def approve_device(
    device_id: str,
    user: User = Depends(require_permission("devices.manage")),
    db: Session = Depends(get_db),
) -> DeviceRegistrationResponse:
    device = db.scalar(select(Device).where(Device.device_uuid == device_id))
    if device is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Device not found")
    if device.revoked_at is not None:
        raise HTTPException(status_code=status.HTTP_409_CONFLICT, detail="Device is revoked")
    device.approved_at = datetime.now(timezone.utc)
    record_audit(db, user.id, "device.approve", "device", device.id)
    db.commit()
    return DeviceRegistrationResponse(device_id=device.device_uuid, status="ACTIVE")


@router.get("/admin/devices")
def list_devices(
    user: User = Depends(require_permission("devices.read")),
    db: Session = Depends(get_db),
) -> list[dict]:
    devices = db.execute(
        select(Device, Employee)
        .join(User, User.id == Device.user_id)
        .outerjoin(Employee, Employee.id == User.employee_id)
        .order_by(Device.created_at.desc())
    )
    return [
        {
            "device_id": device.device_uuid,
            "user_id": str(device.user_id),
            "employee_id": str(employee.id) if employee else None,
            "employee_name": employee.full_name if employee else None,
            "display_name": device.display_name,
            "platform": device.platform,
            "app_version": device.app_version,
            "status": (
                "REVOKED"
                if device.revoked_at is not None
                else "ACTIVE"
                if device.approved_at is not None
                else "PENDING"
            ),
            "created_at": device.created_at,
        }
        for device, employee in devices
    ]


def _validate_employee_fields(
    body: EmployeeCreate,
    db: Session,
    employee_id: uuid.UUID | None = None,
    current_manager_id: uuid.UUID | None = None,
) -> None:
    if body.department_id is not None and db.get(Department, body.department_id) is None:
        raise HTTPException(status_code=400, detail="Department not found")
    if body.manager_id is not None:
        manager = db.get(Employee, body.manager_id)
        if manager is None or (
            not manager.active and body.manager_id != current_manager_id
        ):
            raise HTTPException(status_code=400, detail="Active manager not found")
        ancestors: set[uuid.UUID] = set()
        while manager is not None:
            if employee_id is not None and manager.id == employee_id:
                raise HTTPException(
                    status_code=400,
                    detail="Manager assignment would create a reporting cycle",
                )
            if manager.id in ancestors:
                raise HTTPException(
                    status_code=400,
                    detail="Manager assignment would create a reporting cycle",
                )
            ancestors.add(manager.id)
            manager = db.get(Employee, manager.manager_id) if manager.manager_id else None

    for field_name, field_value in (
        ("employee_code", body.employee_code),
        ("email", body.email),
    ):
        statement = select(Employee.id).where(getattr(Employee, field_name) == field_value)
        if employee_id is not None:
            statement = statement.where(Employee.id != employee_id)
        if db.scalar(statement) is not None:
            label = "Employee code" if field_name == "employee_code" else "Work email"
            raise HTTPException(status_code=409, detail=f"{label} already exists")


def _invalidate_employee_sessions(employee_id: uuid.UUID, db: Session) -> None:
    account = db.scalar(
        select(User).where(User.employee_id == employee_id).with_for_update()
    )
    if account is None:
        return
    now = datetime.now(timezone.utc)
    devices = db.scalars(
        select(Device).where(Device.user_id == account.id).with_for_update()
    )
    for device in devices:
        device.token_version += 1
    refresh_tokens = db.scalars(
        select(RefreshToken)
        .where(
            RefreshToken.user_id == account.id,
            RefreshToken.revoked_at.is_(None),
        )
        .with_for_update()
    )
    for token in refresh_tokens:
        token.revoked_at = now


@router.post(
    "/admin/employees",
    response_model=EmployeeResponse,
    status_code=status.HTTP_201_CREATED,
)
def create_employee(
    body: EmployeeCreate,
    user: User = Depends(require_permission("employees.manage")),
    db: Session = Depends(get_db),
) -> EmployeeResponse:
    _validate_employee_fields(body, db)
    employee = Employee(**body.model_dump())
    db.add(employee)
    try:
        db.flush()
    except IntegrityError:
        db.rollback()
        raise HTTPException(
            status_code=409,
            detail="Employee code or work email already exists",
        ) from None
    record_audit(db, user.id, "employee.create", "employee", employee.id)
    db.commit()
    return EmployeeResponse.model_validate(employee)


@router.get("/admin/employees", response_model=list[EmployeeResponse])
def list_employees(
    include_inactive: bool = False,
    user: User = Depends(require_permission("employees.read")),
    db: Session = Depends(get_db),
) -> list[EmployeeResponse]:
    if include_inactive and user.role == Role.MANAGER:
        raise HTTPException(status_code=403, detail="Inactive employee access is restricted")
    statement = select(Employee).order_by(Employee.employee_code)
    if not include_inactive:
        statement = statement.where(Employee.active.is_(True))
    if user.role == Role.MANAGER:
        if user.employee_id is None:
            return []
        statement = statement.where(Employee.manager_id == user.employee_id)
    return [
        EmployeeResponse.model_validate(employee)
        for employee in db.scalars(statement)
    ]


@router.get("/admin/employees/{employee_id}", response_model=EmployeeResponse)
def get_employee(
    employee_id: uuid.UUID,
    user: User = Depends(require_permission("employees.read")),
    db: Session = Depends(get_db),
) -> EmployeeResponse:
    employee = db.get(Employee, employee_id)
    if employee is None:
        raise HTTPException(status_code=404, detail="Employee not found")
    if user.role == Role.MANAGER and (
        not employee.active or employee.manager_id != user.employee_id
    ):
        raise HTTPException(status_code=404, detail="Employee not found")
    return EmployeeResponse.model_validate(employee)


@router.put("/admin/employees/{employee_id}", response_model=EmployeeResponse)
def update_employee(
    employee_id: uuid.UUID,
    body: EmployeeUpdate,
    user: User = Depends(require_permission("employees.manage")),
    db: Session = Depends(get_db),
) -> EmployeeResponse:
    employee = db.scalar(
        select(Employee).where(Employee.id == employee_id).with_for_update()
    )
    if employee is None:
        raise HTTPException(status_code=404, detail="Employee not found")
    _validate_employee_fields(
        body,
        db,
        employee.id,
        current_manager_id=employee.manager_id,
    )
    if employee.active and not body.active:
        has_active_reports = db.scalar(
            select(Employee.id)
            .where(
                Employee.manager_id == employee.id,
                Employee.active.is_(True),
            )
            .limit(1)
        )
        if has_active_reports is not None:
            raise HTTPException(
                status_code=409,
                detail="Reassign active direct reports before deactivating this employee",
            )
        _invalidate_employee_sessions(employee.id, db)

    changed_fields = [
        field_name
        for field_name, value in body.model_dump().items()
        if getattr(employee, field_name) != value
    ]
    for field_name, value in body.model_dump().items():
        setattr(employee, field_name, value)
    try:
        db.flush()
    except IntegrityError:
        db.rollback()
        raise HTTPException(
            status_code=409,
            detail="Employee code or work email already exists",
        ) from None
    record_audit(
        db,
        user.id,
        "employee.update",
        "employee",
        employee.id,
        {"changed_fields": changed_fields},
    )
    db.commit()
    return EmployeeResponse.model_validate(employee)


@router.delete(
    "/admin/employees/{employee_id}",
    status_code=status.HTTP_204_NO_CONTENT,
)
def deactivate_employee(
    employee_id: uuid.UUID,
    user: User = Depends(require_permission("employees.manage")),
    db: Session = Depends(get_db),
) -> Response:
    employee = db.scalar(
        select(Employee).where(Employee.id == employee_id).with_for_update()
    )
    if employee is None:
        raise HTTPException(status_code=404, detail="Employee not found")
    if not employee.active:
        return Response(status_code=status.HTTP_204_NO_CONTENT)
    has_active_reports = db.scalar(
        select(Employee.id)
        .where(
            Employee.manager_id == employee.id,
            Employee.active.is_(True),
        )
        .limit(1)
    )
    if has_active_reports is not None:
        raise HTTPException(
            status_code=409,
            detail="Reassign active direct reports before deactivating this employee",
        )
    employee.active = False
    _invalidate_employee_sessions(employee.id, db)
    record_audit(db, user.id, "employee.deactivate", "employee", employee.id)
    db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.get(
    "/admin/employees/{employee_id}/login-account",
    response_model=EmployeeLoginAccountResponse,
)
def get_employee_login_account(
    employee_id: uuid.UUID,
    user: User = Depends(require_permission("employees.manage")),
    db: Session = Depends(get_db),
) -> EmployeeLoginAccountResponse:
    employee = db.get(Employee, employee_id)
    if employee is None or (
        user.role == Role.MANAGER
        and (
            user.employee_id is None
            or employee.manager_id != user.employee_id
        )
    ):
        raise HTTPException(status_code=404, detail="Employee not found")
    account = db.scalar(select(User).where(User.employee_id == employee.id))
    return EmployeeLoginAccountResponse(
        configured=account is not None,
        username=account.username if account else None,
        role=account.role.value if account else None,
        active=account.active if account else None,
        employee_active=employee.active,
    )


@router.put(
    "/admin/employees/{employee_id}/login-account",
    response_model=EmployeeLoginAccountResponse,
)
def update_employee_login_account(
    employee_id: uuid.UUID,
    body: EmployeeLoginAccountUpdate,
    user: User = Depends(require_permission("employees.manage")),
    db: Session = Depends(get_db),
) -> EmployeeLoginAccountResponse:
    employee = db.scalar(
        select(Employee).where(Employee.id == employee_id).with_for_update()
    )
    if employee is None or (
        user.role == Role.MANAGER
        and (
            user.employee_id is None
            or employee.manager_id != user.employee_id
        )
    ):
        raise HTTPException(status_code=404, detail="Employee not found")

    account = db.scalar(
        select(User)
        .where(User.employee_id == employee.id)
        .with_for_update()
    )
    if account is not None and account.role != Role.EMPLOYEE:
        raise HTTPException(
            status_code=409,
            detail=f"Employee already has a {account.role.value} login account",
        )
    initial_password = body.password
    username_owner = select(User.id).where(func.lower(User.username) == body.username)
    if account is not None:
        username_owner = username_owner.where(User.id != account.id)
    if db.scalar(username_owner) is not None:
        raise HTTPException(status_code=409, detail="Username already exists")

    active = body.active if body.active is not None else (
        account.active if account is not None else True
    )
    if active and not employee.active and (
        account is None or not account.active
    ):
        raise HTTPException(
            status_code=409,
            detail="Reactivate the employee before enabling mobile login",
        )

    password_changed = body.password is not None
    if account is None:
        if initial_password is None:
            raise HTTPException(
                status_code=422,
                detail="Set an initial password when creating a mobile login",
            )
        account = User(
            employee_id=employee.id,
            username=body.username,
            password_hash=hash_password(initial_password),
            role=Role.EMPLOYEE,
            active=active,
        )
        db.add(account)
        action = "employee.login_account.provision"
        changed_fields = ["username", "password", "active"]
    else:
        changed_fields = []
        if account.username != body.username:
            account.username = body.username
            changed_fields.append("username")
        if account.active != active:
            account.active = active
            changed_fields.append("active")
        if password_changed:
            account.password_hash = hash_password(body.password)
            changed_fields.append("password")
        action = "employee.login_account.update"

    if changed_fields:
        if account.id is not None:
            _invalidate_employee_sessions(employee.id, db)
        record_audit(
            db,
            user.id,
            action,
            "employee",
            employee.id,
            {
                "username": body.username,
                "changed_fields": changed_fields,
                "password_reset": password_changed,
            },
        )
    try:
        db.flush()
    except IntegrityError:
        db.rollback()
        raise HTTPException(status_code=409, detail="Username already exists") from None
    db.commit()
    return EmployeeLoginAccountResponse(
        configured=True,
        username=account.username,
        role=account.role.value,
        active=account.active,
        employee_active=employee.active,
    )


@router.get("/admin/departments", response_model=list[DepartmentResponse])
def list_departments(
    user: User = Depends(require_permission("departments.read")),
    db: Session = Depends(get_db),
) -> list[DepartmentResponse]:
    from app.models import Department

    return [
        DepartmentResponse(id=department.id, name=department.name)
        for department in db.scalars(select(Department).order_by(Department.name))
    ]


@router.post(
    "/admin/departments",
    response_model=DepartmentResponse,
    status_code=status.HTTP_201_CREATED,
)
def create_department(
    body: DepartmentCreate,
    user: User = Depends(require_permission("departments.manage")),
    db: Session = Depends(get_db),
) -> DepartmentResponse:
    if db.scalar(select(Department.id).where(Department.name == body.name)):
        raise HTTPException(status_code=409, detail="Department already exists")
    department = Department(name=body.name)
    db.add(department)
    db.flush()
    record_audit(db, user.id, "department.create", "department", department.id)
    db.commit()
    return DepartmentResponse(id=department.id, name=department.name)
