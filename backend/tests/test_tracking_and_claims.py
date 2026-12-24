from datetime import datetime, timedelta, timezone
from decimal import Decimal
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


def _sign_in(client, headers, tmp_path, monkeypatch, device_timestamp=None):
    response = client.post(
        "/api/v1/attendance/events",
        headers=headers,
        json={
            "id": str(uuid.uuid4()),
            "event_type": "SIGN_IN",
            "device_timestamp": (
                device_timestamp or datetime.now(timezone.utc)
            ).isoformat(),
            "timezone": "Asia/Kolkata",
            "latitude": 12.9716,
            "longitude": 77.5946,
            "accuracy_m": 10,
            "attachment_id": _attendance_attachment(client, headers, tmp_path, monkeypatch),
        },
    )
    assert response.status_code == 202


def test_tracking_requires_active_duty_and_batch_acknowledges_duplicate(
    client, auth_headers, tmp_path, monkeypatch
):
    session_id = str(uuid.uuid4())
    session_body = {
        "id": session_id,
        "started_at": datetime.now(timezone.utc).isoformat(),
    }
    assert (
        client.post("/api/v1/tracking/sessions", json=session_body, headers=auth_headers).status_code
        == 409
    )
    _sign_in(client, auth_headers, tmp_path, monkeypatch)
    session_body["started_at"] = datetime.now(timezone.utc).isoformat()
    assert (
        client.post("/api/v1/tracking/sessions", json=session_body, headers=auth_headers).status_code
        == 201
    )
    point = {
        "id": str(uuid.uuid4()),
        "sequence_number": 1,
        "recorded_at": datetime.now(timezone.utc).isoformat(),
        "latitude": 12.9716,
        "longitude": 77.5946,
        "accuracy_m": 10,
    }
    url = f"/api/v1/tracking/sessions/{session_id}/locations/batch"
    first = client.post(url, json={"locations": [point]}, headers=auth_headers)
    assert first.status_code == 200
    again = client.post(url, json={"locations": [point]}, headers=auth_headers)
    assert again.status_code == 200
    assert again.json()["results"][0]["status"] == "acknowledged"


def test_admin_tracking_includes_linked_employee_identity(
    client, auth_headers, tmp_path, monkeypatch
):
    _sign_in(client, auth_headers, tmp_path, monkeypatch)
    session_id = str(uuid.uuid4())
    created = client.post(
        "/api/v1/tracking/sessions",
        headers=auth_headers,
        json={"id": session_id, "started_at": datetime.now(timezone.utc).isoformat()},
    )
    assert created.status_code == 201

    profile = client.get("/api/v1/auth/me", headers=auth_headers).json()
    admin = client.post(
        "/api/v1/auth/login",
        json={
            "username": "admin",
            "password": "admin-password",
            "device_id": "admin-device",
        },
    ).json()
    admin_headers = {"Authorization": f"Bearer {admin['access_token']}"}

    history = client.get("/api/v1/admin/tracking?limit=200", headers=admin_headers)
    active = client.get("/api/v1/admin/tracking/active", headers=admin_headers)
    assert history.status_code == 200
    assert active.status_code == 200
    for sessions in (history.json(), active.json()):
        session = next(item for item in sessions if item["id"] == session_id)
        assert session["employee_id"] == profile["id"]
        assert session["employee_name"] == profile["name"]


def test_out_of_order_gps_batches_recalculate_server_distance(
    client, auth_headers, tmp_path, monkeypatch
):
    _sign_in(client, auth_headers, tmp_path, monkeypatch)
    started_at = datetime.now(timezone.utc)
    session_id = str(uuid.uuid4())
    assert (
        client.post(
            "/api/v1/tracking/sessions",
            headers=auth_headers,
            json={"id": session_id, "started_at": started_at.isoformat()},
        ).status_code
        == 201
    )
    base = datetime.now(timezone.utc)
    first = {
        "id": str(uuid.uuid4()),
        "sequence_number": 1,
        "recorded_at": base.isoformat(),
        "latitude": 12.9716,
        "longitude": 77.5946,
        "accuracy_m": 10,
    }
    second = {
        "id": str(uuid.uuid4()),
        "sequence_number": 2,
        "recorded_at": (base.replace(microsecond=0) + timedelta(seconds=60)).isoformat(),
        "latitude": 12.9726,
        "longitude": 77.5946,
        "accuracy_m": 10,
    }
    url = f"/api/v1/tracking/sessions/{session_id}/locations/batch"
    assert (
        client.post(url, json={"locations": [second]}, headers=auth_headers).status_code
        == 200
    )
    assert (
        client.post(url, json={"locations": [first]}, headers=auth_headers).status_code
        == 200
    )
    history = client.get("/api/v1/tracking/my-history", headers=auth_headers)
    session = next(item for item in history.json() if item["id"] == session_id)
    distance_km = Decimal(str(session["validated_distance_km"]))
    assert Decimal("0.1") < distance_km < Decimal("0.12")


def test_claim_submission_rejects_empty_claim(client, auth_headers):
    claim_id = str(uuid.uuid4())
    response = client.post(
        "/api/v1/claims",
        headers=auth_headers,
        json={"id": claim_id, "claim_month": 12, "claim_year": 2026},
    )
    assert response.status_code == 201
    submitted = client.post(
        f"/api/v1/claims/{claim_id}/submit",
        headers=auth_headers,
    )
    assert submitted.status_code == 400


def test_server_travel_approval_is_snapshotted_into_monthly_claim(
    client,
    auth_headers,
    tmp_path,
    monkeypatch,
):
    started_at = datetime.now(timezone.utc) - timedelta(minutes=3)
    _sign_in(
        client,
        auth_headers,
        tmp_path,
        monkeypatch,
        device_timestamp=started_at - timedelta(seconds=10),
    )
    session_id = str(uuid.uuid4())
    created = client.post(
        "/api/v1/tracking/sessions",
        headers=auth_headers,
        json={"id": session_id, "started_at": started_at.isoformat()},
    )
    assert created.status_code == 201

    base = started_at + timedelta(seconds=30)
    points = [
        {
            "id": str(uuid.uuid4()),
            "sequence_number": 1,
            "recorded_at": base.isoformat(),
            "latitude": 12.9716,
            "longitude": 77.5946,
            "accuracy_m": 10,
        },
        {
            "id": str(uuid.uuid4()),
            "sequence_number": 2,
            "recorded_at": (base + timedelta(seconds=60)).isoformat(),
            "latitude": 12.9726,
            "longitude": 77.5946,
            "accuracy_m": 10,
        },
        {
            "id": str(uuid.uuid4()),
            "sequence_number": 3,
            "recorded_at": (base + timedelta(seconds=120)).isoformat(),
            "latitude": 12.9736,
            "longitude": 77.5946,
            "accuracy_m": 10,
        },
    ]
    uploaded = client.post(
        f"/api/v1/tracking/sessions/{session_id}/locations/batch",
        headers=auth_headers,
        json={"locations": points},
    )
    assert uploaded.status_code == 200
    assert [item["status"] for item in uploaded.json()["results"]] == [
        "accepted",
        "accepted",
        "accepted",
    ]
    closed = client.post(
        f"/api/v1/tracking/sessions/{session_id}/close",
        headers=auth_headers,
        json={"ended_at": (base + timedelta(seconds=90)).isoformat()},
    )
    assert closed.status_code == 200
    assert Decimal(str(closed.json()["validated_distance_km"])) > Decimal("0.1")

    from conftest import TestSession
    from sqlalchemy import select
    from app.models import DailyTravelSummary, GPSLocation, TrackingSession

    with TestSession() as db:
        stored_summary = db.query(DailyTravelSummary).one()
        assert stored_summary.validated_distance_km > Decimal("0.1")
        stored_session = db.get(TrackingSession, uuid.UUID(session_id))
        assert stored_session.ended_at is not None
        ended_at = stored_session.ended_at
        if ended_at.tzinfo is None:
            ended_at = ended_at.replace(tzinfo=timezone.utc)
        assert ended_at == base + timedelta(seconds=90)
        late_session_point = db.scalar(
            select(GPSLocation).where(
                GPSLocation.session_id == uuid.UUID(session_id),
                GPSLocation.sequence_number == 3,
            )
        )
        assert late_session_point.excluded_reason == "invalid_timestamp"

    late_point = client.post(
        f"/api/v1/tracking/sessions/{session_id}/locations/batch",
        headers=auth_headers,
        json={
            "locations": [
                {
                    "id": str(uuid.uuid4()),
                    "sequence_number": 4,
                    "recorded_at": datetime.now(timezone.utc).isoformat(),
                    "latitude": 12.9736,
                    "longitude": 77.5946,
                    "accuracy_m": 10,
                }
            ]
        },
    )
    assert late_point.status_code == 200
    assert late_point.json()["results"][0]["excluded_reason"] == "invalid_timestamp"

    admin = client.post(
        "/api/v1/auth/login",
        json={
            "username": "admin",
            "password": "admin-password",
            "device_id": "admin-device",
        },
    ).json()
    admin_headers = {"Authorization": f"Bearer {admin['access_token']}"}
    queue = client.get("/api/v1/approvals/travel-queue", headers=admin_headers)
    assert queue.status_code == 200
    summary = queue.json()[0]["summary"]
    assert Decimal(str(summary["validated_distance_km"])) > Decimal("0.1")

    rate = client.post(
        "/api/v1/admin/reimbursement-rates",
        headers=admin_headers,
        json={
            "rate_per_km": "12.3456",
            "currency": "INR",
            "effective_from": started_at.date().isoformat(),
        },
    )
    assert rate.status_code == 201
    decision = client.post(
        f"/api/v1/travel/summaries/{summary['id']}/manager-decision",
        headers=admin_headers,
        json={"decision": "APPROVED", "approved_distance_km": "0.100"},
    )
    assert decision.status_code == 200
    assert decision.json()["approval_status"] == "APPROVED"
    assert decision.json()["amount"] == "1.23"

    approved = client.get(
        "/api/v1/travel/my-approved-summaries",
        headers=auth_headers,
    )
    assert approved.status_code == 200
    assert approved.json()[0]["id"] == summary["id"]
    claim_id = str(uuid.uuid4())
    claim = client.post(
        "/api/v1/claims",
        headers=auth_headers,
        json={
            "id": claim_id,
            "claim_month": started_at.month,
            "claim_year": started_at.year,
            "items": [
                {
                    "description": "Untrusted client value",
                    "amount": "9999.99",
                    "currency": "INR",
                    "travel_summary_id": summary["id"],
                }
            ],
        },
    )
    assert claim.status_code == 201
    assert claim.json()["total_amount"] == "1.23"
    items = client.get(f"/api/v1/claims/{claim_id}/items", headers=auth_headers)
    assert items.status_code == 200
    assert items.json()[0]["travel_summary_id"] == summary["id"]
    assert items.json()[0]["snapshot"]["rate_per_km"] == "12.3456"

    submitted = client.post(
        f"/api/v1/claims/{claim_id}/submit",
        headers=auth_headers,
    )
    assert submitted.status_code == 200
    rejected = client.post(
        f"/api/v1/claims/{claim_id}/manager-decision",
        headers=admin_headers,
        json={"decision": "REJECTED", "comment": "Please attach the travel log."},
    )
    assert rejected.status_code == 200
    assert rejected.json()["rejection_comment"] == "Please attach the travel log."


def test_same_day_sessions_aggregate_until_travel_is_claimed(
    client, auth_headers, tmp_path, monkeypatch
):
    started_at = datetime.now(timezone.utc) - timedelta(minutes=20)
    _sign_in(
        client,
        auth_headers,
        tmp_path,
        monkeypatch,
        device_timestamp=started_at - timedelta(seconds=10),
    )

    def create_session(session_start: datetime) -> str:
        session_id = str(uuid.uuid4())
        created = client.post(
            "/api/v1/tracking/sessions",
            headers=auth_headers,
            json={"id": session_id, "started_at": session_start.isoformat()},
        )
        assert created.status_code == 201
        return session_id

    def upload_route(session_id: str, session_start: datetime) -> None:
        points = [
            {
                "id": str(uuid.uuid4()),
                "sequence_number": sequence,
                "recorded_at": (session_start + timedelta(seconds=sequence * 30)).isoformat(),
                "latitude": 12.9716 + (sequence - 1) * 0.001,
                "longitude": 77.5946,
                "accuracy_m": 10,
            }
            for sequence in (1, 2)
        ]
        uploaded = client.post(
            f"/api/v1/tracking/sessions/{session_id}/locations/batch",
            headers=auth_headers,
            json={"locations": points},
        )
        assert uploaded.status_code == 200
        assert [item["status"] for item in uploaded.json()["results"]] == [
            "accepted",
            "accepted",
        ]

    first_start = started_at
    first_session = create_session(first_start)
    upload_route(first_session, first_start)
    assert client.post(
        f"/api/v1/tracking/sessions/{first_session}/close",
        headers=auth_headers,
        json={"ended_at": (first_start + timedelta(minutes=2)).isoformat()},
    ).status_code == 200

    admin = client.post(
        "/api/v1/auth/login",
        json={
            "username": "admin",
            "password": "admin-password",
            "device_id": "admin-device",
        },
    ).json()
    admin_headers = {"Authorization": f"Bearer {admin['access_token']}"}
    queue = client.get("/api/v1/approvals/travel-queue", headers=admin_headers)
    summary = queue.json()[0]["summary"]
    first_distance = Decimal(str(summary["validated_distance_km"]))
    assert first_distance > Decimal("0")
    rate = client.post(
        "/api/v1/admin/reimbursement-rates",
        headers=admin_headers,
        json={
            "rate_per_km": "12.3456",
            "currency": "INR",
            "effective_from": first_start.date().isoformat(),
        },
    )
    assert rate.status_code == 201
    decision = client.post(
        f"/api/v1/travel/summaries/{summary['id']}/manager-decision",
        headers=admin_headers,
        json={"decision": "APPROVED", "approved_distance_km": str(first_distance)},
    )
    assert decision.status_code == 200

    second_start = first_start + timedelta(minutes=5)
    second_session = create_session(second_start)
    upload_route(second_session, second_start)
    claim_payload = {
        "id": str(uuid.uuid4()),
        "claim_month": first_start.month,
        "claim_year": first_start.year,
        "items": [
            {
                "description": "Travel",
                "amount": "1.00",
                "currency": "INR",
                "travel_summary_id": summary["id"],
            }
        ],
    }
    while_open = client.post(
        "/api/v1/claims",
        headers=auth_headers,
        json=claim_payload,
    )
    assert while_open.status_code == 409
    assert "tracking session is open" in while_open.json()["detail"]

    assert client.post(
        f"/api/v1/tracking/sessions/{second_session}/close",
        headers=auth_headers,
        json={"ended_at": (second_start + timedelta(minutes=2)).isoformat()},
    ).status_code == 200
    queue = client.get("/api/v1/approvals/travel-queue", headers=admin_headers)
    summary = queue.json()[0]["summary"]
    combined_distance = Decimal(str(summary["validated_distance_km"]))
    assert combined_distance > first_distance
    assert summary["approval_status"] == "PENDING"

    decision = client.post(
        f"/api/v1/travel/summaries/{summary['id']}/manager-decision",
        headers=admin_headers,
        json={
            "decision": "APPROVED",
            "approved_distance_km": str(combined_distance),
        },
    )
    assert decision.status_code == 200
    claim_payload["id"] = str(uuid.uuid4())
    claimed = client.post("/api/v1/claims", headers=auth_headers, json=claim_payload)
    assert claimed.status_code == 201

    third_start = first_start + timedelta(minutes=10)
    third_session = create_session(third_start)
    third_point = {
        "id": str(uuid.uuid4()),
        "sequence_number": 1,
        "recorded_at": (third_start + timedelta(seconds=30)).isoformat(),
        "latitude": 12.9716,
        "longitude": 77.5946,
        "accuracy_m": 10,
    }
    after_claim = client.post(
        f"/api/v1/tracking/sessions/{third_session}/locations/batch",
        headers=auth_headers,
        json={"locations": [third_point]},
    )
    assert after_claim.status_code == 200
    assert after_claim.json()["results"][0]["excluded_reason"] == "travel_summary_finalized"
    assert client.post(
        f"/api/v1/tracking/sessions/{third_session}/close",
        headers=auth_headers,
        json={"ended_at": (third_start + timedelta(minutes=2)).isoformat()},
    ).status_code == 200
