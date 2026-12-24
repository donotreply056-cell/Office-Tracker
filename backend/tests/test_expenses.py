from datetime import date
from decimal import Decimal
import uuid


def _category_id(client):
    admin_headers = _admin_headers(client)
    response = client.post(
        "/api/v1/admin/expenses/categories",
        headers=admin_headers,
        json={"name": "Parking"},
    )
    assert response.status_code == 201
    return response.json()["id"]


def _admin_headers(client):
    admin = client.post(
        "/api/v1/auth/login",
        json={
            "username": "admin",
            "password": "admin-password",
            "device_id": "admin-device",
        },
    ).json()
    return {"Authorization": f"Bearer {admin['access_token']}"}


def _create_expense(client, auth_headers, category_id):
    expense_id = str(uuid.uuid4())
    response = client.post(
        "/api/v1/expenses",
        headers=auth_headers,
        json={
            "id": expense_id,
            "spent_on": date.today().isoformat(),
            "category_id": category_id,
            "amount": str(Decimal("123.45")),
            "currency": "INR",
            "description": "Parking",
            "payment_mode": "UPI",
        },
    )
    assert response.status_code == 201
    return expense_id


def _decide_expense(client, headers, expense_id, decision, comment=""):
    return client.post(
        f"/api/v1/admin/expenses/{expense_id}/decision",
        headers=headers,
        json={"decision": decision, "comment": comment},
    )


def test_employee_can_delete_an_unclaimed_draft(client, auth_headers):
    category_id = _category_id(client)
    expense_id = _create_expense(client, auth_headers, category_id)

    deleted = client.delete(
        f"/api/v1/expenses/{expense_id}",
        headers=auth_headers,
    )

    assert deleted.status_code == 204
    assert client.get("/api/v1/expenses/my-expenses", headers=auth_headers).json() == []
    assert (
        client.delete(f"/api/v1/expenses/{expense_id}", headers=auth_headers).status_code
        == 204
    )


def test_employee_cannot_delete_an_expense_already_in_a_claim(client, auth_headers):
    category_id = _category_id(client)
    expense_id = _create_expense(client, auth_headers, category_id)
    approved = _decide_expense(
        client,
        _admin_headers(client),
        expense_id,
        "APPROVED",
    )
    assert approved.status_code == 200
    today = date.today()
    claim = client.post(
        "/api/v1/claims",
        headers=auth_headers,
        json={
            "id": str(uuid.uuid4()),
            "claim_month": today.month,
            "claim_year": today.year,
            "items": [
                {
                    "expense_id": expense_id,
                    "description": "Parking",
                    "amount": "123.45",
                    "currency": "INR",
                }
            ],
        },
    )
    assert claim.status_code == 201

    deleted = client.delete(
        f"/api/v1/expenses/{expense_id}",
        headers=auth_headers,
    )

    assert deleted.status_code == 409


def test_accounts_can_approve_expense_for_monthly_claim(
    client,
    auth_headers,
    accounts_headers,
):
    category_id = _category_id(client)
    expense_id = _create_expense(client, auth_headers, category_id)

    decision = _decide_expense(
        client,
        accounts_headers,
        expense_id,
        "APPROVED",
    )

    assert decision.status_code == 200
    assert decision.json()["approval_status"] == "APPROVED"
    assert decision.json()["approved_by_id"]
    assert decision.json()["approved_at"]
    assert decision.json()["rejection_comment"] is None
    today = date.today()
    claim = client.post(
        "/api/v1/claims",
        headers=auth_headers,
        json={
            "id": str(uuid.uuid4()),
            "claim_month": today.month,
            "claim_year": today.year,
            "items": [
                {
                    "expense_id": expense_id,
                    "description": "Untrusted amount",
                    "amount": "9999.99",
                    "currency": "INR",
                }
            ],
        },
    )
    assert claim.status_code == 201
    assert claim.json()["total_amount"] == "123.45"


def test_pending_expense_cannot_be_added_to_monthly_claim(
    client,
    auth_headers,
):
    category_id = _category_id(client)
    expense_id = _create_expense(client, auth_headers, category_id)
    listed = client.get(
        "/api/v1/admin/expenses",
        headers=_admin_headers(client),
    )

    assert listed.status_code == 200
    assert next(row for row in listed.json() if row["id"] == expense_id)[
        "approval_status"
    ] == "PENDING"
    today = date.today()
    claim = client.post(
        "/api/v1/claims",
        headers=auth_headers,
        json={
            "id": str(uuid.uuid4()),
            "claim_month": today.month,
            "claim_year": today.year,
            "items": [
                {
                    "expense_id": expense_id,
                    "description": "Parking",
                    "amount": "123.45",
                    "currency": "INR",
                }
            ],
        },
    )
    assert claim.status_code == 409
    assert "approved" in claim.json()["detail"]


def test_admin_expenses_can_filter_approved_history(client, auth_headers):
    category_id = _category_id(client)
    approved_id = _create_expense(client, auth_headers, category_id)
    pending_id = _create_expense(client, auth_headers, category_id)
    approved = _decide_expense(
        client,
        _admin_headers(client),
        approved_id,
        "APPROVED",
    )
    assert approved.status_code == 200

    response = client.get(
        "/api/v1/admin/expenses?approval_status=APPROVED&limit=500",
        headers=_admin_headers(client),
    )

    assert response.status_code == 200
    assert [expense["id"] for expense in response.json()] == [approved_id]
    assert response.json()[0]["approval_status"] == "APPROVED"
    assert pending_id not in {expense["id"] for expense in response.json()}


def test_rejected_expense_requires_reason_and_edit_returns_to_pending(
    client,
    auth_headers,
    accounts_headers,
):
    category_id = _category_id(client)
    expense_id = _create_expense(client, auth_headers, category_id)
    rejection = _decide_expense(
        client,
        accounts_headers,
        expense_id,
        "REJECTED",
    )
    assert rejection.status_code == 422

    rejection = _decide_expense(
        client,
        accounts_headers,
        expense_id,
        "REJECTED",
        "Receipt details are unclear",
    )
    assert rejection.status_code == 200
    assert rejection.json()["approval_status"] == "REJECTED"
    assert rejection.json()["rejection_comment"] == "Receipt details are unclear"

    updated = client.put(
        f"/api/v1/expenses/{expense_id}",
        headers=auth_headers,
        json={
            "spent_on": date.today().isoformat(),
            "category_id": category_id,
            "amount": "123.45",
            "currency": "INR",
            "description": "Corrected parking",
            "payment_mode": "UPI",
            "attachment_id": None,
        },
    )
    assert updated.status_code == 200
    assert updated.json()["approval_status"] == "PENDING"
    assert updated.json()["approved_by_id"] is None
    assert updated.json()["approved_at"] is None
    assert updated.json()["rejection_comment"] is None


def test_employee_cannot_approve_expense(client, auth_headers):
    category_id = _category_id(client)
    expense_id = _create_expense(client, auth_headers, category_id)

    response = _decide_expense(
        client,
        auth_headers,
        expense_id,
        "APPROVED",
    )

    assert response.status_code == 403
