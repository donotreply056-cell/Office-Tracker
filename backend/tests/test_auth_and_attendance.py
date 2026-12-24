from datetime import datetime, timezone
import hashlib
import uuid


def _attendance_attachment(client, headers, tmp_path, monkeypatch):
    from app.core.config import get_settings

    monkeypatch.setattr(get_settings(), "attachment_directory", str(tmp_path))
    content = b"\xff\xd8\xffattendance-evidence"
    attachment_id = str(uuid.uuid4())
    initiated = client.post(
        "/api/v1/attachments/initiate",
        headers=headers,
        json={
            "id": attachment_id,
            "filename": "attendance.jpg",
            "content_type": "image/jpeg",
            "purpose": "ATTENDANCE",
            "size_bytes": len(content),
            "sha256": hashlib.sha256(content).hexdigest(),
        },
    )
    assert initiated.status_code == 201
    uploaded = client.put(
        f"/api/v1/attachments/{attachment_id}/content",
        headers={**headers, "Content-Type": "image/jpeg"},
        content=content,
    )
    assert uploaded.status_code == 204
    return attachment_id


def test_login_matches_android_contract_and_refresh_rotates(client):
    response = client.post(
        "/api/v1/auth/login",
        json={"username": "employee", "password": "test-password", "device_id": "test-device"},
    )
    assert response.status_code == 200
    login = response.json()
    assert set(login) == {
        "access_token",
        "refresh_token",
        "access_expires_in",
        "refresh_expires_in",
        "profile",
    }
    assert login["profile"]["email"] == "employee@example.test"
    headers = {"Authorization": f"Bearer {login['access_token']}"}
    assert (
        client.post(
            "/api/v1/devices/register",
            headers=headers,
            json={"device_id": "test-device", "app_version": "test"},
        ).status_code
        == 200
    )
    admin = client.post(
        "/api/v1/auth/login",
        json={"username": "admin", "password": "admin-password", "device_id": "admin-device"},
    )
    assert admin.status_code == 200
    assert (
        client.post(
            "/api/v1/admin/devices/test-device/approve",
            headers={"Authorization": f"Bearer {admin.json()['access_token']}"},
        ).status_code
        == 200
    )
    refresh = client.post(
        "/api/v1/auth/refresh",
        json={"refresh_token": login["refresh_token"], "device_id": "test-device"},
    )
    assert refresh.status_code == 200
    assert refresh.json()["refresh_token"] != login["refresh_token"]
    reused = client.post(
        "/api/v1/auth/refresh",
        json={"refresh_token": login["refresh_token"], "device_id": "test-device"},
    )
    assert reused.status_code == 401


def test_attendance_requires_valid_duty_transition_and_is_idempotent(
    client, auth_headers, tmp_path, monkeypatch
):
    event_id = str(uuid.uuid4())
    sign_in = {
        "id": event_id,
        "event_type": "SIGN_IN",
        "device_timestamp": datetime.now(timezone.utc).isoformat(),
        "timezone": "Asia/Kolkata",
        "latitude": 12.9716,
        "longitude": 77.5946,
        "accuracy_m": 12,
        "attachment_id": _attendance_attachment(client, auth_headers, tmp_path, monkeypatch),
    }
    first = client.post("/api/v1/attendance/events", json=sign_in, headers=auth_headers)
    assert first.status_code == 202
    duplicate = client.post("/api/v1/attendance/events", json=sign_in, headers=auth_headers)
    assert duplicate.status_code == 202
    assert duplicate.json()["status"] == "acknowledged"
    duplicate_sign_in = dict(sign_in, id=str(uuid.uuid4()))
    assert (
        client.post(
            "/api/v1/attendance/events", json=duplicate_sign_in, headers=auth_headers
        ).status_code
        == 409
    )
    sign_out = dict(
        sign_in,
        id=str(uuid.uuid4()),
        event_type="SIGN_OUT",
        attachment_id=_attendance_attachment(client, auth_headers, tmp_path, monkeypatch),
    )
    assert (
        client.post("/api/v1/attendance/events", json=sign_out, headers=auth_headers).status_code
        == 202
    )
    admin = client.post(
        "/api/v1/auth/login",
        json={"username": "admin", "password": "admin-password", "device_id": "admin-device"},
    ).json()
    admin_headers = {"Authorization": f"Bearer {admin['access_token']}"}
    attendance = client.get("/api/v1/admin/attendance?limit=500", headers=admin_headers)
    assert attendance.status_code == 200
    employee_event = next(item for item in attendance.json() if item["id"] == event_id)
    assert employee_event["employee_name"] == "Test Employee"
    assert employee_event["employee_id"]
    detail = client.get(f"/api/v1/admin/attendance/{event_id}", headers=admin_headers)
    assert detail.status_code == 200
    assert detail.json()["employee_name"] == "Test Employee"


def test_employee_data_requires_bearer_token(client):
    assert client.get("/api/v1/auth/me").status_code == 401
    bad_login = client.post(
        "/api/v1/auth/login",
        json={"username": "employee", "password": "wrong", "device_id": "test-device"},
    )
    assert bad_login.status_code == 401


def test_new_device_is_blocked_until_admin_approval(client):
    login = client.post(
        "/api/v1/auth/login",
        json={"username": "employee", "password": "test-password", "device_id": "pending-device"},
    ).json()
    headers = {"Authorization": f"Bearer {login['access_token']}"}
    assert client.get("/api/v1/auth/me", headers=headers).status_code == 401
    registration = client.post(
        "/api/v1/devices/register",
        headers=headers,
        json={"device_id": "pending-device", "app_version": "test"},
    )
    assert registration.status_code == 200
    assert registration.json()["status"] == "PENDING"
    admin = client.post(
        "/api/v1/auth/login",
        json={"username": "admin", "password": "admin-password", "device_id": "root-device"},
    ).json()
    approval = client.post(
        "/api/v1/admin/devices/pending-device/approve",
        headers={"Authorization": f"Bearer {admin['access_token']}"},
    )
    assert approval.status_code == 200
    assert client.get("/api/v1/auth/me", headers=headers).status_code == 200


def test_only_first_super_admin_device_is_automatically_approved(client):
    first = client.post(
        "/api/v1/auth/login",
        json={"username": "admin", "password": "admin-password", "device_id": "first-device"},
    ).json()
    assert (
        client.get(
            "/api/v1/auth/me",
            headers={"Authorization": f"Bearer {first['access_token']}"},
        ).status_code
        == 200
    )
    second = client.post(
        "/api/v1/auth/login",
        json={"username": "admin", "password": "admin-password", "device_id": "second-device"},
    ).json()
    headers = {"Authorization": f"Bearer {second['access_token']}"}
    assert client.get("/api/v1/auth/me", headers=headers).status_code == 401
    registered = client.post(
        "/api/v1/devices/register",
        headers=headers,
        json={"device_id": "second-device", "app_version": "test"},
    )
    assert registered.status_code == 200
    assert registered.json()["status"] == "PENDING"


def test_admin_web_login_does_not_require_device_approval(client):
    first_mobile_login = client.post(
        "/api/v1/auth/login",
        json={
            "username": "admin",
            "password": "admin-password",
            "device_id": "admin-mobile-device",
        },
    )
    assert first_mobile_login.status_code == 200

    web_login = client.post(
        "/api/v1/auth/login",
        json={
            "username": "admin",
            "password": "admin-password",
            "device_id": "admin-web-device",
            "platform": "Web",
        },
    )
    assert web_login.status_code == 200
    tokens = web_login.json()
    headers = {"Authorization": f"Bearer {tokens['access_token']}"}
    assert client.get("/api/v1/auth/me", headers=headers).status_code == 200

    refreshed = client.post(
        "/api/v1/auth/refresh",
        json={
            "refresh_token": tokens["refresh_token"],
            "device_id": "admin-web-device",
        },
    )
    assert refreshed.status_code == 200


def test_employee_cannot_bypass_mobile_device_approval_as_web(client):
    response = client.post(
        "/api/v1/auth/login",
        json={
            "username": "employee",
            "password": "test-password",
            "device_id": "employee-web-device",
            "platform": "Web",
        },
    )
    assert response.status_code == 403


def test_logout_revokes_the_access_token(client, employee_token):
    headers = {"Authorization": f"Bearer {employee_token}"}
    another_login = client.post(
        "/api/v1/auth/login",
        json={"username": "employee", "password": "test-password", "device_id": "test-device"},
    )
    assert another_login.status_code == 200
    another_headers = {
        "Authorization": f"Bearer {another_login.json()['access_token']}"
    }
    assert client.get("/api/v1/auth/me", headers=another_headers).status_code == 200
    assert client.post("/api/v1/auth/logout", headers=headers).status_code == 204
    assert client.get("/api/v1/auth/me", headers=headers).status_code == 401
    assert client.get("/api/v1/auth/me", headers=another_headers).status_code == 401


def test_admin_finance_lists_are_role_restricted(client, employee_token):
    admin = client.post(
        "/api/v1/auth/login",
        json={"username": "admin", "password": "admin-password", "device_id": "admin-device"},
    ).json()
    admin_headers = {"Authorization": f"Bearer {admin['access_token']}"}
    for path in (
        "/api/v1/admin/expenses",
        "/api/v1/payments/queue",
        "/api/v1/admin/payments",
        "/api/v1/admin/tracking?limit=5",
    ):
        assert client.get(path, headers=admin_headers).status_code == 200
        assert client.get(path, headers={"Authorization": f"Bearer {employee_token}"}).status_code == 403


def test_admin_attendance_list_returns_empty_when_no_events(client):
    admin = client.post(
        "/api/v1/auth/login",
        json={"username": "admin", "password": "admin-password", "device_id": "admin-device"},
    ).json()
    headers = {"Authorization": f"Bearer {admin['access_token']}"}

    response = client.get("/api/v1/admin/attendance?limit=500", headers=headers)

    assert response.status_code == 200
    assert response.json() == []
