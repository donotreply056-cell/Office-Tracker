import uuid


def test_employee_mobile_login_can_be_provisioned_reset_and_disabled(client):
    from sqlalchemy import select

    from app.models import AuditLog
    from conftest import TestSession

    admin_headers = _admin_headers(client)
    employee = client.post(
        "/api/v1/admin/employees",
        headers=admin_headers,
        json=_employee_payload("EMP-MOBILE-LOGIN"),
    ).json()
    employee_id = employee["id"]
    account_url = f"/api/v1/admin/employees/{employee_id}/login-account"

    unconfigured = client.get(account_url, headers=admin_headers)
    assert unconfigured.status_code == 200
    assert unconfigured.json()["configured"] is False

    first_password = "initial-mobile-password-2026"
    provisioned = client.put(
        account_url,
        headers=admin_headers,
        json={
            "username": "Field.User",
            "password": first_password,
            "active": True,
        },
    )
    assert provisioned.status_code == 200
    assert provisioned.json() == {
        "configured": True,
        "username": "field.user",
        "role": "EMPLOYEE",
        "active": True,
        "employee_active": True,
    }
    assert first_password not in provisioned.text

    web_login = client.post(
        "/api/v1/auth/login",
        json={
            "username": "field.user",
            "password": first_password,
            "device_id": "field-user-web",
            "platform": "Web",
        },
    )
    assert web_login.status_code == 403

    mobile_login = client.post(
        "/api/v1/auth/login",
        json={
            "username": "field.user",
            "password": first_password,
            "device_id": "field-user-mobile",
        },
    )
    assert mobile_login.status_code == 200
    assert mobile_login.json()["profile"]["role"] == "EMPLOYEE"
    employee_headers = {
        "Authorization": f"Bearer {mobile_login.json()['access_token']}"
    }
    registration = client.post(
        "/api/v1/devices/register",
        headers=employee_headers,
        json={
            "device_id": "field-user-mobile",
            "app_version": "test",
        },
    )
    assert registration.status_code == 200
    assert registration.json()["status"] == "PENDING"
    approved = client.post(
        "/api/v1/admin/devices/field-user-mobile/approve",
        headers=admin_headers,
    )
    assert approved.status_code == 200
    assert client.get("/api/v1/auth/me", headers=employee_headers).status_code == 200

    replacement_password = "replacement-mobile-password-2026"
    reset = client.put(
        account_url,
        headers=admin_headers,
        json={
            "username": "field.user",
            "password": replacement_password,
            "active": True,
        },
    )
    assert reset.status_code == 200
    assert client.get("/api/v1/auth/me", headers=employee_headers).status_code == 401
    assert client.post(
        "/api/v1/auth/refresh",
        json={
            "refresh_token": mobile_login.json()["refresh_token"],
            "device_id": "field-user-mobile",
        },
    ).status_code == 401
    assert client.post(
        "/api/v1/auth/login",
        json={
            "username": "field.user",
            "password": first_password,
            "device_id": "field-user-mobile",
        },
    ).status_code == 401
    new_login = client.post(
        "/api/v1/auth/login",
        json={
            "username": "field.user",
            "password": replacement_password,
            "device_id": "field-user-mobile",
        },
    )
    assert new_login.status_code == 200
    new_headers = {"Authorization": f"Bearer {new_login.json()['access_token']}"}
    disabled = client.put(
        account_url,
        headers=admin_headers,
        json={"username": "field.user", "active": False},
    )
    assert disabled.status_code == 200
    assert disabled.json()["active"] is False
    assert client.get("/api/v1/auth/me", headers=new_headers).status_code == 401
    assert client.post(
        "/api/v1/auth/login",
        json={
            "username": "field.user",
            "password": replacement_password,
            "device_id": "field-user-another-device",
        },
    ).status_code == 401

    with TestSession() as db:
        audit_details = db.scalars(
            select(AuditLog.details).where(
                AuditLog.resource_id == uuid.UUID(employee_id),
                AuditLog.action.like("employee.login_account.%"),
            )
        )
        serialized_audit = repr(list(audit_details))
        assert first_password not in serialized_audit
        assert replacement_password not in serialized_audit


def test_admin_device_list_includes_linked_employee_identity(client):
    admin_headers = _admin_headers(client)
    employee_login = client.post(
        "/api/v1/auth/login",
        json={
            "username": "employee",
            "password": "test-password",
            "device_id": "test-device",
        },
    )
    employee_headers = {
        "Authorization": f"Bearer {employee_login.json()['access_token']}"
    }
    registered = client.post(
        "/api/v1/devices/register",
        headers=employee_headers,
        json={"device_id": "test-device", "app_version": "test"},
    )
    assert registered.status_code == 200
    approved = client.post(
        "/api/v1/admin/devices/test-device/approve",
        headers=admin_headers,
    )
    assert approved.status_code == 200

    profile = client.get("/api/v1/auth/me", headers=employee_headers).json()
    response = client.get("/api/v1/admin/devices", headers=admin_headers)

    assert response.status_code == 200
    device = next(item for item in response.json() if item["device_id"] == "test-device")
    assert device["employee_id"] == profile["id"]
    assert device["employee_name"] == profile["name"]


def test_employee_login_management_requires_employee_manage_permission(client, auth_headers):
    response = client.get(
        "/api/v1/admin/employees/"
        "00000000-0000-0000-0000-000000000001/login-account",
        headers=auth_headers,
    )
    assert response.status_code == 403


def test_employee_login_provisioning_rejects_missing_password_and_existing_admin_username(
    client,
):
    admin_headers = _admin_headers(client)
    employee = client.post(
        "/api/v1/admin/employees",
        headers=admin_headers,
        json=_employee_payload("EMP-MOBILE-VALIDATION"),
    ).json()
    account_url = (
        f"/api/v1/admin/employees/{employee['id']}/login-account"
    )

    missing_password = client.put(
        account_url,
        headers=admin_headers,
        json={"username": "new.mobile", "active": True},
    )
    assert missing_password.status_code == 422

    duplicate_username = client.put(
        account_url,
        headers=admin_headers,
        json={
            "username": "admin",
            "password": "initial-mobile-password-2026",
            "active": True,
        },
    )
    assert duplicate_username.status_code == 409
    assert client.get(account_url, headers=admin_headers).json()["configured"] is False


def _admin_headers(client):
    response = client.post(
        "/api/v1/auth/login",
        json={
            "username": "admin",
            "password": "admin-password",
            "device_id": "employee-crud-admin-device",
        },
    )
    assert response.status_code == 200
    return {"Authorization": f"Bearer {response.json()['access_token']}"}


def _employee_payload(code: str) -> dict:
    return {
        "employee_code": code,
        "full_name": f"Employee {code}",
        "email": f"{code.lower()}@example.test",
        "department_id": None,
        "manager_id": None,
    }


def test_employee_crud_soft_deactivates_and_reactivates(client):
    headers = _admin_headers(client)
    created = client.post(
        "/api/v1/admin/employees",
        headers=headers,
        json=_employee_payload("EMP-CRUD"),
    )
    assert created.status_code == 201
    employee = created.json()
    assert employee["active"] is True

    detail = client.get(
        f"/api/v1/admin/employees/{employee['id']}",
        headers=headers,
    )
    assert detail.status_code == 200
    assert detail.json()["email"] == "emp-crud@example.test"

    duplicate = client.post(
        "/api/v1/admin/employees",
        headers=headers,
        json=_employee_payload("EMP-CRUD"),
    )
    assert duplicate.status_code == 409

    update = _employee_payload("EMP-CRUD-UPDATED")
    update["full_name"] = "Updated Employee"
    updated = client.put(
        f"/api/v1/admin/employees/{employee['id']}",
        headers=headers,
        json=update,
    )
    assert updated.status_code == 200
    assert updated.json()["full_name"] == "Updated Employee"

    deleted = client.delete(
        f"/api/v1/admin/employees/{employee['id']}",
        headers=headers,
    )
    assert deleted.status_code == 204
    assert all(
        row["id"] != employee["id"]
        for row in client.get("/api/v1/admin/employees", headers=headers).json()
    )
    archived = client.get(
        "/api/v1/admin/employees?include_inactive=true",
        headers=headers,
    )
    archived_employee = next(
        row for row in archived.json() if row["id"] == employee["id"]
    )
    assert archived_employee["active"] is False

    reactivated = client.put(
        f"/api/v1/admin/employees/{employee['id']}",
        headers=headers,
        json={**update, "active": True},
    )
    assert reactivated.status_code == 200
    assert reactivated.json()["active"] is True


def test_employee_manager_cycles_and_active_reports_are_protected(client):
    headers = _admin_headers(client)
    manager = client.post(
        "/api/v1/admin/employees",
        headers=headers,
        json=_employee_payload("EMP-MANAGER"),
    ).json()
    report_payload = _employee_payload("EMP-REPORT")
    report_payload["manager_id"] = manager["id"]
    report = client.post(
        "/api/v1/admin/employees",
        headers=headers,
        json=report_payload,
    ).json()

    manager_update = _employee_payload("EMP-MANAGER")
    manager_update["manager_id"] = report["id"]
    cycle = client.put(
        f"/api/v1/admin/employees/{manager['id']}",
        headers=headers,
        json=manager_update,
    )
    assert cycle.status_code == 400

    blocked_deactivation = client.delete(
        f"/api/v1/admin/employees/{manager['id']}",
        headers=headers,
    )
    assert blocked_deactivation.status_code == 409
    assert "direct reports" in blocked_deactivation.json()["detail"]

    report_payload["manager_id"] = None
    reassigned = client.put(
        f"/api/v1/admin/employees/{report['id']}",
        headers=headers,
        json=report_payload,
    )
    assert reassigned.status_code == 200
    assert client.delete(
        f"/api/v1/admin/employees/{manager['id']}",
        headers=headers,
    ).status_code == 204


def test_deactivating_employee_revokes_existing_mobile_sessions(
    client,
):
    from app.models import Role, User
    from app.security import hash_password
    from conftest import TestSession

    admin_headers = _admin_headers(client)
    created = client.post(
        "/api/v1/admin/employees",
        headers=admin_headers,
        json=_employee_payload("EMP-SESSION"),
    )
    assert created.status_code == 201
    employee_id = uuid.UUID(created.json()["id"])
    with TestSession.begin() as db:
        db.add(
            User(
                username="crud-employee",
                password_hash=hash_password("employee-password"),
                role=Role.EMPLOYEE,
                employee_id=employee_id,
            )
        )

    login = client.post(
        "/api/v1/auth/login",
        json={
            "username": "crud-employee",
            "password": "employee-password",
            "device_id": "crud-employee-device",
        },
    )
    assert login.status_code == 200
    tokens = login.json()
    employee_headers = {"Authorization": f"Bearer {tokens['access_token']}"}
    registration = client.post(
        "/api/v1/devices/register",
        headers=employee_headers,
        json={
            "device_id": "crud-employee-device",
            "app_version": "test",
        },
    )
    assert registration.status_code == 200
    assert registration.json()["status"] == "PENDING"
    approval = client.post(
        "/api/v1/admin/devices/crud-employee-device/approve",
        headers=admin_headers,
    )
    assert approval.status_code == 200
    assert client.get("/api/v1/auth/me", headers=employee_headers).status_code == 200

    deactivated = client.delete(
        f"/api/v1/admin/employees/{employee_id}",
        headers=admin_headers,
    )
    assert deactivated.status_code == 204
    assert client.get("/api/v1/auth/me", headers=employee_headers).status_code == 401
    assert (
        client.post(
            "/api/v1/auth/refresh",
            json={
                "refresh_token": tokens["refresh_token"],
                "device_id": "crud-employee-device",
            },
        ).status_code
        == 401
    )
