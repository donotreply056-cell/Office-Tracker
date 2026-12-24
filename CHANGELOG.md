# Changelog

## Unreleased

### Android expense refresh and sync diagnostics

- Imported authenticated server expenses and approval decisions into Room,
  preserving unsynchronized local drafts, locking submitted expenses and
  exposing approved unsubmitted expenses to monthly claim preparation.
- Added failed-sync counts, recent failure messages and backend error details
  to the sync status screen; Sync now explicitly requeues terminal failures.

### Employee names in report exports

- Added an `employee_name` column to attendance, travel, expense and claim
  CSV exports while retaining employee user IDs. Expense exports also enforce
  the manager scope used by the corresponding report.

### Employee-linked operations review

- Added employee names and directory links to attendance events and their
  review details. Device and tracking records also link to the employee
  directory when the viewer has employee-read permission.

### Admin attendance

- Fixed employee visibility scoping for super-admin and HR attendance
  requests, restoring the Admin Attendance page and its CORS-enabled API
  response.

### Approved expense history

- Added approved expenses to the Admin Approvals page, with a server-side
  status filter and access controlled by the existing expense-read permission.

### Employee-linked device and tracking navigation

- Added employee names to device and tracking session listings, with links
  to the corresponding employee in the filtered directory when the viewer
  has employee-read permission.
- Kept account IDs visible for device diagnostics and added an option to
  clear the employee directory filter.

### Android employee app refresh

- Redesigned sign-in, dashboard, attendance and bottom navigation with a
  consistent Material 3 layout, clearer status cards and real sync/attendance
  information instead of sample task summaries.
- Added an adaptive OfficeTrack launcher icon.
- Bound clock-in and clock-out intent to the selected action through camera
  capture, preventing a newly opened camera screen from guessing from stale
  attendance state.

### Individual expense approvals

- Added Accounts/Super Admin approval and rejection for individual expenses,
  with required rejection reasons and audit events.
- Reset rejected expenses to pending when employees edit them and enforce
  approved-only expense eligibility in monthly claims.
- Added mobile sync for server approval states and displayed rejection
  reasons in the employee app.

### Android authentication recovery

- Prevented rejected refresh tokens from crashing OkHttp callbacks; HTTP 401/403
  refresh responses now clear stored credentials while preserving the device
  identity and offline business records.
- Added an authentication contract test for an unauthorized refresh response.

### Android emulator HTTPS testing

- Added an opt-in, loopback-only HTTPS proxy for the local API and a script
  that creates ignored self-signed development keys.
- Configured Android debug builds to trust the generated local CA without
  changing release certificate validation.
- Verified the API HTTPS path from the emulator; valid employee credentials
  are still required for authenticated sign-in.

### Employee mobile login management

- Added employee login-account provisioning, username/password reset and
  disablement APIs protected by the employee-management permission.
- Added an Employees-page control for managing mobile credentials. Passwords
  are Argon2-hashed, never returned or audited, and changes revoke sessions.
- Preserved mobile device registration and approval requirements; employee
  accounts remain barred from admin-web login.
- Added backend and admin UI coverage for provisioning and account lifecycle.

### Admin role-based access control

- Added a separate Settings > Access control area for defining custom
  permission roles and assigning them to existing HR, manager and accounts
  users.
- Added backend permission enforcement, audit events and session revocation
  when role grants or assignments change. Super-administrator and employee
  accounts remain protected, and manager/employee data scope is preserved.
- Added custom-role API and UI tests.

### Admin employee management

- Added employee detail and update APIs plus history-preserving deactivation;
  deactivation revokes existing employee sessions, and reactivation is
  available without recreating the record.
- Added the Employees page edit, deactivate, and reactivate controls and
  active/inactive directory status.
- Protected manager hierarchies from cycles and blocked manager deactivation
  while active direct reports remain assigned.
- Added backend and frontend CRUD coverage.

### Admin web device approval

- Removed browser device-registration and pending-approval steps from the
  admin portal login flow.
- Added a `Web` login platform for non-employee admin roles; mobile device
  registration and approval remain required, and employees cannot use web
  login.
- Kept browser sessions bound to a generated identifier for refresh-token
  rotation and administrator revocation.

### Phase 8 Android travel claims

- Added offline monthly claim drafts combining eligible expenses and
  server-approved travel, with currency-safe minor-unit totals and dependency-
  ordered submission.
- Added claim status, rejection-comment and payment-history display backed by
  Room, plus the schema version 3-to-4 migration.
- Added GPS-gated tracking-session close synchronization and server-side
  finalization against the final duty interval.
- Added manager-scoped travel approval pages and server approval APIs.
- Daily travel now aggregates multiple closed sessions on the same UTC
  session-start date until the summary is attached to a claim; open sessions
  block claim attachment, and claimed summaries remain immutable.
- Android unit/build and API 37 emulator tests, backend tests, admin tests,
  lint/build, and PostgreSQL migration round-trip passed. Live authenticated
  Android/API integration and physical-device/camera validation remain pending.

### Phase 7 Android expenses

- Added offline Room-backed expense drafts with active category caching,
  create/edit/delete flows, month filters and decimal-safe minor-unit totals.
- Added rear-camera receipt capture into private app storage.
- Added durable receipt-before-expense synchronization and safe remote draft
  and attachment deletion with server acknowledgements.
- Added backend coverage for deleting in-use attachments and an Android
  attachment-delete API contract test.
- Android unit tests, debug build, instrumentation compilation and the full
  backend pytest suite pass; connected instrumentation also passes on the API
  37 emulator. Physical camera and live API validation remain pending.

### Android reference UI refresh

- Restyled the dashboard, attendance log and face-capture screen to follow the supplied white-and-emerald reference.
- Replaced the labeled bottom bar with a compact icon pill while retaining accessible destination names.
- Kept attendance capture, location permissions, camera controls and sync navigation connected to their existing flows.

### Phase 6 Android offline synchronization

- Added WorkManager synchronization constrained to a connected network, with exponential backoff and a randomized backoff base.
- Added idempotent private attendance-photo upload with local size and SHA-256 verification.
- Added attendance-event and duty-tracking-session uploads after their server dependencies are acknowledged.
- Added GPS batches capped at 500 points and per-point accepted/rejected/retry handling.
- Added durable queue recovery, retry/conflict/failure metadata, attempt logs and pending-device approval status.
- Replaced demo Sync Now behavior with Room-backed status and queued background synchronization.
- Added sync API contract tests; debug build, unit tests and API 37 emulator connected tests pass.

### Phase 10 React admin portal

- Added role-aware React, TypeScript and Tailwind administration UI with API-backed navigation and session handling.
- Added dashboard, employee and department lists, device approvals, attendance/photo review, audited corrections and scoped tracking maps.
- Added mileage and reimbursement rates, expense/receipt review, claim decisions, payment queue/history, reports, CSV export and audit log pages.
- Added bounded admin expense/payment/tracking-history endpoints required by the portal and currency-safe petrol estimate responses.
- Added manager/super-admin claim review support and role-navigation tests.
- Admin web build, tests and lint pass; backend pytest and PostgreSQL migration were validated in the local Docker environment.

### Phase 9 FastAPI backend implementation

- Added FastAPI app, PostgreSQL configuration, SQLAlchemy models and frozen initial Alembic schema.
- Added Argon2 password verification, short-lived JWT access tokens and one-time rotating refresh tokens.
- Added pending-device approval, device revocation and server-side role/ownership checks.
- Added idempotent attendance event APIs and append-only correction records.
- Added bounded GPS batches, per-point acknowledgements, audited quality exclusions and server-side distance recalculation.
- Added private attachment streaming with size, MIME signature and SHA-256 verification.
- Added expense drafts, immutable claim submission, manager/accounts approval and payment records.
- Added effective-dated reimbursement rates, scoped reports, CSV export and audit-log access.
- Added backend tests, containerized local PostgreSQL/API setup and setup/API documentation.
- Backend pytest (11 passed) and the PostgreSQL migration passed in the local Docker environment.

### Phase 5 duty GPS tracking

- Added duty-only foreground location service and visible notification.
- Added 30-second/50-metre Fused Location Provider sampling.
- Added GPS quality validation, gap detection and Haversine distance.
- Added Room GPS persistence, sequence numbers and sync queue entries.
- Added route history and interrupted-session recovery.
- Added tracking validator, repository, migration and route-history tests.

### Phase 4 attendance and camera

- Added CameraX front-camera preview and capture.
- Added runtime camera and location permission handling.
- Added one-shot Fused Location Provider acquisition.
- Added sign-in/sign-out state validation and duplicate prevention.
- Added private photo storage and SHA-256 checksum metadata.
- Added atomic attendance, attachment and sync queue transaction.
- Added attendance state, repository, permission and storage tests.

### Phase 3 Room database and visual foundation

- Added Room entities, DAOs, database provider and repositories.
- Added explicit 1-to-2 migration and schema export.
- Added durable sync queue and sync attempt log.
- Added database, migration and queue-restart tests.
- Redesigned dashboard and attendance screens to match the attached reference.
- Added a camera-preview placeholder; real CameraX remains in Phase 4.

### Phase 2 authentication

- Added typed Retrofit authentication and device-registration APIs.
- Added Android Keystore-backed secure token storage and installation UUID.
- Added access-token interception, refresh-on-401 and 30-day offline grace.
- Added logout, device revocation and session restoration.
- Added MockWebServer contract tests and secure-store instrumentation tests.

### Phase 1 Android UI shell

- Added Material 3 navigation and app scaffold.
- Added login, dashboard, attendance, travel, expenses, claims, profile,
  settings, sync status and more screens.
- Added ViewModels, immutable UI state and interface-based fake repositories.
- Added reusable loading, empty and error components.
- Added unit and connected Compose UI tests.

### Phase 0 foundation

- Added repository-wide agent instructions and ignore rules.
- Added Android Gradle project under `android-app/`.
- Added a minimal Jetpack Compose launch screen.
- Added architecture, roadmap and security/privacy documentation.
- Added a reproducible Gradle 9.6 wrapper and Kotlin/Compose baseline.

