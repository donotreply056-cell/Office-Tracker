from dataclasses import dataclass

from sqlalchemy.orm import Session

from app.models import AccessRole, Role, User


@dataclass(frozen=True)
class Permission:
    key: str
    label: str
    description: str
    group: str


PERMISSIONS = (
    Permission("access_control.manage", "Manage access control", "Create roles and assign them to users.", "Settings"),
    Permission("employees.read", "View employees", "View employee directory and profiles.", "Organization"),
    Permission("employees.manage", "Manage employees", "Create, edit, deactivate and reactivate employees.", "Organization"),
    Permission("departments.read", "View departments", "View department records.", "Organization"),
    Permission("departments.manage", "Manage departments", "Create departments.", "Organization"),
    Permission("devices.read", "View devices", "View mobile device registrations.", "Organization"),
    Permission("devices.manage", "Manage devices", "Approve mobile device registrations.", "Organization"),
    Permission("attendance.read", "View attendance", "View attendance events and correction history.", "Attendance"),
    Permission("attendance.correct", "Correct attendance", "Append audited attendance corrections.", "Attendance"),
    Permission("tracking.read", "View duty tracking", "View duty sessions, routes and GPS summaries.", "Tracking"),
    Permission("tasks.read", "View tasks", "View assigned employee day tasks.", "Tasks"),
    Permission("tasks.manage", "Manage tasks", "Assign and update employee day tasks.", "Tasks"),
    Permission("travel.approve", "Approve travel", "Approve or reject validated daily travel.", "Travel"),
    Permission("rates.read", "View reimbursement rates", "View effective-dated reimbursement rates.", "Travel"),
    Permission("rates.manage", "Manage reimbursement rates", "Create effective-dated reimbursement rates.", "Travel"),
    Permission("expenses.read", "View expenses", "Review expenses, receipts and finance reports.", "Finance"),
    Permission("expenses.approve", "Approve expenses", "Approve or reject individual employee expenses.", "Finance"),
    Permission("categories.manage", "Manage expense categories", "Create expense categories.", "Finance"),
    Permission("claims.read", "View claims", "View claims and their line-item details.", "Claims"),
    Permission("claims.manager_review", "Review manager claims", "Approve or reject claims at manager stage.", "Claims"),
    Permission("claims.accounts_review", "Review accounts claims", "Approve or reject claims at accounts stage.", "Claims"),
    Permission("payments.view", "View payments", "View payment queue and payment history.", "Finance"),
    Permission("payments.manage", "Record payments", "Record payments for approved claims.", "Finance"),
    Permission("reports.attendance", "View attendance reports", "View and export attendance reports.", "Reports"),
    Permission("reports.travel", "View travel reports", "View and export duty travel reports.", "Reports"),
    Permission("reports.petrol", "View petrol reports", "View petrol reimbursement estimates.", "Reports"),
    Permission("reports.expenses", "View expense reports", "View and export expense reports.", "Reports"),
    Permission("reports.claims", "View claims reports", "View and export claim reports.", "Reports"),
    Permission("audit.read", "View audit logs", "Review administrative and financial audit events.", "Settings"),
)

PERMISSION_BY_KEY = {permission.key: permission for permission in PERMISSIONS}
ALL_PERMISSION_KEYS = frozenset(PERMISSION_BY_KEY)
IMPLIED_PERMISSIONS = {
    "employees.manage": "employees.read",
    "departments.manage": "departments.read",
    "devices.manage": "devices.read",
    "rates.manage": "rates.read",
    "payments.manage": "payments.view",
    "tasks.manage": "tasks.read",
    "expenses.approve": "expenses.read",
    "claims.manager_review": "claims.read",
    "claims.accounts_review": "claims.read",
}


def _keys(*permissions: str) -> frozenset[str]:
    return frozenset(permissions)


DEFAULT_ROLE_PERMISSIONS: dict[Role, frozenset[str]] = {
    Role.SUPER_ADMIN: ALL_PERMISSION_KEYS,
    Role.HR_ADMIN: _keys(
        "employees.read",
        "employees.manage",
        "departments.read",
        "departments.manage",
        "devices.read",
        "devices.manage",
        "attendance.read",
        "attendance.correct",
        "tracking.read",
        "tasks.read",
        "tasks.manage",
        "travel.approve",
        "claims.read",
        "categories.manage",
        "reports.attendance",
        "reports.travel",
        "reports.petrol",
        "reports.claims",
    ),
    Role.MANAGER: _keys(
        "employees.read",
        "attendance.read",
        "attendance.correct",
        "tracking.read",
        "tasks.read",
        "tasks.manage",
        "travel.approve",
        "claims.manager_review",
        "claims.read",
        "reports.attendance",
        "reports.travel",
        "reports.petrol",
        "reports.claims",
    ),
    Role.ACCOUNTS: _keys(
        "rates.read",
        "rates.manage",
        "expenses.read",
        "expenses.approve",
        "claims.read",
        "claims.accounts_review",
        "payments.view",
        "payments.manage",
        "reports.petrol",
        "reports.expenses",
        "reports.claims",
    ),
    Role.EMPLOYEE: frozenset(),
}


def permissions_for_user(user: User, db: Session) -> frozenset[str]:
    if user.role == Role.SUPER_ADMIN:
        return DEFAULT_ROLE_PERMISSIONS[Role.SUPER_ADMIN]
    if user.access_role_id is not None:
        access_role = db.get(AccessRole, user.access_role_id)
        permissions = set(access_role.permissions) if access_role is not None else set()
    else:
        permissions = set(DEFAULT_ROLE_PERMISSIONS[user.role])
    permissions.update(
        implied
        for permission, implied in IMPLIED_PERMISSIONS.items()
        if permission in permissions
    )
    return frozenset(permissions)


def has_permission(user: User, permission: str, db: Session) -> bool:
    return permission in permissions_for_user(user, db)
