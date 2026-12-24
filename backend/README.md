# OfficeTrack API

The backend is a Python 3.12+ FastAPI service backed by PostgreSQL. It
implements the approved Phase 9 server scope only. It does not implement the
Android synchronization worker, the React admin portal, or production VPS
deployment.

## Local development with Docker Compose

From PowerShell:

```powershell
cd D:\Softwares\Office-Tracker\backend
Copy-Item .env.example .env
notepad .env
```

Replace `POSTGRES_PASSWORD` and `JWT_SECRET` in `.env` with separate,
high-entropy values. The database password used in the Compose connection URL
must be URL-safe (letters, digits, hyphens or underscores). Keep `.env`
private; it is ignored by Git.

Start PostgreSQL, the API, and the admin portal:

```powershell
docker compose up --build
```

Compose binds all ports to localhost only. It runs the initial Alembic
migration and idempotently seeds the expense categories before starting the
API. Open the admin portal at `http://localhost:8080`, check API health at
`http://127.0.0.1:8000/health`, and browse the OpenAPI UI at
`http://127.0.0.1:8000/docs`. The API allows the local admin origin; use
`localhost` (not `127.0.0.1`) for the portal.

Create the first administrator interactively (no password is supplied on the
command line):

```powershell
docker compose exec api python -m app.cli create-user --username admin --role SUPER_ADMIN
```

The first device login for a super administrator is trusted so that an
administrator can approve employee devices. An employee's first device login
returns credentials but that device remains `PENDING`; register it with
`POST /api/v1/devices/register`, then approve it through
`POST /api/v1/admin/devices/{device_id}/approve`. Protected API calls and token
refresh become available after approval. Revoke a device with
`POST /api/v1/devices/revoke`.

The admin web portal sends `platform: "Web"` during login and does not use
the mobile device-registration endpoint or require a separate approval.
Web sessions are still bound to a browser identifier for token refresh and
can be revoked by an administrator.

The Android app is not part of this Docker Compose stack; build and run it
separately using the Android instructions in the repository README.

To stop containers without removing persisted database or attachment data:

```powershell
docker compose down
```

Do not use volume deletion for routine cleanup; it permanently deletes local
database and attachment data.

## Python development and tests

With Python 3.12+ installed, from this directory:

```powershell
python -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install -e ".[dev]"
python -m pytest
```

The API tests use an isolated in-memory SQLite database and temporary
attachment storage. A PostgreSQL migration check should also be run against
an empty local database:

```powershell
python -m alembic upgrade head
```

Run the API locally after configuring `.env` and starting the Compose
database:

```powershell
python -m uvicorn app.main:app --reload
```

## HTTPS access from the Android emulator

The regular API remains HTTP for the local admin portal. For emulator
testing, create a private self-signed development CA and an HTTPS proxy:

```powershell
Set-Location D:\Softwares\Office-Tracker\backend
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\prepare-emulator-https.ps1
docker compose -f compose.yaml -f compose.emulator.yaml up -d api-https
adb reverse tcp:8443 tcp:8443
Set-Location ..\android-app
.\gradlew.bat installDebug -POFFICETRACK_API_BASE_URL=https://localhost:8443/api/v1/
```

The debug app trusts only the generated development CA in addition to system
CAs; release builds do not include this trust configuration. The private CA
and server keys live in the git-ignored `backend/.dev-certs/` directory.
Port 8443 is bound to host loopback and `adb reverse` makes it available to
the connected emulator without exposing the API to the LAN. Device
registration and approval are still required for employee data sync.

## Configuration and data

- `DATABASE_URL`: SQLAlchemy PostgreSQL URL.
- `JWT_SECRET`: required secret, at least 32 bytes; never commit it.
- `ACCESS_TOKEN_MINUTES`: defaults to 15 and is capped at 60.
- `REFRESH_TOKEN_DAYS`: defaults to 30 and is capped at 90.
- `ATTACHMENT_DIRECTORY`: defaults to `./private-attachments`.
- `MAX_ATTACHMENT_BYTES`: defaults to 15 MiB and is capped at 50 MiB.
- `CORS_ORIGINS`: JSON array of exact allowed origins; empty by default.

Attachments are stored outside the database in a private directory/volume.
Passwords are entered through a hidden prompt and stored using Argon2. The
bootstrap CLI supports user creation and category seeding; it does not create
demo accounts or production credentials.

## Current limitations

Android authentication currently ignores the device registration `status`;
Android must surface the pending-approval state before this backend can be
used end-to-end. TLS termination, rate limiting, backup/restore, monitoring,
retention/deletion, and production deployment are later work and are required
before public exposure.
