# OfficeTrack Development Roadmap

## Phase 0: foundation

Status: complete.

Phase 0 creates the repository and Android build foundation without
implementing employee features.

### Included work

- repository-wide agent instructions and ignore rules;
- Android project under `android-app/`;
- one `app` module;
- Gradle wrapper and version catalog;
- Kotlin, Compose and Material 3 baseline;
- minimal launch screen;
- architecture, roadmap and security/privacy documentation.

### Exit criteria

- VS Code opens the repository cleanly.
- Android Studio recognizes the Gradle project.
- `.\gradlew.bat projects` succeeds.
- `.\gradlew.bat assembleDebug` produces a debug APK.
- `.\gradlew.bat testDebugUnitTest` succeeds.
- The app launches on an emulator or physical Android phone.
- No secrets or private employee data are committed.
- Architecture documents match the actual project.

### Windows commands

Run from `android-app/`:

``` powershell
.\gradlew.bat projects
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
.\gradlew.bat installDebug
```

The debug APK is:

``` text
app/build/outputs/apk/debug/app-debug.apk
```

## Phase 1: Android UI shell

Status: complete.

Phase 1 adds the complete UI shell without real authentication or data
persistence.

### Included work

- Material 3 theme and reusable components.
- Login and employee app navigation.
- Dashboard, attendance, travel, expenses, claims, profile, settings,
  sync status and more screens.
- ViewModels and immutable UI state.
- Temporary fake repositories behind interfaces.
- Loading, empty and error states.
- Unit and connected Compose UI tests.

### Exit criteria

- Navigation between all shell routes works.
- Visible actions update state or navigate.
- ViewModels keep business-state orchestration outside composables.
- Unit tests pass.
- Connected Compose UI tests pass on the API 37 emulator.
- Debug APK builds.

## Phase 2: Authentication and device registration

Status: complete.

Phase 2 adds the Android authentication stack without a backend
implementation.

### Included work

- Typed login, refresh, profile, logout and device registration models.
- Retrofit and OkHttp API client.
- Kotlin Serialization JSON handling.
- Android Keystore-backed secure token storage.
- Generated installation UUID.
- Access-token interceptor and refresh-on-401 handling.
- Logout and device revocation.
- 30-day offline grace for a previously authenticated session.
- MockWebServer contract tests and secure-storage instrumentation tests.

### Exit criteria

- Valid and invalid login behavior is tested against MockWebServer.
- Token refresh, expiry and revocation behavior is tested.
- Tokens are stored through Android Keystore-backed encryption.
- Logout and revoke clear local credentials.
- Offline restart behavior permits a session only inside the 30-day grace.
- Debug APK, unit tests and connected tests pass.

The backend implementation is present ahead of Android phases 6-8 by
explicit user approval; validation remains pending. The existing Android
client still uses a configurable API URL and does not yet surface pending
mobile-device approval.

## Phase 3: Room database

Status: complete.

Phase 3 adds the local operational database and a visual UI pass matching the
attached dashboard, attendance and camera reference.

### Included work

- Employee, device, attendance, attachment, tracking, GPS, travel summary,
  vehicle, reimbursement, expense, claim and sync queue entities.
- DAOs and Room database provider.
- Explicit 1-to-2 migration for the sync attempt log.
- Room schema export and migration test.
- Repository transaction that saves a record and durable queue item together.
- Queue process-restart test.
- Dashboard, attendance and camera-preview UI.

### Exit criteria

- CRUD and relationship tests pass.
- Migration 1-to-2 test passes.
- Queue survives database close and reopen.
- No destructive migration is used.
- Private attachment metadata is stored without image blobs.
- Debug APK, unit tests and connected tests pass.
- Real CameraX capture remains deferred to Phase 4.

## Phase 4: Attendance and camera

Status: complete.

Phase 4 adds front-camera attendance capture, location evidence and local
transaction persistence without continuous duty tracking.

### Included work

- CameraX front-camera preview and capture.
- Runtime camera and location permission handling.
- One-shot Fused Location Provider fix with accuracy.
- Sign-in/sign-out state validation.
- Duplicate sign-in and sign-out-without-sign-in protection.
- Private attendance photo storage.
- SHA-256 photo checksum and file metadata.
- Atomic Room attachment, attendance event and sync queue transaction.
- Unit, repository, permission-denial and connected UI tests.

### Exit criteria

- Attendance works offline after a successful local transaction.
- Duplicate sign-in is rejected.
- Sign-out without an active sign-in is rejected.
- Private photo files persist after app restart.
- Permission-denied flows show actionable messages.
- CameraX and location failures preserve usable error feedback.
- Debug APK, unit tests and connected tests pass.
- Continuous duty GPS tracking remains deferred to Phase 5.

## Later phases

## Phase 5: Duty GPS tracking

Status: implementation complete; physical-device validation pending.

Phase 5 adds duty-only foreground GPS tracking and route history.

### Included work

- Visible foreground location service notification.
- Fused Location Provider updates at 30-second intervals and 50-metre
  displacement.
- Start after successful sign-in and stop at sign-out.
- Room persistence for tracking sessions and GPS points.
- Sequence numbers and durable sync queue entries.
- GPS quality validation, gap detection and exclusion reasons.
- Haversine provisional distance.
- Route history and point display.
- Interrupted-session recovery.

### Exit criteria

- Tracking starts only after a successful sign-in transaction.
- Tracking stops at sign-out.
- GPS points survive process and database restart.
- Poor accuracy, stationary drift, impossible speed and GPS gaps are marked.
- Route history displays sessions and points.
- Unit and connected tests pass.
- Physical-device screen-lock, background and battery behavior remain pending.

## Phase 6: Offline synchronization

Status: implementation complete; live API end-to-end validation pending.

### Included work

- Connected-network WorkManager jobs with exponential retry and a randomized
  backoff base.
- Private attendance photo upload with local size and SHA-256 verification.
- Attendance events upload after their photo is acknowledged.
- Tracking sessions upload after their sign-in event is acknowledged.
- Bounded GPS batches of up to 500 points with independent acknowledgements.
- Persistent queue retry, conflict, failure and interrupted-upload recovery.
- Secure token refresh through the existing authenticator, device approval
  gating, and server-acknowledged Room sync state.
- Room-backed sync status and a manual Sync Now action.
- Expense metadata and receipt dependency synchronization with server
  acknowledgement.
- Refresh authenticated server expenses and approval decisions into Room,
  preserving unsynchronized local drafts and enabling approved remote expenses
  as claim candidates.
- Display failed-item counts and recent synchronization error details.
- Let an explicit Sync now action requeue terminal failures without deleting
  their local records or error details.

### Validation status

- `.\gradlew.bat testDebugUnitTest connectedDebugAndroidTest`: passed on the
  API 37 emulator.
- Sync API request/response and raw attachment contract tests are included.
- `.\gradlew.bat installDebug`: passed; the app launches to the sign-in screen.
- Live authenticated expense/claim refresh and end-to-end sync remain pending
  because no authenticated session is currently available in the emulator.

## Phase 7: Expense tracker

Status: implementation complete; physical camera and live API validation pending.

### Included work

- Room-backed, offline expense drafts with configurable cached categories.
- Authenticated server expense and approval refresh into Room without
  overwriting unsynchronized local drafts.
- Rear-camera receipt capture into private app storage.
- Integer minor-unit storage and decimal-safe display and totals.
- Month filtering, create/edit/delete draft flows and delete tombstones.
- Attachment-before-expense upload ordering and acknowledged remote deletion.
- Accounts/Super Admin individual approval, audited rejection reasons and
  approved-only monthly claim eligibility.
- Backend ownership, claimed-expense protection and attachment-delete tests.

### Validation status

- `.\gradlew.bat testDebugUnitTest assembleDebug assembleDebugAndroidTest`:
  passed.
- `.\gradlew.bat connectedDebugAndroidTest`: passed on the API 37 emulator.
- Backend tests: passed (27 tests).
- The Android emulator reached the API through the local HTTPS proxy; a test
  login received the expected HTTP 401 response.
- Valid employee sign-in, sync, physical-camera and live authenticated
  workflow validation remain pending.

## Phase 8: Monthly claims

Status: implementation complete; live authenticated Android/API validation
pending.

### Included work

- Room-backed offline monthly claim drafts from eligible expenses and
  approved travel summaries, with integer minor-unit amounts and currency
  validation.
- Approved expenses imported from the server are available as claim
  candidates; already-submitted expenses remain locked.
- Dependency-ordered claim synchronization after referenced expenses;
  submitted expenses and claims are locked.
- Claim submission status, rejection comments, approval state and payment
  history in the employee UI.
- Manager-scoped travel approval queue and decisions in the admin portal.
- Server-finalized GPS travel summaries and explicit session-close sync after
  all local GPS records are acknowledged.
- Multiple closed sessions aggregate into one daily UTC session-start summary
  until it is attached to a claim. Open same-day sessions block claim
  attachment; claimed summaries are immutable.

### Validation status

- Android build, unit tests, instrumentation compilation and connected API
  37 emulator tests passed.
- Backend tests passed (27 tests); PostgreSQL migration upgrade, downgrade
  and re-upgrade passed.
- Admin tests, lint and production build passed.
- Live authenticated Android/API workflows and physical-device/camera
  validation remain pending.

## Phase 9: FastAPI backend

Status: implementation and local validation complete; production deployment
remains deferred.

The backend provides PostgreSQL persistence, authentication and role-based
authorization, attendance, GPS, private attachments, expenses, claims,
approvals, payments, reports and auditing.

### Validation status

- Backend tests passed (27 tests).
- PostgreSQL migration upgrade, downgrade and re-upgrade passed against an
  isolated temporary database.
- Live authenticated Android and admin workflows remain to be validated
  with approved devices.

## Phase 10: React admin portal

Status: implementation present; end-to-end integration validation pending.

The user explicitly approved beginning Phase 10. `admin-web/` provides a
role-aware React, TypeScript and Tailwind workspace connected to the current
FastAPI API.

### Included work

- Login, persistent browser session identity, access-token refresh and API
  error handling; admin web sessions do not require device approval.
- Dashboard, employee CRUD with history-preserving deactivation, department
  directory, employee mobile-login provisioning/reset/disablement, device
  approval, attendance evidence and correction review.
- Scoped tracking-session history, stale indicators and Leaflet route view.
- Mileage, effective-dated reimbursement rates, individual expense and
  receipt review/approval, manager travel approvals, claim approvals and
  payment history.
- Role-scoped reports, CSV export and audit-log access.
- Frontend tests, lint and production build.

### Validation status

- `npm.cmd run build`: passed.
- `npm.cmd test`: passed.
- `npm.cmd run lint`: passed after cleanup.
- Backend pytest and PostgreSQL migration pass in the local Docker environment.
- End-to-end login and API workflows still require the backend to be running
  with an allowed CORS origin.

## Later phases

The detailed phase prompts and exit criteria are in `planning.md`. The user
approved Phase 9 before Android phases 6-8 and later authorized continuing
the Android plan.

- Phases 0-4: complete.
- Phase 5: implemented; physical-device tracking validation pending.
- Phase 6: implemented; live authenticated API validation pending.
- Phase 7: implemented; physical-camera and live API validation pending.
- Phase 8: implemented; live authenticated API validation pending.
- Phase 9: implemented and locally validated.
- Phase 10: implemented; approved-device end-to-end integration pending.
- Phase 11: deployment and production release remain deferred.

Do not start a later phase until the current phase builds and its required
tests pass.

The backend tests and PostgreSQL migration have been run locally. Production
deployment, physical-device validation and live authenticated API integration
remain incomplete.

