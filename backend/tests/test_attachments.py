import hashlib
import uuid
from datetime import date


def test_attachment_is_private_and_checksum_verified(client, auth_headers, tmp_path, monkeypatch):
    from app.core.config import get_settings

    monkeypatch.setattr(get_settings(), "attachment_directory", str(tmp_path))
    data = b"\xff\xd8\xffprivate-test-image"
    attachment_id = str(uuid.uuid4())
    initiate = client.post(
        "/api/v1/attachments/initiate",
        headers=auth_headers,
        json={
            "id": attachment_id,
            "filename": "..\\private.jpg",
            "content_type": "image/jpeg",
            "size_bytes": len(data),
            "sha256": hashlib.sha256(data).hexdigest(),
        },
    )
    assert initiate.status_code == 201
    upload = client.put(
        f"/api/v1/attachments/{attachment_id}/content",
        headers={**auth_headers, "Content-Type": "image/jpeg"},
        content=data,
    )
    assert upload.status_code == 204
    download = client.get(
        f"/api/v1/attachments/{attachment_id}/download",
        headers=auth_headers,
    )
    assert download.status_code == 200
    assert download.content == data

    deleted = client.delete(
        f"/api/v1/attachments/{attachment_id}",
        headers=auth_headers,
    )
    assert deleted.status_code == 204
    assert list(tmp_path.glob("*.blob")) == []
    assert (
        client.delete(
            f"/api/v1/attachments/{attachment_id}",
            headers=auth_headers,
        ).status_code
        == 204
    )


def test_attachment_cannot_be_deleted_while_referenced_by_expense(
    client,
    auth_headers,
    tmp_path,
    monkeypatch,
):
    from app.core.config import get_settings

    monkeypatch.setattr(get_settings(), "attachment_directory", str(tmp_path))
    data = b"\xff\xd8\xffprivate-test-image"
    attachment_id = str(uuid.uuid4())
    initiate = client.post(
        "/api/v1/attachments/initiate",
        headers=auth_headers,
        json={
            "id": attachment_id,
            "filename": "receipt.jpg",
            "content_type": "image/jpeg",
            "size_bytes": len(data),
            "sha256": hashlib.sha256(data).hexdigest(),
        },
    )
    assert initiate.status_code == 201
    upload = client.put(
        f"/api/v1/attachments/{attachment_id}/content",
        headers={**auth_headers, "Content-Type": "image/jpeg"},
        content=data,
    )
    assert upload.status_code == 204

    admin = client.post(
        "/api/v1/auth/login",
        json={
            "username": "admin",
            "password": "admin-password",
            "device_id": "admin-device",
        },
    ).json()
    category = client.post(
        "/api/v1/admin/expenses/categories",
        headers={"Authorization": f"Bearer {admin['access_token']}"},
        json={"name": "Parking"},
    )
    assert category.status_code == 201
    expense = client.post(
        "/api/v1/expenses",
        headers=auth_headers,
        json={
            "id": str(uuid.uuid4()),
            "spent_on": date.today().isoformat(),
            "category_id": category.json()["id"],
            "amount": "123.45",
            "currency": "INR",
            "description": "Parking",
            "payment_mode": "UPI",
            "attachment_id": attachment_id,
        },
    )
    assert expense.status_code == 201

    deleted = client.delete(
        f"/api/v1/attachments/{attachment_id}",
        headers=auth_headers,
    )

    assert deleted.status_code == 409
    assert list(tmp_path.glob("*.blob"))
