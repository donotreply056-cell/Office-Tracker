# OfficeTrack Security and Privacy

## Phase 0-5 Android posture

The Phase 0-5 app has typed authentication, secure local session storage,
Room persistence, attendance capture and duty-only foreground tracking. It
has no real backend or employee-data synchronization. The login screen uses
configured server endpoints; no production fake login is present.

The project must not contain:

- passwords or access tokens;
- signing keys or keystores;
- private certificates;
- employee photos or receipt images;
- database dumps;
- production URLs or credentials;
- personal test data.

Use environment-specific local configuration and keep secrets outside source
control.

## Required controls for later phases

### Employee privacy

- Explain the purpose and retention period of location and photo evidence.
- Obtain clear notice before enabling duty tracking.
- Collect location only during an active duty session.
- Show a visible ongoing tracking notification.
- Do not access unrelated personal phone content or the personal gallery.
- Document Android manufacturer restrictions and tracking limitations.

### Android security

- Store credentials using Android Keystore-backed secure storage.
- Never store plain-text passwords.
- Encrypt sensitive local data.
- Protect the database and private attachment files.
- Use HTTPS for all server communication.
- Handle logout, device revocation and lost-device procedures explicitly.

### Server and administration

- Enforce permission, role-scope and ownership checks on the server.
- Keep private attachments outside public web directories.
- Log sensitive administrative and financial actions.
- Use approval workflows and immutable financial snapshots.
- Define retention, deletion and backup/restore procedures.
- Review applicable Indian data protection and employment requirements before
  rollout.

### Development security

- Keep `local.properties`, keystores and environment files ignored.
- Keep emulator HTTPS private keys in the ignored `backend/.dev-certs/`
  directory. The self-signed development CA is trusted only by the Android
  debug variant; do not use it for production or release builds.
- Review Gradle dependencies and Android permissions before adding them.
- Run security review and dependency checks before production release.
- Never log access tokens, passwords or private employee data.

## Phase 9 backend posture

- Passwords are stored with Argon2 hashes; raw refresh tokens are not stored.
- Employee mobile login accounts are provisioned and managed by authorized
  administrators. Initial and reset passwords are accepted only for hashing;
  responses and audit records never contain password values or hashes.
  Password reset, username change and account disablement revoke existing
  employee sessions. Mobile devices still require registration and approval.
- Access JWTs expire after 15 minutes by default. Refresh tokens rotate on
  use, are hashed in storage, and are bound to an approved device. Logout
  advances the device token version to invalidate every access token for that
  device immediately.
- New employee devices are pending until an HR administrator or super
  administrator approves them. Revoked devices and outdated access-token
  versions are rejected by API dependencies.
- Employees may access only their own records. Managers are limited to
  employees assigned to them; accounts and HR access is permission-gated.
- Super administrators manage custom role permissions and assignments.
  Custom roles cannot be assigned to super-administrator or employee
  accounts. Changes revoke affected sessions, and base employee/manager
  reporting scope remains server-enforced.
- Employee deactivation preserves linked business history, blocks employee
  authentication, and revokes existing device sessions and refresh tokens.
- GPS upload batches are capped at 500 points; attachments are streamed with
  a configurable 15 MiB default cap, allowed MIME types, file-signature and
  SHA-256 checks. Files are stored in a private volume and downloads require
  authorization.
- Financial values use decimal database and API types. Submitted claims are
  locked; approval, rejection, payment and administrative actions are
  audited.
- Individual expenses remain pending until an Accounts or Super Admin
  decision. Rejections require a reason and return to pending after an
  employee changes the expense. Only approved expenses may enter a monthly
  claim; the server enforces this rule.
- Daily mileage aggregates closed duty sessions by UTC session-start date.
  An unclaimed summary can be recalculated; attaching it to a claim freezes
  the approved travel snapshot. A claim cannot attach a summary while a
  same-day tracking session is open.
- Configure unique high-entropy `JWT_SECRET` and local database passwords
  outside source control. The example environment file contains placeholders
  only.

This backend is not production-ready by itself. Public deployment still
requires HTTPS termination, request-rate limiting (especially on login),
monitoring, database and attachment backups, restore tests, retention and
deletion workflows, a privacy/legal review, and a security review. The
current Android client does not yet surface pending-device approval.

### Admin web browser session and location privacy

- The access token is kept in JavaScript memory and is not persisted across
  browser restarts. The rotating refresh token is stored in
  `sessionStorage`; the API does not currently offer HttpOnly-cookie sessions.
- A non-secret generated browser UUID is stored in `localStorage` to bind
  refresh tokens and support revocation. Admin web sessions do not require
  device approval; mobile app registration and approval remain enforced.
- Serve the portal and API over HTTPS in production, restrict API CORS to the
  exact portal origin, and apply a restrictive Content Security Policy.
- Map tile requests can disclose the viewer's IP address and approximate map
  area to the tile provider. Configure only an organization-approved provider
  and review its privacy/usage terms; the portal does not choose a provider by
  default.
- The portal hides navigation by effective permission for usability, while
  all sensitive reads and writes remain protected by backend authorization
  and employee/manager scope.

### Phase 2 session policy

- First login always requires server authentication.
- Access and refresh tokens are stored through Android Keystore-backed
  encryption.
- A previously authenticated session may unlock offline for no more than
  30 days after the last successful server authentication.
- Server-authenticated sessions are revalidated when network access is
  available.
- A 401 or 403 response clears stored credentials and profile without deleting
  the installation identity or offline business records.
- Logout and device revocation clear local credentials, even when the server
  request fails.
- The API base URL is configured at build time; no production URL or token
  is committed.

### Phase 3 database posture

- Room stores metadata and sync queue records, not image blobs.
- Private attachment file paths and checksums are stored as metadata.
- Database migrations are explicit and schema-exported.
- Sync queue records survive process and database restart.
- Continuous duty GPS tracking remains deferred to Phase 5.

### Phase 4 attendance posture

- Camera and location permissions are requested only for attendance capture.
- The front camera is used only for attendance evidence; no face recognition
  is performed.
- Attendance photos are stored in private app storage, not in Room blobs.
- Photo metadata includes the private file URI, MIME type, size and SHA-256.
- A successful local attendance transaction writes attachment metadata,
  attendance event and sync queue entries together.
- Location is acquired once at attendance capture; continuous tracking
  remains deferred to Phase 5.
- Permission denial and unavailable camera/location states are visible to the
  employee.

### Phase 5 tracking posture

- Tracking starts only after a successful local sign-in transaction.
- Tracking stops immediately after a successful local sign-out transaction.
- A visible foreground notification identifies active duty tracking.
- Location updates use the Fused Location Provider and are sampled at 30
  seconds with 50-metre minimum displacement.
- GPS quality, gaps and excluded points are stored for auditability.
- No continuous tracking occurs before sign-in or after sign-out.
- Android background execution, manufacturer battery restrictions and
  screen-lock behavior require physical-device validation.

