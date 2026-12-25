from app.models import Employee, Role, User
from app.security import hash_password
from conftest import TestSession


def _login(client, username: str, password: str, device_id: str) -> dict:
    response = client.post(
        "/api/v1/auth/login",
        json={
            "username": username,
            "password": password,
            "device_id": device_id,
            "platform": "Web",
        },
    )
    assert response.status_code == 200
    return response.json()


def _create_access_role(client, headers: dict, name: str, permissions: list[str]) -> dict:
    response = client.post(
        "/api/v1/admin/access-control/roles",
        headers=headers,
        json={"name": name, "description": "Test role", "permissions": permissions},
    )
    assert response.status_code == 201
    return response.json()


def test_custom_role_permissions_are_enforced_and_sessions_revoked(client):
    with TestSession.begin() as db:
        db.add(
            User(
                username="hr-user",
                password_hash=hash_password("hr-password"),
                role=Role.HR_ADMIN,
            )
        )

    admin = _login(client, "admin", "admin-password", "admin-browser")
    admin_headers = {"Authorization": f"Bearer {admin['access_token']}"}
    access_role = _create_access_role(
        client,
        admin_headers,
        "Employee viewer",
        ["employees.read"],
    )
    hr = _login(client, "hr-user", "hr-password", "hr-browser")
    hr_headers = {"Authorization": f"Bearer {hr['access_token']}"}

    assigned = client.put(
        f"/api/v1/admin/access-control/users/{hr['profile']['id']}/role",
        headers=admin_headers,
        json={"access_role_id": access_role["id"]},
    )
    assert assigned.status_code == 200
    assert assigned.json()["access_role_name"] == "Employee viewer"
    assert client.get("/api/v1/admin/employees", headers=hr_headers).status_code == 401

    refreshed_login = _login(client, "hr-user", "hr-password", "hr-browser")
    custom_headers = {"Authorization": f"Bearer {refreshed_login['access_token']}"}
    assert refreshed_login["profile"]["permissions"] == ["employees.read"]
    assert client.get("/api/v1/admin/employees", headers=custom_headers).status_code == 200
    assert client.get("/api/v1/admin/departments", headers=custom_headers).status_code == 403

    updated_role = client.put(
        f"/api/v1/admin/access-control/roles/{access_role['id']}",
        headers=admin_headers,
        json={
            "name": "Department viewer",
            "description": "Updated role",
            "permissions": ["departments.read"],
        },
    )
    assert updated_role.status_code == 200
    assert updated_role.json()["name"] == "Department viewer"
    assert client.get("/api/v1/admin/employees", headers=custom_headers).status_code == 401
    updated_login = _login(client, "hr-user", "hr-password", "hr-browser")
    updated_headers = {"Authorization": f"Bearer {updated_login['access_token']}"}
    assert updated_login["profile"]["permissions"] == ["departments.read"]
    assert client.get("/api/v1/admin/employees", headers=updated_headers).status_code == 403
    assert client.get("/api/v1/admin/departments", headers=updated_headers).status_code == 200


def test_access_roles_validate_permissions_and_cannot_be_deleted_while_assigned(client):
    admin = _login(client, "admin", "admin-password", "admin-browser")
    headers = {"Authorization": f"Bearer {admin['access_token']}"}

    invalid = client.post(
        "/api/v1/admin/access-control/roles",
        headers=headers,
        json={"name": "Invalid", "permissions": ["made.up.permission"]},
    )
    assert invalid.status_code == 422

    access_role = _create_access_role(client, headers, "Reviewer", ["attendance.read"])
    with TestSession.begin() as db:
        account = db.query(User).filter_by(username="admin").one()
        protected_employee = db.query(User).filter_by(username="employee").one()
        db.add(
            User(
                username="reviewer",
                password_hash=hash_password("review-password"),
                role=Role.MANAGER,
            )
        )

    assigned_employee = client.put(
        f"/api/v1/admin/access-control/users/{protected_employee.id}/role",
        headers=headers,
        json={"access_role_id": access_role["id"]},
    )
    assert assigned_employee.status_code == 409

    with TestSession.begin() as db:
        reviewer = db.query(User).filter_by(username="reviewer").one()
        reviewer_id = reviewer.id
    assert client.put(
        f"/api/v1/admin/access-control/users/{reviewer_id}/role",
        headers=headers,
        json={"access_role_id": access_role["id"]},
    ).status_code == 200
    assert client.delete(
        f"/api/v1/admin/access-control/roles/{access_role['id']}",
        headers=headers,
    ).status_code == 409

    super_admin_assignment = client.put(
        f"/api/v1/admin/access-control/users/{account.id}/role",
        headers=headers,
        json={"access_role_id": access_role["id"]},
    )
    assert super_admin_assignment.status_code == 409

    assert client.put(
        f"/api/v1/admin/access-control/users/{reviewer_id}/role",
        headers=headers,
        json={"access_role_id": None},
    ).status_code == 200
    assert client.delete(
        f"/api/v1/admin/access-control/roles/{access_role['id']}",
        headers=headers,
    ).status_code == 204


def test_non_super_admin_cannot_manage_access_roles(client):
    with TestSession.begin() as db:
        db.add(
            User(
                username="hr-user",
                password_hash=hash_password("hr-password"),
                role=Role.HR_ADMIN,
            )
        )
    hr = _login(client, "hr-user", "hr-password", "hr-browser")
    headers = {"Authorization": f"Bearer {hr['access_token']}"}
    response = client.get("/api/v1/admin/access-control/roles", headers=headers)
    assert response.status_code == 403


def test_custom_tasks_permissions_work_without_base_role(client):
    with TestSession.begin() as db:
        db.add(
            User(
                username="task-manager",
                password_hash=hash_password("task-password"),
                role=Role.HR_ADMIN,
            )
        )

    admin = _login(client, "admin", "admin-password", "admin-browser")
    admin_headers = {"Authorization": f"Bearer {admin['access_token']}"}
    access_role = _create_access_role(
        client,
        admin_headers,
        "Task manager",
        ["tasks.manage"],
    )

    with TestSession.begin() as db:
        task_manager = db.query(User).filter_by(username="task-manager").one()
        task_manager_id = task_manager.id

    assigned = client.put(
        f"/api/v1/admin/access-control/users/{task_manager_id}/role",
        headers=admin_headers,
        json={"access_role_id": access_role["id"]},
    )
    assert assigned.status_code == 200

    task_manager_login = _login(
        client,
        "task-manager",
        "task-password",
        "task-manager-browser",
    )
    task_headers = {"Authorization": f"Bearer {task_manager_login['access_token']}"}
    assert task_manager_login["profile"]["permissions"] == ["tasks.manage", "tasks.read"]
    assert client.get("/api/v1/admin/tasks", headers=task_headers).status_code == 200

    with TestSession.begin() as db:
        employee_id = db.query(Employee).filter_by(employee_code="EMP-TEST").one().id
    created = client.post(
        "/api/v1/admin/tasks",
        headers=task_headers,
        json={
            "employee_id": str(employee_id),
            "task_date": "2026-12-25",
            "title": "Custom role task",
        },
    )
    assert created.status_code == 201
