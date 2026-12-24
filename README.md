# OfficeTrack

OfficeTrack is an offline-first employee field-operations platform for
attendance, duty-time travel, mileage and expenses. The Android application
is the first development priority.

## Current status

Android Phases 0-8 are implemented. Physical-device GPS/camera validation
and live authenticated Android/API synchronization remain pending. Phase 9
FastAPI and the user-approved Phase 10 React admin portal are implemented;
backend tests, PostgreSQL migration round-trip, and admin tests/build/lint
have passed locally. Phase 11 deployment and release remain deferred.

The Android application currently contains:

- a single `app` module with Material 3 Compose navigation;
- login, dashboard, attendance, travel, expenses, claims, profile, settings,
  sync status and more screens;
- ViewModels with immutable UI state and interface-based repositories;
- reusable loading, empty and error components;
- typed Retrofit authentication and device-registration APIs;
- Android Keystore-backed secure token storage;
- generated installation UUID and 30-day offline session grace;
- access-token interception and refresh-on-401 handling;
- logout and device-revoke flows;
- Room entities, DAOs, database provider and repository;
- Room-backed offline claim drafts, approved-travel snapshots, claim status
  and payment-history caching;
- integer minor-unit claim totals, currency validation and dependency-ordered
  claim submission after expense synchronization;
- explicit tracking-session close synchronization after all queued GPS
  records are acknowledged;
- Room-backed expense drafts, configurable category cache, integer minor-unit
  amounts and durable expense/receipt sync queue;
- authenticated refresh of server expenses into Room without overwriting
  unsynchronized local drafts; approved remote expenses are claim candidates;
- Accounts/Super Admin expense approval with rejection reasons; only approved
  expenses are available for employee monthly claims;
- rear-camera receipt capture with private file storage and monthly filters;
- explicit Room migrations through schema version 4 and schema export;
- durable sync queue and private attachment metadata;
- white-and-emerald dashboard and attendance UI with compact floating navigation and full-screen camera framing;
- CameraX front-camera capture with runtime permission handling;
- one-shot Fused Location Provider acquisition and accuracy display;
- sign-in/sign-out state validation;
- private attendance photo storage and SHA-256 checksum metadata;
- atomic Room attendance + attachment + queue transaction;
- duty-only foreground location service and visible notification;
- 30-second/50-metre location sampling;
- GPS quality validation, gap detection and Haversine provisional distance;
- Room GPS persistence with sequence numbers and sync queue entries;
- route history and GPS point display;
- interrupted-session recovery from persisted active state;
- unit and connected Compose UI tests;
- reproducible Gradle and Kotlin configuration;
- project architecture, roadmap and security/privacy documentation.

Phase 6 adds connected-network WorkManager synchronization with retries,
server-acknowledged Room status, checksum-verified private attendance photo
uploads, attendance event sync, tracking session sync and bounded GPS batches.
The sync screen reports pending and failed counts with recent failure reasons,
and Sync now requeues failed records for an explicit retry. Expense approvals
and server expenses refresh into Room without replacing unsynchronized drafts;
submitted expenses remain locked. Claims remain local drafts until server
acknowledgement; server submission locks the financial snapshot.

The backend exposes a versioned FastAPI API, PostgreSQL/SQLAlchemy models,
an initial Alembic migration, Argon2/JWT authentication, device approval,
attendance, duty GPS batch processing, private attachments, expense and claim
workflows, reports and audit logs. See [backend/README.md](backend/README.md)
for local startup and tests, and [docs/API_CONTRACT.md](docs/API_CONTRACT.md)
for current request and response behavior. The admin portal includes employee
create/read/update, history-preserving deactivation/reactivation, and mobile
login provisioning/password reset/disablement, plus individual expense
approval, a manager-scoped travel approval queue and server-submitted
decisions. Mobile login accounts use
Argon2-hashed passwords and still require device registration and approval.
Super administrators can configure custom permission roles and assign them to
existing HR, manager and accounts users from the portal's separate
**Settings → Access control** menu; the API enforces those permissions.

New employee mobile devices remain pending until an administrator approves them;
sync remains queued until the device is active. The local Docker Compose stack
for PostgreSQL, the API and admin portal is documented in
[backend/README.md](backend/README.md). Production VPS configuration remains
deferred. Emulator HTTPS testing uses a loopback-only proxy, a local
development CA and a debug-only trust configuration; setup is documented in
[backend/README.md](backend/README.md). Physical-device screen-lock, battery and manufacturer-specific
tracking behavior remain pending.

Admin web logins do not require device approval. Mobile app devices still use
the registration and approval flow; browser sessions remain refresh-token
bound and can be revoked.

Travel summaries aggregate closed duty sessions by the UTC date of session
start until a summary is attached to a claim. Claim attachment freezes that
summary; live API integration still needs validation with an approved device.

## Prerequisites

- Windows 10 or Windows 11.
- Android Studio with Android SDK platform 37 and build-tools 36.
- JDK 17 for Gradle builds.
- Git for Windows.
- Visual Studio Code with GitHub Copilot and Copilot Chat.
- Android SDK Platform Tools for emulator/device commands.

Android Studio is used for SDK/emulator management and device debugging.
VS Code is the primary source-editing environment.

## Open the project

Open the repository root in VS Code. For Android Gradle operations, run
commands from `android-app/`.

The Android project uses:

- Android Gradle Plugin 9.5.3;
- Gradle wrapper 9.6.0;
- Kotlin 2.5.0;
- Jetpack Compose with Material 3;
- compile SDK 37 and target SDK 37;
- minimum SDK 26.

## Build and test

From PowerShell:

``` powershell
cd D:\Softwares\Office-Tracker\android-app
.\gradlew.bat projects
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
.\gradlew.bat connectedDebugAndroidTest
```

Android builds default to `https://officetrack.auraitsol.com/api/v1/`.
Override the API base URL for another environment with the Gradle property:

``` powershell
.\gradlew.bat assembleDebug -POFFICETRACK_API_BASE_URL=https://example.test/api/v1/
```

For the local emulator backend, start the HTTPS proxy as described in
[backend/README.md](backend/README.md), then install with
`-POFFICETRACK_API_BASE_URL=https://localhost:8443/api/v1/`. The public
hostname remains the default and is not changed by this emulator override.

The debug APK is written to:

``` text
android-app/app/build/outputs/apk/debug/app-debug.apk
```

To install on a connected emulator or phone:

``` powershell
.\gradlew.bat installDebug
```

## Repository layout

``` text
OfficeTrack/
├── android-app/
│   ├── app/
│   ├── gradle/
│   ├── gradle.properties
│   ├── settings.gradle.kts
│   └── build.gradle.kts
├── backend/
│   ├── app/
│   ├── alembic/
│   ├── tests/
│   └── pyproject.toml
├── admin-web/
│   ├── src/
│   ├── package.json
│   └── README.md
├── docs/
├── planning.md
├── AGENTS.md
├── README.md
└── CHANGELOG.md
```

The Android app remains the employee client. The backend has its own startup
instructions in [backend/README.md](backend/README.md). The React
administration portal is documented in [admin-web/README.md](admin-web/README.md).
Production deployment remains deferred.

## Documentation

- [Master plan](planning.md)
- [Architecture](docs/ARCHITECTURE.md)
- [Development roadmap](docs/DEVELOPMENT_ROADMAP.md)
- [Security and privacy](docs/SECURITY_PRIVACY.md)
- [API contract](docs/API_CONTRACT.md)

