import os

os.environ.setdefault("DATABASE_URL", "sqlite+pysqlite:///:memory:")
os.environ.setdefault("JWT_SECRET", "test-only-secret-that-is-long-enough-123456")
os.environ.setdefault("ATTACHMENT_DIRECTORY", "./test-private-attachments")

import pytest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine
from sqlalchemy.orm import sessionmaker
from sqlalchemy.pool import StaticPool

from app.db import Base, get_db
from app.main import app
from app.models import Employee, Role, User
from app.security import hash_password


engine = create_engine(
    "sqlite+pysqlite:///:memory:",
    connect_args={"check_same_thread": False},
    poolclass=StaticPool,
)
TestSession = sessionmaker(bind=engine, autoflush=False, expire_on_commit=False)


def override_get_db():
    with TestSession() as session:
        yield session


app.dependency_overrides[get_db] = override_get_db


@pytest.fixture
def client():
    Base.metadata.create_all(bind=engine)
    with TestSession.begin() as db:
        employee = Employee(
            employee_code="EMP-TEST",
            full_name="Test Employee",
            email="employee@example.test",
        )
        db.add(employee)
        db.flush()
        employee_user = User(
            username="employee",
            password_hash=hash_password("test-password"),
            role=Role.EMPLOYEE,
            employee_id=employee.id,
        )
        admin = User(
            username="admin",
            password_hash=hash_password("admin-password"),
            role=Role.SUPER_ADMIN,
        )
        db.add_all([employee_user, admin])
    with TestClient(app) as test_client:
        yield test_client
    app.dependency_overrides.clear()
    app.dependency_overrides[get_db] = override_get_db
    Base.metadata.drop_all(bind=engine)


@pytest.fixture
def employee_token(client):
    response = client.post(
        "/api/v1/auth/login",
        json={"username": "employee", "password": "test-password", "device_id": "test-device"},
    )
    assert response.status_code == 200
    headers = {"Authorization": f"Bearer {response.json()['access_token']}"}
    registration = client.post(
        "/api/v1/devices/register",
        headers=headers,
        json={"device_id": "test-device", "app_version": "test"},
    )
    assert registration.status_code == 200
    admin = client.post(
        "/api/v1/auth/login",
        json={"username": "admin", "password": "admin-password", "device_id": "admin-device"},
    )
    assert admin.status_code == 200
    admin_headers = {"Authorization": f"Bearer {admin.json()['access_token']}"}
    approved = client.post(
        "/api/v1/admin/devices/test-device/approve",
        headers=admin_headers,
    )
    assert approved.status_code == 200
    return response.json()["access_token"]


@pytest.fixture
def auth_headers(employee_token):
    return {"Authorization": f"Bearer {employee_token}"}


@pytest.fixture
def accounts_headers(client):
    with TestSession.begin() as db:
        db.add(
            User(
                username="accounts",
                password_hash=hash_password("accounts-password"),
                role=Role.ACCOUNTS,
            )
        )
    response = client.post(
        "/api/v1/auth/login",
        json={
            "username": "accounts",
            "password": "accounts-password",
            "device_id": "accounts-web-device",
            "platform": "Web",
        },
    )
    assert response.status_code == 200
    return {"Authorization": f"Bearer {response.json()['access_token']}"}
