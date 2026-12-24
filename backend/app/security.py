import hashlib
import secrets
import uuid
from datetime import datetime, timedelta, timezone

import jwt
from argon2 import PasswordHasher
from argon2.exceptions import InvalidHashError, VerifyMismatchError

from app.core.config import get_settings


password_hasher = PasswordHasher()
JWT_ALGORITHM = "HS256"


def hash_password(password: str) -> str:
    return password_hasher.hash(password)


def verify_password(password: str, password_hash: str) -> bool:
    try:
        return password_hasher.verify(password_hash, password)
    except (InvalidHashError, VerifyMismatchError):
        return False


def issue_tokens(
    user_id: uuid.UUID, device_id: str, token_version: int
) -> tuple[str, str, datetime]:
    settings = get_settings()
    now = datetime.now(timezone.utc)
    access_expiry = now + timedelta(minutes=settings.access_token_minutes)
    refresh_expiry = now + timedelta(days=settings.refresh_token_days)
    key = settings.jwt_secret.get_secret_value()
    access = jwt.encode(
        {
            "sub": str(user_id),
            "device": device_id,
            "ver": token_version,
            "type": "access",
            "iat": now,
            "exp": access_expiry,
            "jti": str(uuid.uuid4()),
        },
        key,
        algorithm=JWT_ALGORITHM,
    )
    refresh = secrets.token_urlsafe(48)
    return access, refresh, refresh_expiry


def decode_access_token(token: str) -> dict:
    return jwt.decode(
        token,
        get_settings().jwt_secret.get_secret_value(),
        algorithms=[JWT_ALGORITHM],
        options={"require": ["sub", "device", "type", "exp", "jti", "ver"]},
    )


def refresh_token_hash(token: str) -> str:
    return hashlib.sha256(token.encode("utf-8")).hexdigest()
