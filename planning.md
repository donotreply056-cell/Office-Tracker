# OfficeTrack --- Development Planning Document

**Project:** OfficeTrack\
**Document:** `planning.md`\
**Purpose:** Master implementation plan for developing OfficeTrack with
Visual Studio Code and GitHub Copilot Agent Mode\
**Target platform:** Android employee app + VPS backend + web
administration portal\
**Initial distribution:** Private Android APK\
**Architecture:** Offline-first, API-backed, role-controlled employee
operations platform

------------------------------------------------------------------------

## 1. Project vision

OfficeTrack is an employee field-operations application for recording
attendance, duty-time travel, mileage and office expenses.

The system has three deliverables:

1.  **OfficeTrack Android** --- employee-facing Android application.
2.  **OfficeTrack API** --- FastAPI backend and PostgreSQL database
    hosted on an Ubuntu VPS.
3.  **OfficeTrack Admin** --- React web dashboard for administrators,
    HR, managers and accounts staff.

Employees use their **personal Android phones (BYOD)**. The application
must save business records locally first and synchronize them to the VPS
when connectivity is available.

### 1.1 Confirmed business decisions

  -----------------------------------------------------------------------
  Area                                Decision
  ----------------------------------- -----------------------------------
  Product name                        OfficeTrack

  Android devices                     Employees' personal Android phones

  Android development                 Kotlin, Jetpack Compose

  Primary IDE                         Visual Studio Code with GitHub
                                      Copilot Agent Mode

  GPS tracking                        Only during active duty, from
                                      successful sign-in to sign-out

  Attendance evidence                 Front-camera photograph and GPS
                                      location at sign-in and sign-out

  Travel                              Daily GPS route and distance

  Expense tracking                    Employee-entered expenses with
                                      phone-camera receipt capture

  Offline support                     Required for attendance, GPS,
                                      expenses and claim drafts

  Synchronization                     Automatic when online, with manual
                                      Sync Now

  Backend                             Python FastAPI

  Database                            PostgreSQL

  Admin portal                        React + TypeScript + Tailwind CSS

  VPS                                 Ubuntu Linux, Docker Compose, Nginx
                                      and HTTPS

  Approval flow                       Employee → Manager → Accounts

  Distribution                        Private signed APK

  Personal data                       Do not track outside active duty;
                                      do not access personal gallery or
                                      unrelated phone data
  -----------------------------------------------------------------------

### 1.2 Core product principles

-   Offline-first: local persistence is the first write for employee
    operations.
-   No silent or out-of-duty GPS collection.
-   Every synchronized record has a globally unique UUID.
-   Server acknowledgement is required before a local record is marked
    synchronized.
-   GPS records are auditable; calculated mileage must be reproducible.
-   Submitted and approved financial claims must have an audit trail.
-   API authorization is enforced on the server, not merely by hiding
    web UI controls.
-   No credentials, signing keys, tokens or private files in source
    control.
-   Build and test each phase before starting the next.

------------------------------------------------------------------------

## 2. Recommended repository structure

Use a single Git repository initially:

``` text
OfficeTrack/
├── android-app/
│   ├── app/
│   ├── core/
│   │   ├── common/
│   │   ├── ui/
│   │   ├── database/
│   │   ├── network/
│   │   ├── security/
│   │   ├── location/
│   │   └── sync/
│   └── feature/
│       ├── auth/
│       ├── dashboard/
│       ├── attendance/
│       ├── tracking/
│       ├── expenses/
│       ├── claims/
│       ├── profile/
│       └── settings/
├── backend/
│   ├── app/
│   ├── migrations/
│   ├── tests/
│   └── pyproject.toml
├── admin-web/
│   ├── src/
│   └── package.json
├── deployment/
│   ├── docker/
│   ├── nginx/
│   ├── scripts/
│   └── backup/
├── docs/
│   ├── ARCHITECTURE.md
│   ├── API_CONTRACT.md
│   ├── DATABASE_SCHEMA.md
│   ├── SECURITY_PRIVACY.md
│   ├── GPS_AND_MILEAGE.md
│   ├── OFFLINE_SYNC.md
│   ├── TEST_PLAN.md
│   └── DEPLOYMENT.md
├── planning.md
├── AGENTS.md
├── README.md
├── CHANGELOG.md
└── .gitignore
```

The Android application is the first development priority. Keep the
backend and admin folders in the repository so that contracts and shared
documentation have a stable home. Do not create empty layers or modules
without a concrete dependency or implementation need; the agent may
start with a smaller Gradle module set and expand it deliberately.

------------------------------------------------------------------------

## 3. Technology baseline

### 3.1 Android

  Concern                Selection
  ---------------------- -----------------------------------------------------
  Language               Kotlin
  UI                     Jetpack Compose + Material 3
  Architecture           MVVM with clear domain/data/presentation boundaries
  Dependency injection   Hilt
  Local persistence      Room / SQLite
  Preferences            DataStore
  Networking             Retrofit + OkHttp
  Serialization          Kotlin Serialization
  Async                  Coroutines + Flow
  Deferred work          WorkManager
  GPS                    Fused Location Provider
  Active tracking        Location foreground service
  Camera                 CameraX
  Tests                  JUnit, coroutine test, Room tests, Compose UI tests

Use a currently supported Android Gradle Plugin, Kotlin and JDK
combination. Select the minimum and target SDK based on the actual
employee device fleet and current Android requirements. Do not hardcode
stale SDK versions from this document.

### 3.2 Backend

-   Python and FastAPI
-   PostgreSQL
-   SQLAlchemy 2.x
-   Alembic
-   Pydantic
-   Argon2 password hashing
-   Short-lived access tokens and rotating refresh tokens
-   Pytest
-   Docker Compose

### 3.3 Admin portal

-   React
-   TypeScript
-   Vite
-   Tailwind CSS
-   React Router
-   TanStack Query
-   Typed API client
-   Leaflet with an approved tile provider
-   Recharts
-   Vitest and React Testing Library

### 3.4 Deployment

-   Ubuntu LTS
-   Docker Compose
-   Nginx
-   HTTPS certificates
-   PostgreSQL backups to a separate destination
-   Private attachment storage
-   Application and infrastructure monitoring

------------------------------------------------------------------------

## 4. Functional requirements

### 4.1 Authentication and device registration

-   Employee login using company-issued credentials.
-   Employee profile and role retrieval.
-   Register each mobile application installation using a generated UUID.
-   Administrator can approve, revoke or replace a registered mobile device.
-   Admin web login does not use mobile device registration or require device
    approval; browser sessions remain bound to a generated identifier for
    refresh-token rotation and revocation.
-   Store tokens using Android Keystore-backed secure storage.
-   Never store a plain-text password.
-   First login requires server authentication.
-   Define a secure offline unlock/session policy after a successful
    login.
-   Logout and device revocation must clear or invalidate local
    credentials appropriately.

### 4.2 Attendance

Sign-in and sign-out each require:

-   Event UUID.
-   Employee and device identifiers.
-   Event type.
-   Device-recorded timestamp and timezone.
-   GPS latitude and longitude.
-   GPS accuracy.
-   Front-camera photo captured within the attendance workflow.
-   Photo attachment UUID and checksum.
-   Local creation and synchronization status.

Rules:

-   Do not allow duplicate sign-in for an active duty session.
-   Do not allow sign-out without an active session.
-   Attendance must save locally when offline.
-   Sign-in starts duty tracking only after the local attendance
    transaction succeeds.
-   Sign-out records the event and stops tracking immediately.
-   Preserve device time and server-received time separately.
-   Do not implement face recognition in the initial release. A photo is
    attendance evidence, not proof of identity.

### 4.3 GPS tracking and travel

-   Track only during an active duty session.
-   Use a visible Android location foreground-service notification.
-   Start from the employee's explicit sign-in action.
-   Stop at sign-out.
-   Store GPS points locally, including when offline.
-   Store session UUID, sequence number, timestamp, latitude, longitude,
    accuracy, speed and optional altitude.
-   Expose tracking state and last GPS fix to the employee.
-   Identify GPS gaps and low-quality points.
-   Preserve raw GPS points separately from derived mileage.
-   Recalculate final mileage on the server using documented validation
    rules.

Initial values for field testing (not guaranteed accuracy):

  Parameter                  Starting value
  ---------------------- ------------------
  Location interval              30 seconds
  Minimum displacement            50 metres
  Preferred accuracy              20 metres
  Tracking period          Active duty only

Implement configurable sampling. Do not blindly sum every coordinate
pair. Filter duplicate points, poor accuracy, impossible speed, invalid
timestamps and stationary GPS drift. Record excluded points and reasons
for auditability.

### 4.4 Petrol reimbursement

Initial policy: fixed rate per approved kilometre.

``` text
reimbursement_amount = approved_distance_km * applicable_rate_per_km
```

Use decimal arithmetic for currency. Keep the following values distinct:

-   Raw GPS-derived distance.
-   Validated calculated distance.
-   Employee-reported distance, if permitted.
-   Manager-approved distance.
-   Final reimbursable distance.
-   Effective reimbursement rate used.

Rates must be effective-dated and snapshotted into claims. Do not
overwrite historical rates.

### 4.5 Expenses and receipts

Initial categories:

-   Petrol (only if policy permits a separate fuel claim)
-   Parking
-   Toll
-   Food
-   Hotel
-   Taxi
-   Bus
-   Train
-   Office stationery
-   Customer meeting
-   Miscellaneous

Each expense includes:

-   UUID
-   Employee UUID
-   Date
-   Category
-   Amount
-   Currency
-   Description
-   Payment mode
-   Receipt attachment UUID
-   Draft/submission status
-   Individual approval state, reviewing administrator and rejection reason
-   Created and updated timestamps
-   Sync state

Accounts administrators and super administrators approve or reject
individual expenses after reviewing their details and receipt. Rejection
requires a reason; an employee edit returns a rejected expense to pending.
Only approved expenses can be included in a monthly claim. The server
enforces decisions and claim eligibility.

Employees can capture a receipt using CameraX. Store the image in
private app storage, not as a large SQLite blob. Do not request access
to the employee's personal photo gallery unless a future explicitly
approved feature requires it.

### 4.6 Monthly claims and approvals

Workflow:

``` text
Employee draft
    ↓
Employee submits
    ↓
Manager review
    ├── Reject with reason → Employee correction / resubmission
    └── Approve
          ↓
       Accounts review
          ├── Reject with reason → Correction workflow
          └── Approve
                ↓
              Paid
```

Rules:

-   One claim per employee, month and year unless a documented exception
    is approved.
-   Submitted claims are locked against normal editing.
-   Rejections require comments.
-   Approval actions are role-checked by the backend.
-   Approved claims retain an immutable financial snapshot.
-   Payment records include amount, date, reference and paying user.
-   Offline claim drafts are allowed.
-   A claim is not shown as server-submitted until the server
    acknowledges it.

------------------------------------------------------------------------

## 5. Data model and database planning

Use UUIDs across Android and PostgreSQL. PostgreSQL is the central
system of record after synchronization; Android Room is the local
operational store.

### 5.1 Main PostgreSQL entities

  Table                    Purpose
  ------------------------ ------------------------------------------------
  departments              Organizational departments
  employees                Employee master data
  users                    Login accounts and roles
  devices                  Registered and revoked devices
  refresh_tokens           Hashed refresh-token records
  attendance_events        Append-only sign-in/sign-out events
  attachments              Metadata for private stored files
  tracking_sessions        Duty tracking sessions
  gps_locations            Raw GPS points
  daily_travel_summaries   Derived mileage and reimbursement
  vehicles                 Employee/vehicle information
  reimbursement_rates      Effective-dated rate policies
  expense_categories       Configurable expense categories
  expenses                 Employee expense records
  monthly_claims           Monthly claim headers
  claim_items              Snapshot of claim line items
  approvals                Manager and accounts decisions
  payments                 Claim payment details
  sync_batches             Received synchronization batches
  sync_record_logs         Per-record sync outcomes
  audit_logs               Sensitive administrative and financial actions

### 5.2 Key constraints and indexes

-   Unique employee code.
-   Unique username.
-   Unique device UUID.
-   Unique attendance event UUID.
-   Unique idempotency key for each accepted write.
-   Unique `(session_id, sequence_number)` for GPS points.
-   Unique `(employee_id, claim_month, claim_year)` for monthly claims.
-   Index attendance by employee and event timestamp.
-   Index GPS points by session and timestamp.
-   Index expenses by employee and date.
-   Index claims by status and submission date.
-   Foreign keys for all relationships.
-   Check constraints for positive amounts, valid event types and valid
    statuses.
-   Use transactions for claim submission and approval.

### 5.3 Android Room entities

Create local entities for:

-   Employee
-   Device
-   AttendanceEvent
-   Attachment
-   TrackingSession
-   GpsLocation
-   DailyTravelSummary
-   Vehicle
-   ReimbursementRate
-   ExpenseCategory
-   Expense
-   MonthlyClaim
-   ClaimItem
-   SyncQueueItem
-   SyncAttemptLog

Each locally created synchronizable record should include:

``` text
id
created_at
updated_at
sync_status
server_id (nullable)
last_sync_attempt (nullable)
sync_error (nullable)
```

Use explicit Room migrations. Do not use destructive migration in
production.

------------------------------------------------------------------------

## 6. Offline synchronization design

### 6.1 Local-first transaction

Every employee action follows this order:

1.  Validate input locally.
2.  Save the business record in Room.
3.  Save attachment metadata and file reference, if applicable.
4.  Add a durable sync queue item in the same database transaction.
5.  Update the UI from Room/Flow.
6.  Schedule synchronization when network constraints permit.

Never make a successful user action depend on an immediate network
response.

### 6.2 Sync states

``` text
PENDING
UPLOADING
SYNCED
RETRY
CONFLICT
FAILED
```

### 6.3 Queue fields

-   Queue item UUID
-   Entity UUID
-   Entity type
-   Operation
-   Priority
-   Retry count
-   Next retry timestamp
-   Current status
-   Last error
-   Created timestamp

### 6.4 Upload sequence

1.  Detect network availability.
2.  Obtain or refresh credentials.
3.  Upload attendance events and session metadata.
4.  Upload GPS points in bounded batches with sequence numbers.
5.  Upload expense metadata.
6.  Upload attachments.
7.  Complete attachment upload and verify SHA-256.
8.  Receive per-record server acknowledgements.
9.  Mark only acknowledged records as synchronized.
10. Download server-side profile, policy, approval and claim updates.

Use WorkManager for deferred network work, not for continuous GPS
collection.

### 6.5 Reliability requirements

-   Idempotent APIs.
-   Partial batch success responses.
-   Exponential backoff with jitter.
-   Bounded batch sizes.
-   Retry only retryable errors.
-   Reconcile ambiguous timeouts using idempotency keys or status
    lookup.
-   Do not treat a timeout as proof that the server did not process a
    request.
-   Never delete unacknowledged local data.
-   Resume interrupted file uploads.
-   Preserve local records through app restarts.
-   Display pending, failed and last-sync details to employees.

### 6.6 Conflict rules

  -----------------------------------------------------------------------
  Record                              Policy
  ----------------------------------- -----------------------------------
  Attendance events                   Append-only; corrections are
                                      separate audited actions

  GPS points                          Append-only; deduplicate by UUID
                                      and session sequence

  Expense draft                       Version-aware update

  Submitted expense                   Locked except authorized correction

  Claim after approval                Immutable financial snapshot

  Employee profile                    Server authoritative

  Reimbursement rates                 Server authoritative and
                                      effective-dated
  -----------------------------------------------------------------------

------------------------------------------------------------------------

## 7. API contract plan

Base URL:

``` text
https://<company-domain>/api/v1
```

### 7.1 Authentication

  Method   Endpoint              Purpose
  -------- --------------------- -----------------------
  POST     `/auth/login`         Login
  POST     `/auth/refresh`       Rotate/refresh tokens
  POST     `/auth/logout`        Logout
  GET      `/auth/me`            Current user
  POST     `/devices/register`   Register mobile app device
  POST     `/devices/revoke`     Revoke device

### 7.2 Attendance

  Method   Endpoint                               Purpose
  -------- -------------------------------------- -------------------------
  POST     `/attendance/events`                   Submit attendance event
  GET      `/attendance/my-history`               Employee history
  GET      `/admin/attendance`                    Admin attendance search
  GET      `/admin/attendance/{id}`               Attendance detail
  POST     `/admin/attendance/{id}/corrections`   Audited correction

### 7.3 Tracking

  Method   Endpoint                                    Purpose
  -------- ------------------------------------------- ---------------------------------
  POST     `/tracking/sessions`                        Create session
  POST     `/tracking/sessions/{id}/locations/batch`   Upload GPS batch
  POST     `/tracking/sessions/{id}/close`             Close session
  GET      `/tracking/my-history`                      Employee route history
  GET      `/admin/tracking/active`                    Latest received active sessions
  GET      `/admin/tracking/{id}/route`                Route data
  GET      `/admin/tracking/{id}/summary`              Mileage summary

Offline devices must not be represented as live. Admin UI must show last
received timestamp and stale/offline status.

### 7.4 Attachments

  Method   Endpoint                       Purpose
  -------- ------------------------------ ------------------------------
  POST     `/attachments/initiate`        Create upload record
  PUT      `/attachments/{id}/content`    Upload content
  POST     `/attachments/{id}/complete`   Verify checksum and complete
  GET      `/attachments/{id}`            Authorized metadata
  GET      `/attachments/{id}/download`   Authorized download

Use bounded upload sizes and validate MIME type, file signature,
checksum and ownership. Store files outside the public web root.

### 7.5 Expenses and claims

  ----------------------------------------------------------------------------------
  Method                  Endpoint                           Purpose
  ----------------------- ---------------------------------- -----------------------
  GET                     `/expenses/categories`             Categories

  POST                    `/expenses`                        Create expense

  PUT                     `/expenses/{id}`                   Update draft

  GET                     `/expenses/my-expenses`            Employee expenses

  POST                    `/admin/expenses/{id}/decision`    Accounts/Super Admin
                                                             approval/rejection

  POST                    `/claims`                          Create draft claim

  GET                     `/claims/my-claims`                Employee claims

  GET                     `/claims/{id}`                     Claim detail

  POST                    `/claims/{id}/submit`              Submit

  POST                    `/claims/{id}/manager-decision`    Manager
                                                             approval/rejection

  POST                    `/claims/{id}/accounts-decision`   Accounts
                                                             approval/rejection

  POST                    `/claims/{id}/payment`             Record payment
  ----------------------------------------------------------------------------------

### 7.6 Reporting

-   `GET /reports/attendance`
-   `GET /reports/travel`
-   `GET /reports/petrol`
-   `GET /reports/expenses`
-   `GET /reports/claims`
-   `GET /reports/export`

All endpoints require authentication and explicit role/ownership checks.
Use UTC timestamps in API payloads and include the original device
timestamp separately where relevant. Use decimal values for currency.

------------------------------------------------------------------------

## 8. Admin portal plan

### 8.1 Roles

  Role          Access
  ------------- ------------------------------------------------------
  SUPER_ADMIN   Full system administration
  HR_ADMIN      Employees, attendance and HR reports
  MANAGER       Assigned employees and first-level claim approvals
  ACCOUNTS      Approved claims, receipt review and payments
  EMPLOYEE      Own profile, attendance, routes, expenses and claims

### 8.2 Navigation

``` text
Dashboard
Organization
  Employees
  Departments
  Vehicles
Attendance
  Daily attendance
  Monthly attendance
  Attendance photos
  Corrections
GPS Tracking
  Active sessions
  Last received locations
  Route history
  GPS quality
Travel and Petrol
  Daily mileage
  Monthly mileage
  Reimbursement rates
  Travel reports
Expenses
  Employee expenses
  Receipt verification
  Monthly claims
Approvals
  Manager approvals
  Accounts approvals
  Payment history
Reports
Devices
Settings
  Access control (custom roles and permission assignments)
  Expense categories
  Tracking policies
  Retention policies
  Audit logs
```

### 8.3 Dashboard indicators

-   Employee count.
-   Present and absent today.
-   Active duty sessions.
-   Employees with stale/offline location.
-   Total validated kilometres.
-   Petrol reimbursement estimate.
-   Claims awaiting manager review.
-   Claims awaiting accounts review.
-   Claims paid during selected period.

### 8.4 Employee detail page

HR administrators and super administrators can create, view, and update
employee directory records. Deletion deactivates the employee without
removing linked history, and existing employee sessions are revoked.
Reactivation is supported; active direct reports must be reassigned before
deactivating a manager. Authorized administrators can provision an employee's
mobile login, reset its password, or disable it from the employee directory.
Passwords are Argon2-hashed and never returned; credential changes revoke
existing sessions. Mobile device registration and approval remain required.

Show:

-   Employee profile and assigned device.
-   Attendance events and photographs.
-   Sign-in/sign-out location.
-   Route map and timestamps.
-   Raw and validated mileage.
-   GPS quality warnings.
-   Reimbursement rate history.
-   Expenses and receipt images.
-   Monthly claims and approval history.

Do not expose all employees' location history to every manager. Enforce
assigned-team scope on the backend.

------------------------------------------------------------------------

## 9. Development phases and exit criteria

Do not begin the next phase until the current phase builds and its
required tests pass.

### Phase 0 --- Repository and project foundation

**Tasks**

-   Create repository and folder structure.
-   Initialize Git and `.gitignore`.
-   Create `AGENTS.md`.
-   Create architecture and security documents.
-   Create Android Studio project under `android-app/`.
-   Configure Kotlin, Compose, Gradle and module structure.
-   Add a simple launch screen.

**Exit criteria**

-   VS Code opens the repository cleanly.
-   Android project syncs and builds.
-   Debug APK launches.
-   No secrets are committed.
-   Architecture documents match the actual code.

### Phase 1 --- Android UI shell

**Tasks**

-   Material 3 theme and reusable components.
-   Navigation.
-   Login screen.
-   Employee dashboard.
-   Attendance, travel, expenses, claims, profile and settings screens.
-   Loading, empty and error states.
-   Temporary fake repositories behind interfaces.

**Exit criteria**

-   All navigation works.
-   No dead buttons.
-   Compose UI tests pass.
-   No business logic is embedded in composables.

### Phase 2 --- Authentication and device registration

**Tasks**

-   Typed authentication models.
-   Login and logout.
-   Secure token storage.
-   Device UUID generation and registration.
-   Offline session policy.
-   Revoked-device handling.

**Exit criteria**

-   Valid and invalid login tests pass.
-   Tokens are not stored in plain text.
-   First-time login requires server authentication.
-   Offline behavior is explicitly tested.

### Phase 3 --- Room database

**Tasks**

-   Define entities, DAOs and relationships.
-   Add database provider and migrations.
-   Add repositories.
-   Add sync status fields and queue.
-   Add private file metadata model.

**Exit criteria**

-   CRUD and relationship tests pass.
-   Migration tests pass.
-   Queue survives process restart.
-   No destructive production migration.

### Phase 4 --- Attendance and camera

**Tasks**

-   CameraX front-camera capture.
-   GPS acquisition and accuracy display.
-   Sign-in/sign-out state machine.
-   Local attendance transactions.
-   Private photo storage and checksum.

**Exit criteria**

-   Attendance works offline.
-   Duplicate sign-in/sign-out is prevented.
-   Photos persist after app restart.
-   Permission-denial flows are usable.

### Phase 5 --- Duty GPS tracking

**Tasks**

-   Foreground location service.
-   Visible notification.
-   Start/stop tied to duty lifecycle.
-   Room GPS persistence.
-   Sampling and validation.
-   Haversine calculation.
-   Route history screen.
-   Interrupted-session recovery.

**Exit criteria**

-   No tracking before sign-in or after sign-out.
-   Screen-lock and background tests pass on real devices.
-   GPS points survive network loss.
-   GPS quality and gaps are visible.
-   Battery impact is measured.

### Phase 6 --- Offline synchronization

**Tasks**

-   Network constraints.
-   WorkManager sync workers.
-   Authentication refresh.
-   Idempotent event upload.
-   GPS batch upload.
-   Attachment upload and checksum.
-   Per-record acknowledgement.
-   Retry and reconciliation.
-   Sync status UI.

**Exit criteria**

-   Offline-to-online tests pass.
-   Duplicate upload does not duplicate data.
-   Partial failures preserve failed records.
-   Interrupted uploads recover.
-   A server timeout is reconciled safely.

### Phase 7 --- Expense tracker

**Tasks**

-   Categories.
-   Expense create/edit/delete draft.
-   Rear-camera receipt capture.
-   Private image storage.
-   Monthly filters and totals.
-   Queue expense and receipt for sync.

**Exit criteria**

-   Expenses work offline.
-   Receipt files survive restart.
-   Validation works.
-   Totals are correct using decimal arithmetic.

### Phase 8 --- Monthly claims

**Tasks**

-   Monthly claim draft.
-   Travel and expense line items.
-   Claim summary.
-   Submission state.
-   Approval status display.
-   Rejection comments.
-   Payment history display.

**Exit criteria**

-   Duplicate monthly claims are prevented.
-   Submitted claim is locked.
-   Offline draft is supported.
-   Server acceptance is distinguished from queued submission.

**Implementation status**

Android Phase 8 is implemented: employees can prepare offline claims from
eligible expenses and approved travel, track server submission and approval
states, and view rejection comments and payments. Claim upload follows expense
synchronization, and submitted expenses are locked. Travel approvals are
manager-scoped in the admin portal and finalized by the server.

Daily summaries use the UTC date of session start. Closed sessions on the
same date aggregate into one employee summary while it is unclaimed. Attaching
the summary to a claim freezes it; a claim cannot attach a summary while a
same-day tracking session is open. Live authenticated Android/API validation
and physical-device/camera checks remain pending.

### Phase 9 --- FastAPI backend

**Tasks**

-   Project setup and configuration.
-   PostgreSQL and SQLAlchemy.
-   Alembic migrations.
-   Authentication and RBAC.
-   Employee/device APIs.
-   Attendance APIs.
-   GPS batch APIs and server mileage calculation.
-   Attachments.
-   Expenses and claims.
-   Approval workflow.
-   Reports and audit logging.
-   API tests and OpenAPI review.

**Exit criteria**

-   Migrations run from an empty database.
-   API tests pass.
-   Employee data isolation is verified.
-   Idempotency and partial batch behavior pass.
-   Sensitive attachments are private.

### Phase 10 --- React admin portal

**Tasks**

-   Login and role-based navigation.
-   Dashboard.
-   Employees, employee mobile-login management, and devices.
-   Attendance and photo review.
-   GPS route map and stale status.
-   Mileage and petrol policy.
-   Expense and receipt review.
-   Individual expense approval/rejection for Accounts and Super Admin.
-   Manager and accounts workflows.
-   Reports and exports.
-   Audit log screens.
-   Separate Settings menu for custom roles, permission management and
    assignment to existing administrator accounts.

**Exit criteria**

-   Pages use real APIs.
-   Role checks are enforced by backend.
-   Employees can sign in to the Android app with administrator-provisioned
    credentials; password changes and account disablement revoke sessions.
-   Custom permission changes are enforced by the backend, audited, and
    invalidate affected sessions.
-   Accounts/Super Admin expense decisions are audited; rejected expenses
    require a reason and only approved expenses can enter claims.
-   Manager scope is restricted.
-   Offline locations are clearly marked stale.
-   Exported totals reconcile with API results.

### Phase 11 --- Integration and production deployment

**Tasks**

-   End-to-end integration.
-   Real-device testing.
-   Permission and battery testing.
-   Security review.
-   Load and storage testing.
-   Docker Compose deployment.
-   Nginx and HTTPS.
-   Database backup and restore.
-   APK signing and private distribution.
-   Employee onboarding documentation.

**Exit criteria**

-   Critical end-to-end tests pass.
-   Restore test succeeds.
-   APK signing key is secured.
-   Privacy notice and retention policy are approved.
-   Monitoring and operational runbooks exist.

### Verified project status

- Android Phases 0-8 are implemented. Phase 5 physical-device tracking checks,
  Phase 6-8 valid authenticated API workflows, and Phase 7 physical-camera
  validation remain pending. Emulator HTTPS connectivity to the API has been
  verified using the local development proxy. Android expense refresh now
  imports server expenses and approval decisions without replacing local
  unsynchronized drafts; manual sync retries terminal queue failures and
  displays server error details. Unit and API 37 emulator tests pass. Live
  authenticated expense/claim refresh remains pending because the emulator is
  currently signed out.
- Phase 9 backend and Phase 10 admin portal, custom permission-role Settings,
  and employee mobile-login management are implemented and locally validated.
  The backend test suite and PostgreSQL migration round-trip pass; admin tests,
  lint and production build pass. Full live employee login/API integration
  remains pending; admin web sessions do not require device approval.
- Phase 11 deployment, production security/operations, APK signing and release
  remain deferred.

------------------------------------------------------------------------

## 10. VS Code and GitHub Copilot Agent Mode workflow

### 10.1 Setup

1.  Install VS Code.
2.  Install GitHub Copilot and Copilot Chat extensions.
3.  Sign in with the GitHub account that has Copilot access.
4.  Install Git for Windows.
5.  Install Android Studio and required Android SDK components.
6.  Open the `OfficeTrack` repository folder in VS Code.
7.  Use Android Studio for Android emulator/device management and Gradle
    debugging.
8.  Use Copilot Chat in Agent Mode for scoped implementation tasks.

Agent Mode availability and model access depend on the current Copilot
plan and settings.

### 10.2 Persistent instructions

Create `AGENTS.md` at repository root. If needed, create scoped
instructions such as:

``` text
.github/
└── instructions/
    ├── android.instructions.md
    ├── backend.instructions.md
    └── admin-web.instructions.md
```

Use VS Code's supported Copilot instruction-file conventions. Keep the
root `AGENTS.md` as the project-wide source of truth and avoid
conflicting duplicated instructions.

### 10.3 Standard prompt workflow

For every phase:

1.  Open Copilot Chat in Agent Mode.
2.  Ask the agent to inspect `planning.md`, `AGENTS.md` and relevant
    code.
3.  Ask for an implementation plan before edits.
4.  Review the proposed files and dependencies.
5.  Approve only the scoped changes.
6.  Ask the agent to implement the phase.
7.  Ask it to run build and relevant tests.
8.  Inspect the diff.
9.  Fix issues before committing.
10. Update documentation and phase status.

Do not ask Copilot to implement all phases in a single conversation or
one large change.

### 10.4 Standard phase prompt template

Copy this prompt and replace the phase name and scope:

``` text
You are working on OfficeTrack. Read planning.md and AGENTS.md
before making changes.

Implement ONLY: [PHASE NAME].

First:
1. Inspect the current repository and relevant modules.
2. Summarize the current implementation.
3. Identify requirements from planning.md.
4. Propose a step-by-step implementation plan.
5. List files to create or modify.
6. Identify dependencies, permissions, migrations and risks.

Wait for my approval of the plan before making broad changes.

After approval:
1. Implement the phase using existing architecture.
2. Do not rewrite unrelated modules.
3. Add or update tests.
4. Run the relevant build and test commands.
5. Fix errors caused by your changes.
6. Update documentation and CHANGELOG.md.
7. Report files changed, test results and known issues.

Do not claim tests passed unless you actually ran them.
Do not weaken tests or remove functionality to get a green build.
Do not introduce secrets or real employee data.
```

### 10.5 Master prompt for the first Agent Mode session

``` text
Act as the technical lead for OfficeTrack.

Read planning.md and AGENTS.md in full.

The goal is to build OfficeTrack in controlled phases using
VS Code and GitHub Copilot Agent Mode.

The project includes:
- Native Kotlin Android employee application.
- Offline Room database and durable synchronization queue.
- Duty-only GPS foreground tracking.
- Attendance selfie and GPS evidence.
- Expense and receipt capture.
- FastAPI and PostgreSQL backend.
- React administration portal.
- Ubuntu VPS deployment.

For this first task, DO NOT implement all application features.

Inspect the repository and produce:
1. Current project assessment.
2. Proposed repository structure.
3. Android module and dependency plan.
4. Backend and admin folder plan.
5. Architecture decision record outline.
6. API contract document outline.
7. Security and privacy risk list.
8. Phase 0 implementation plan.
9. Build and test commands for this Windows environment.

Identify any conflict between existing code and planning.md.
Do not delete or overwrite existing working code.

After presenting the plan, wait for approval.
```

------------------------------------------------------------------------

## 11. Detailed Copilot Agent Mode phase prompts

Use one prompt at a time. The following prompts are implementation
instructions; the agent must inspect the current repository before
editing.

### Prompt 0 --- Foundation

``` text
Implement Phase 0 from planning.md.

Set up the repository documentation, Android project,
Gradle configuration, Kotlin/Compose foundation, Git ignore,
and initial application launch.

Create or update:
- AGENTS.md
- README.md
- docs/ARCHITECTURE.md
- docs/DEVELOPMENT_ROADMAP.md
- docs/SECURITY_PRIVACY.md

Create Android modules only where justified by the dependency
structure. Avoid empty boilerplate modules.

Build the debug APK and report the exact command and result.
Do not implement attendance, GPS, expenses or backend features.
```

### Prompt 1 --- Android UI shell

``` text
Implement Phase 1 from planning.md.

Build the OfficeTrack Compose UI shell:
- Material 3 theme and reusable components.
- Navigation and app scaffold.
- Login.
- Employee dashboard.
- Attendance.
- Travel.
- Expenses.
- Monthly claims.
- Profile.
- Settings.
- Sync status.

Use ViewModels and immutable UI state.
Use fake repositories behind interfaces.
Do not embed business rules in composables.
Add navigation/UI tests and build the app.
```

### Prompt 2 --- Authentication

``` text
Implement Phase 2 from planning.md.

Build authentication and device registration:
- Login and logout.
- Typed API models.
- Secure token storage.
- Android Keystore-backed protection.
- Device installation UUID.
- Device registration.
- Token refresh and revocation handling.
- Secure offline session policy.

Do not use plain-text credentials or hardcoded tokens.
Test invalid login, token expiry, logout and offline restart.
Do not implement a production authentication bypass.
```

### Prompt 3 --- Room database

``` text
Implement Phase 3 from planning.md.

Implement Room entities, DAOs, database, repositories,
relations, converters, indexes and explicit migrations.

Include attendance, attachments, tracking sessions,
GPS locations, expenses, claims and sync queue.

Add database tests and migration tests.
Ensure records and queue entries survive app restart.
Do not use destructive migration.
Do not store full image blobs in Room.
```

### Prompt 4 --- Attendance

``` text
Implement Phase 4 from planning.md.

Build sign-in and sign-out with:
- Front-camera CameraX capture.
- GPS coordinate and accuracy capture.
- Attendance state validation.
- UUID event records.
- Private image storage.
- SHA-256 attachment metadata.
- Room transaction and durable sync queue entry.

Support offline operation.
Handle denied permissions and unavailable camera/GPS.
Do not add facial recognition.
Add unit and device/UI tests.
```

### Prompt 5 --- GPS tracking

``` text
Implement Phase 5 from planning.md.

Build duty-only location tracking using Fused Location Provider
and a visible location foreground service.

Start only from successful sign-in.
Stop immediately at sign-out.
Persist points in Room while offline.

Implement sampling, sequence numbers, GPS quality validation,
Haversine provisional distance, route history and recovery rules.

Do not use WorkManager for continuous tracking.
Do not track outside active duty.
Document Android permissions and test on a physical device.
```

### Prompt 6 --- Synchronization

``` text
Implement Phase 6 from planning.md.

Build a durable offline-to-online sync engine using WorkManager.

Implement authentication refresh, connected-network constraints,
attendance sync, GPS batch sync, expense metadata sync,
attachment uploads, checksum verification and per-record
acknowledgements.

Implement retry/backoff, idempotency and timeout reconciliation.
Do not mark failed records as synced.
Do not delete unacknowledged local data.

Add tests for duplicate uploads, partial success, network loss,
server timeout and interrupted attachment upload.
```

### Prompt 7 --- Expenses

``` text
Implement Phase 7 from planning.md.

Build the employee expense module with configurable categories,
date, amount, payment mode, description and receipt capture.

Use CameraX rear camera and private app storage.
Store metadata in Room and add durable sync queue items.
Support create, edit and delete for drafts, monthly filters
and totals.

Use decimal-safe money handling.
Support offline operation and add tests.
```

### Prompt 8 --- Claims

``` text
Implement Phase 8 from planning.md.

Build monthly reimbursement claim preparation and submission.

Combine approved travel summaries and eligible expenses.
Display detailed line items and receipts.
Support draft, submit-pending, submitted, rejected,
manager-approved, accounts-review, accounts-approved and paid.

Lock submitted claims against ordinary edits.
Display server acknowledgement separately from local queue status.
Do not calculate money using floating-point arithmetic.
Add workflow and offline tests.
```

### Prompt 9 --- Backend

``` text
Implement Phase 9 from planning.md in backend/.

Build FastAPI, PostgreSQL, SQLAlchemy, Alembic, Pydantic,
authentication, RBAC, employee/device APIs, attendance,
GPS batch processing, attachments, expenses, claims,
approvals, reports and audit logs.

Implement migrations, constraints, indexes, idempotency,
partial batch responses and server-side mileage validation.

Write pytest API and authorization tests.
Use environment variables for secrets.
Do not use production credentials or personal data.
Document local startup and migration commands.
```

### Prompt 10 --- Admin web

``` text
Implement Phase 10 from planning.md in admin-web/.

Build React + TypeScript + Tailwind administration portal.

Implement role-aware navigation, dashboard, employee management,
attendance and photo review, device management, GPS route maps,
mileage, petrol rates, expenses, receipt verification,
manager approvals, accounts approvals, payments and reports.

Use typed API integration and loading/error/empty states.
Enforce authorization on the backend.
Clearly label stale/offline employee locations.
Add component and route tests.
```

### Prompt 11 --- Integration and release

``` text
Implement Phase 11 from planning.md.

Integrate Android, FastAPI, PostgreSQL and React.

Run end-to-end tests for login, attendance, GPS, offline sync,
attachments, expenses, claims, approvals and payment.

Test Android permissions, process termination, device reboot,
battery restrictions, revoked devices and poor network.

Prepare Docker Compose, Nginx, HTTPS, backup/restore,
monitoring, signed APK and private distribution documentation.

Do not declare production readiness until critical tests,
security checks and database restore tests pass.
Provide a release checklist and known limitations.
```

------------------------------------------------------------------------

## 12. Windows developer commands

Run commands from the relevant project directory. Adjust the Gradle
wrapper path to the actual Android project location.

### Android build

PowerShell:

``` powershell
cd D:\Projects\OfficeTrack\android-app
.\gradlew.bat projects
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
```

For connected-device tests:

``` powershell
.\gradlew.bat connectedDebugAndroidTest
```

### Backend

``` powershell
cd D:\Projects\OfficeTrack\backend

python -m venv .venv
.\.venv\Scripts\Activate.ps1

python -m pip install -e ".[dev]"
pytest
```

Use the actual project dependency configuration generated by the agent.
Do not invent a dependency command if the project uses a different
package manager.

### Admin web

``` powershell
cd D:\Projects\OfficeTrack\admin-web

npm install
npm run dev
npm run test
npm run build
```

### Git

``` powershell
cd D:\Projects\OfficeTrack

git status
git add .
git commit -m "chore: establish OfficeTrack project foundation"
git checkout -b feature/android-ui-foundation
```

Never commit `.env`, signing keys, database dumps, employee photos,
receipt images, access tokens or private certificates.

------------------------------------------------------------------------

## 13. Security, privacy and BYOD requirements

OfficeTrack processes employee identity information, photographs,
location history and expense documents.

Required controls:

-   Provide a clear employee privacy notice before enabling tracking.
-   Collect location only during the active duty session.
-   Show an ongoing tracking notification.
-   Explain the purpose and retention period of photos and GPS records.
-   Do not access unrelated personal phone content.
-   Encrypt sensitive local data and protect encryption keys using
    Android Keystore.
-   Use HTTPS everywhere.
-   Keep private attachments outside public web directories.
-   Enforce role-based access and employee/team ownership.
-   Log sensitive administrative access and claim decisions.
-   Define data retention and deletion workflows.
-   Provide lost-device and device-revocation procedures.
-   Keep backups encrypted and test restoration.
-   Review applicable Indian data protection and employment requirements
    before rollout.

Do not assume Android's background execution guarantees uninterrupted
tracking after force-stop, permission revocation, reboot or
manufacturer-specific battery restrictions. Document and test these
limitations on the actual phone models used by employees.

------------------------------------------------------------------------

## 14. Testing strategy

### Android tests

-   ViewModel unit tests.
-   Repository tests.
-   Room DAO tests.
-   Room migration tests.
-   Sync queue tests.
-   GPS validation tests.
-   Distance calculation tests.
-   Permission-denial UI tests.
-   Compose navigation tests.
-   Physical-device camera and GPS tests.

### Backend tests

-   Authentication and token tests.
-   RBAC and employee ownership tests.
-   Attendance state tests.
-   GPS idempotency tests.
-   GPS batch partial-success tests.
-   Mileage calculation tests.
-   Attachment checksum and access tests.
-   Expense validation tests.
-   Claim workflow tests.
-   Audit log tests.

### Admin tests

-   Route and navigation tests.
-   Role visibility tests.
-   Employee filter tests.
-   Claim approval tests.
-   Receipt preview authorization tests.
-   Stale location display tests.
-   Report total reconciliation tests.

### Essential real-world scenarios

  -----------------------------------------------------------------------
  Scenario                            Expected behavior
  ----------------------------------- -----------------------------------
  Sign in offline                     Save attendance locally

  Travel offline                      Save GPS points locally

  Add receipt offline                 Save image and expense locally

  Internet returns                    Queue begins synchronization

  Partial batch fails                 Successful records acknowledged;
                                      failures retained

  App process is killed               Persisted records remain available

  Employee signs out                  Duty tracking stops

  Employee device revoked             Further server access denied

  VPS unavailable                     Employee operations remain locally
                                      usable

  Duplicate upload                    No duplicate server record

  Claim rejected                      Reason visible and correction
                                      workflow available

  Backup restored                     Database and private attachments
                                      remain consistent
  -----------------------------------------------------------------------

------------------------------------------------------------------------

## 15. Production release checklist

### Android

-   [ ] Release build succeeds.
-   [ ] Signing key securely backed up.
-   [ ] No debug credentials.
-   [ ] No sensitive logs.
-   [ ] Camera and location permission flows tested.
-   [ ] Duty tracking notification tested.
-   [ ] Offline database tested.
-   [ ] Sync recovery tested.
-   [ ] Battery impact measured.
-   [ ] Private APK installation tested on employee devices.

### Backend and VPS

-   [ ] Ubuntu host hardened.
-   [ ] Docker services configured.
-   [ ] HTTPS enabled.
-   [ ] PostgreSQL not publicly exposed.
-   [ ] Secrets stored outside source control.
-   [ ] Private attachment permissions verified.
-   [ ] Database migrations tested.
-   [ ] Backups encrypted.
-   [ ] Restore tested.
-   [ ] Monitoring configured.
-   [ ] Retention policy configured.

### Admin portal

-   [ ] Role-based access tested.
-   [ ] Manager employee scope tested.
-   [ ] Accounts workflow tested.
-   [ ] Receipt access protected.
-   [ ] Route history access restricted.
-   [ ] Reports reconcile with database totals.
-   [ ] Audit logs available.

### Operational readiness

-   [ ] Employee privacy notice approved.
-   [ ] Employee onboarding instructions ready.
-   [ ] Device replacement process documented.
-   [ ] Support contact defined.
-   [ ] Incident response process documented.
-   [ ] Known Android tracking limitations documented.

------------------------------------------------------------------------

## 16. Project status tracker

Update this section after each completed phase.

The user approved implementing Phase 9 before Android phases 6-8. This
temporary delivery-order change does not mark the intervening Android phases
complete.

  Phase                        Status        Completion date   Notes
  ---------------------------- ------------- ----------------- -------
  0 --- Foundation             Complete          2026-12-20     Android foundation, docs and launch screen verified
  1 --- Android UI             Complete          2026-12-20     Compose shell, navigation, ViewModels, fake repositories and tests verified
  2 --- Authentication         Complete          2026-12-20     Typed auth client, secure session, refresh, revocation and tests verified
  3 --- Room database          Complete          2026-12-20     Room entities, DAOs, repositories, migration, queue persistence and visual UI pass verified
  4 --- Attendance             Complete          2026-12-20     CameraX, location, state validation, private photo storage, local transaction and tests verified
  5 --- GPS tracking           Implementation complete  2026-12-20     Foreground service, validation, persistence, route history and emulator tests; physical-device validation pending
  6 --- Offline sync           Implementation complete; live validation pending 2026-12-23  Unit and API 37 emulator tests pass; manual Sync now requeues terminal failures and shows server details; live authenticated sync pending
  7 --- Expenses               Implementation complete; integration validation pending 2026-12-23  Offline Room flow, private receipt capture, decimal-safe totals and server expense/approval refresh verified in repository tests; physical camera and live API validation pending
  8 --- Monthly claims         Implementation complete; integration validation pending 2026-12-23  Offline claims, approved remote expense candidates, travel approvals, server finalization and admin approval UI verified in repository tests; live authenticated Android/API validation pending
  9 --- FastAPI backend        Implementation complete; validation passed  2026-12-23  Backend pytest (37 passed); CSV exports include employee names and preserve manager scope; PostgreSQL migration round-trip verified
  10 --- Admin portal          Implementation complete; integration validation pending  2026-12-23  React tests (19 passed), lint and build pass; employee links on Devices, Attendance and Tracking verified live; remaining role-scoped workflows remain to verify
  11 --- Integration/release   Deferred      E2E, device, signing, backup/restore, privacy approval and production environment remain pending

------------------------------------------------------------------------

## 17. First task --- Start development in VS Code

Open the OfficeTrack repository in VS Code, start GitHub Copilot Chat in
Agent Mode, and submit:

``` text
Read planning.md and AGENTS.md completely.

We are beginning OfficeTrack development.

Do not implement all features.

First inspect the repository and report:
1. Existing files and project status.
2. Whether Android Studio project exists.
3. Required Android and VS Code tooling.
4. Proposed initial module structure.
5. Gradle and Kotlin compatibility requirements.
6. Documentation that needs to be created.
7. Any conflicts with planning.md.

Then propose the Phase 0 implementation plan.

Do not make broad code changes until I approve the plan.
```

After reviewing the plan, approve Phase 0 and use the Phase 0 prompt
above.

**Definition of the first milestone:** a clean Android Studio project
that opens in VS Code, builds a debug APK on Windows, launches on an
emulator or physical Android phone, and has the architecture and project
instructions ready for incremental Agent Mode development.
