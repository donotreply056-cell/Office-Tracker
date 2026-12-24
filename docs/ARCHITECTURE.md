# OfficeTrack Architecture

## Phase 6 scope

Phase 5 establishes duty-only foreground GPS tracking. The project
contains one
application module:

``` text
android-app/
├── app/
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/officetrack/
│       └── res/
├── gradle/
│   └── wrapper/
├── build.gradle.kts
├── settings.gradle.kts
└── gradle.properties
```

The `app` module currently provides:

- a `MainActivity` entry point;
- a Material 3 Compose app scaffold and navigation;
- login and employee feature-shell screens;
- ViewModels with immutable UI state;
- temporary interface-based fake repositories;
- reusable loading, empty and error components;
- typed Retrofit authentication and device APIs;
- Android Keystore-backed secure session storage;
- generated installation UUID;
- access-token interceptor and refresh-on-401 handling;
- rejected refresh credentials are cleared while the installation UUID and
  offline Room records are preserved; the authenticator returns the original
  unauthorized response instead of throwing on OkHttp's dispatcher;
- 30-day offline grace for a previously authenticated session;
- Room entities, DAOs, database provider and repositories;
- explicit Room migrations through schema version 5 with schema export;
- durable sync queue and sync attempt log;
- private attachment file metadata;
- white-and-emerald dashboard and attendance screens with compact floating
  icon navigation;
- fullscreen CameraX front-camera preview with face-framing guidance and
  accessible capture controls;
- one-shot Fused Location Provider acquisition;
- attendance state machine and duplicate sign-in protection;
- private photo storage and SHA-256 metadata;
- atomic Room attendance, attachment and queue transaction;
- foreground duty tracking service and visible notification;
- Fused Location Provider sampling, validation and sequence numbers;
- GPS quality status and exclusion reasons in Room;
- route history and provisional Haversine distance;
- tracking state persistence and interrupted-session recovery;
- connected-network WorkManager synchronization with randomized exponential backoff;
- checksum-verified private attendance attachment upload;
- server-acknowledged attendance event and tracking session sync;
- bounded GPS batch uploads with per-record acknowledgements;
- durable retry/conflict/failure states and sync attempt logs;
- Room-backed sync status, failure details and manual retry of failed records;
- sync status includes failed-item counts and recent server error details;
- offline-first Room expense drafts, private receipt files, month filtering
  and decimal-safe totals;
- individual Accounts/Super Admin expense approval, rejection reasons and
  server-refreshed expense records, submission state and approval state for
  monthly claim eligibility, without overwriting unsynchronized local drafts;
- expense receipt upload dependencies, delete tombstones and
  server-acknowledged draft/receipt deletion;
- offline monthly claim drafts built from approved travel and eligible
  expenses, with claim submission ordered after expense synchronization;
- cached travel approval, claim status, rejection comments and payment history;
- explicit session-close synchronization after all local GPS records are
  acknowledged;
- unit and connected Compose UI tests;
- Android manifest and string/theme resources;
- Gradle and Kotlin plugin configuration.

WorkManager is used for deferred network synchronization, not continuous GPS
tracking. Expenses, receipt attachments and claims synchronize through the
durable queue. Submitted claims remain locked to the server-calculated
financial snapshot.

## Android package structure

The current source packages are:

``` text
com.officetrack/
├── MainActivity.kt
├── data/
│   ├── auth/
│   ├── attendance/
│   ├── tracking/
│   ├── database/
│   │   ├── dao/
│   │   └── entities/
│   └── repository/
├── domain/
│   ├── model/
│   └── repository/
├── navigation/
└── ui/
    ├── components/
    ├── screens/
    ├── state/
    ├── theme/
    └── viewmodel/
```

The UI shell remains in the app module. Core and feature modules will be
introduced only when their dependencies and responsibilities are concrete.

## Future module strategy

The master plan proposes these module families:

``` text
core/
├── common/
├── ui/
├── database/
├── network/
├── security/
├── location/
└── sync/

feature/
├── auth/
├── dashboard/
├── attendance/
├── tracking/
├── expenses/
├── claims/
├── profile/
└── settings/
```

These modules are not created in Phase 0. A module will be added only when
it has a concrete dependency boundary or implementation responsibility.

## Dependency direction

Future feature modules should depend on reusable core modules and should not
depend on one another directly. Data and domain responsibilities should be
behind interfaces, with ViewModels consuming immutable UI state.

The initial app module will be refactored as dependencies justify it.

## Build baseline

- Android Gradle Plugin 9.5.3.
- Gradle wrapper 9.6.0.
- Kotlin 2.5.0.
- JDK 17.
- Compile SDK 37.1.
- Target SDK 37.
- Minimum SDK 26.
- Jetpack Compose BOM 2026.12.00 (Material 3 1.5.0).
- Navigation Compose 2.10.2.
- Lifecycle ViewModel Compose 2.10.0.
- Kotlin Coroutines 1.10.2.
- Retrofit 3.0.0.
- OkHttp 5.5.1.
- Kotlin Serialization 1.13.0.
- AndroidX Security Crypto 1.1.0.
- DataStore Preferences 1.3.0.
- Room 2.8.5.
- KSP 2.3.16.
- CameraX 1.7.0.
- Play Services Location 21.4.0.

The minimum SDK is a Phase 0 baseline, not a device-fleet decision. Confirm
the supported Android versions against the actual employee fleet before
release.

## Repository boundaries

- `android-app/`: Android employee application.
- `backend/`: approved Phase 9 FastAPI and PostgreSQL implementation.
- `admin-web/`: reserved for React administration work.
- `deployment/`: reserved for Docker, Nginx and operational configuration.
- `docs/`: project-wide architecture and operational documentation.

The backend and admin portal are implemented in their approved phases.
Production deployment remains later work.

## Backend implementation status

The approved Phase 9 backend now lives in `backend/` as a standalone
FastAPI application. It uses SQLAlchemy 2, PostgreSQL, Alembic, Pydantic
Settings, Argon2 password hashes and signed short-lived JWT access tokens
with rotating opaque refresh tokens. Database models and the initial schema
cover users, employees, devices, attendance, GPS, private attachments,
expenses, claims, approvals, payments, sync outcome records and audit logs.
For emulator testing, a separate Nginx proxy exposes the API over HTTPS on
host loopback and is reached through `adb reverse`; the API/admin HTTP path is
unchanged.

API code is separated into authentication, attendance, tracking,
attachments, expense/claims and reporting routers. Authorization is checked
in API dependencies and endpoint ownership/team-scope rules. Files are stored
in a private mounted directory, outside the web root. Android synchronization
covers attendance, tracking, expenses, receipts and claims; production
deployment remains separate work. See
`docs/API_CONTRACT.md` and `backend/README.md`.

The emulator proxy uses a self-signed development CA kept outside source
control. Only the Android debug variant trusts that CA; release builds retain
platform certificate validation.

Daily travel summaries aggregate closed sessions by the UTC date of session
start. An unclaimed summary can be recalculated when another same-day session
closes; attaching it to a claim freezes it. A claim cannot attach a summary
while a same-day session is open.

## Admin portal

The Phase 10 portal lives in `admin-web/` as a Vite React/TypeScript
application styled with Tailwind CSS. React Router and navigation use the
effective permissions returned by the API; backend permission dependencies
remain the authorization boundary. TanStack Query handles server
state, and a typed fetch client applies bearer authentication, refresh-token
rotation, device registration and binary attachment downloads.

The portal includes organization and device administration, attendance and
photo review, append-only attendance corrections, scoped GPS history and
route maps, mileage and reimbursement rates, expense/receipt review, claim
approvals, payment recording/history, reports/CSV export and super-admin
audit logs. Employee records support create/read/update and
history-preserving deactivation/reactivation, with active-report and manager
hierarchy checks. Super administrators manage custom permission roles and
assign them to existing HR, manager and accounts users under a separate
Settings menu. Role changes are audited and revoke affected sessions;
employee/manager organization scope remains server-enforced. Leaflet tiles
are configured through an organization-approved
provider rather than a hard-coded third party. The dashboard reads API
aggregates and labels stale location records; it does not claim a live
connection. Authorized employee administrators can provision mobile-only employee
login accounts, reset passwords, or disable login from the Employees page.
The backend stores only Argon2 password hashes and revokes existing sessions
after credential or status changes; mobile device approval remains required.

Browser access tokens remain in memory. The refresh token is held in
tab-scoped `sessionStorage` because the current API does not provide
HttpOnly-cookie authentication. The generated browser device UUID is stored
in `localStorage` to bind refresh tokens and support revocation; admin web
sessions do not use the mobile registration/approval flow. Public
deployment must use HTTPS, a restrictive Content Security Policy, exact API
CORS origins and an approved tile-provider privacy policy.

The backend exposes a bounded finance-scoped expense list, approved-payment
queue/history and role-scoped tracking history specifically for the portal.
Employee login-account creation, policy/retention configuration and
production deployment remain outside the current portal API.

