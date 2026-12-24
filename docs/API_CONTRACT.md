# OfficeTrack API contract

Base path: `/api/v1`. OpenAPI is available at `/docs` in a running local
development server. All timestamps sent by clients must include a UTC offset;
the server stores timestamps in UTC. Employee data is scoped by server-side
ownership, organization-scope and permission checks.

## Authentication and devices

`POST /auth/login` accepts `username`, `password`, and the installation
`device_id`; `platform` is optional and defaults to `Android`. Admin portal
login sends `platform: "Web"` and does not call `/devices/register`. Web
sessions for non-employee roles are activated at login; employee accounts
cannot use web login. The browser identifier remains bound to refresh and
revocation. It returns `access_token`, `refresh_token`,
`access_expires_in`, `refresh_expires_in`, and `profile` (`id`, `name`,
`email`, `role`, `access_role_name`, `permissions`). Existing Android clients
ignore the additional profile fields; the admin portal uses the effective
permission list for navigation.

`POST /auth/refresh` accepts `refresh_token` and `device_id`, revokes the
presented refresh token, and returns a replacement token pair with expiry
seconds. Refresh tokens are opaque, stored hashed, device-bound, and
single-use. `POST /auth/logout` revokes that device's refresh tokens and immediately
invalidates all access tokens from that device. `GET /auth/me` returns the
profile.

`POST /devices/register` accepts `device_id`, `platform`, and `app_version`
for mobile app registration. New mobile devices are `PENDING`; a super
administrator's first device is trusted to bootstrap administration. HR
administrators and super administrators can review `GET /admin/devices` and approve with
`POST /admin/devices/{device_id}/approve`. Until approval, employee
credentials can be used to register the device, but normal API operations
and refresh are denied. `POST /devices/revoke` revokes the current user's
device, or another device for a super administrator. Device list entries
include the associated `employee_id` and `employee_name` when the device
belongs to an employee login; administrator browser devices return `null`
for both fields.

## Employee administration

- `POST /admin/employees` creates an employee record.
- `GET /admin/employees` returns active employees; HR and super admins may
  pass `include_inactive=true` to include archived records. Managers remain
  limited to active direct reports.
- `GET /admin/employees/{id}` returns one employee to HR and super admins.
- `PUT /admin/employees/{id}` updates employee details and active status.
  Setting `active=true` reactivates an archived record.
- `DELETE /admin/employees/{id}` deactivates an employee without deleting
  attendance, GPS, expense, or claim history. The employee's existing device
  sessions and refresh tokens are revoked. Active direct reports must be
  reassigned before deactivation.
- `GET /admin/employees/{id}/login-account` returns whether a mobile login is
  configured and, if so, its username, role and active status. Passwords and
  password hashes are never returned.
- `PUT /admin/employees/{id}/login-account` creates an employee mobile login
  or updates its username, active status, and optionally its password.
  Initial and reset passwords must be at least 12 characters.
  Password resets, username changes and account disablement invalidate the
  employee's existing sessions. The endpoint requires `employees.manage`;
  non-employee accounts linked to the employee are not modified by this flow.
  The account remains mobile-only, and a new mobile device still requires
  registration and administrator approval.

## Attendance and tracking

- `POST /attendance/events`: one UUID event with `SIGN_IN` or `SIGN_OUT`,
  device timestamp/timezone, coordinates, accuracy, optional device ID and a
  required completed attendance-purpose photo attachment. Exact retries are
  acknowledged; reuse of the UUID with a different payload conflicts.
- `GET /attendance/my-history`: caller's events.
- `GET /admin/attendance`, `GET /admin/attendance/{id}`: HR/admin search and
  manager-scoped review. Admin responses include the event owner's
  `employee_id` and `employee_name` to support employee-linked review.
- `POST /admin/attendance/{id}/corrections`: appends an audited correction;
  it never overwrites the original event.
- `GET /admin/attendance/{id}/corrections`: returns the correction history.
- `POST /tracking/sessions`: creates a session only when its start falls
  inside a server-accepted sign-in/sign-out interval. If the matching sign-out
  was already received during offline synchronization, the session is created
  closed so its delayed GPS points can still be reconciled.
- `POST /tracking/sessions/{id}/locations/batch`: accepts 1-500 GPS points,
  acknowledges each UUID independently, deduplicates by ID and by
  `(session_id, sequence_number)`, and reports quality exclusion reasons.
  Points can be uploaded after sign-out for offline reconciliation, but
  timestamps beyond the recorded duty interval are excluded. The server
  recalculates raw and validated distance from sequence-ordered points after
  each batch, so late/out-of-order batches do not double-count mileage.
- `POST /tracking/sessions/{id}/close` accepts an optional timezone-aware
  `ended_at`. Closing recalculates GPS quality against the final duty interval
  before aggregating mileage. The Android worker calls it only after every
  locally queued point for that session has a server acknowledgement.
- `GET /tracking/my-history`,
  `GET /admin/tracking` (recent history), `GET /admin/tracking/active`,
  `GET /admin/tracking/{id}/route`, and
  `GET /admin/tracking/{id}/summary`: session lifecycle and scoped route
  history. Active listings include last-received time and a stale flag; they
  do not imply a live device connection. Admin tracking listings include
  `employee_id` and `employee_name` for linked employee accounts.

Daily travel summaries use the UTC date of the tracking session's start and
aggregate all closed sessions for that employee and date. A later same-day
session can update an unclaimed summary, returning its approval state to
`PENDING` when the totals change. Attaching a summary to a claim freezes it;
new GPS points for that date are rejected with
`travel_summary_finalized`. A claim cannot attach a summary while a same-day
tracking session is open. `GET /approvals/travel-queue` returns positive-
distance summaries for HR administrators and managers (managers see direct
reports only).
`POST /travel/summaries/{id}/manager-decision` requires an approval distance
no greater than the server-validated distance, or a comment when rejecting.
`GET /travel/my-approved-summaries` returns approved summaries not already
referenced by a claim, with the effective-dated reimbursement rate and
server-calculated amount when a rate exists.

Raw and validated mileage remain distinct. The petrol report is an
unapproved estimate using effective-dated rates; it is not a payment amount.
The response includes the currency when there is one complete estimate and
grouped totals when multiple rate currencies apply. If any session lacks an
effective rate, an overall estimate is withheld.

## Attachments, expenses and claims

- `POST /attachments/initiate` reserves an attachment UUID, purpose
  (`ATTENDANCE` or `RECEIPT`), MIME type, byte size and SHA-256.
- `PUT /attachments/{id}/content` streams the raw file body. The configured
  cap, allowed MIME type, file signature, byte count and checksum are checked
  before completion.
- `GET /attachments/{id}` and `GET /attachments/{id}/download` require
  ownership or authorized HR/manager/accounts scope. Accounts may access
  receipt-purpose attachments, not attendance-purpose photos.
- `DELETE /attachments/{id}` is idempotent for the owner and removes only
  unreferenced attachment metadata and private content; an attachment still
  referenced by attendance or an expense returns 409.
- `GET /expenses/categories`, `POST /expenses`, `PUT /expenses/{id}` and
  `GET /expenses/my-expenses`: authenticated expense records with approval
  status and rejection reason. `DELETE /expenses/{id}` idempotently removes
  an unclaimed draft. Amounts use decimal precision; only owners can edit or
  delete unsubmitted expenses. An edit resets a rejected expense to pending.
- `POST /admin/expenses/{id}/decision`: Accounts or Super Admin may approve
  or reject an unclaimed pending expense; rejection requires a reason. The
  decision and actor are audited.
- `GET /admin/expenses` accepts an optional `approval_status` filter
  (`PENDING`, `APPROVED`, or `REJECTED`) so the Admin Approvals page can show
  approved expense history separately from pending review.
- `POST /claims`, `PUT /claims/{id}`, `GET /claims/my-claims`,
  `GET /claims/{id}`, `GET /claims/{id}/items`, and
  `POST /claims/{id}/submit`: one claim per employee/month/year; drafts accept
  only owned, approved expenses or approved travel-summary references.
  Amounts and snapshots for referenced items are calculated from server data
  on submission; a single expense or travel summary cannot appear in multiple
  claims. All items in one claim must use the same currency. Submitted claims
  are locked.
- `GET /approvals/manager-queue` and
  `POST /claims/{id}/manager-decision`: managers see direct reports only;
  super administrators may review all submitted claims. Rejections require
  a reason.
- `GET /approvals/accounts-queue` and
  `POST /claims/{id}/accounts-decision`: accounts review after manager
  approval; rejections require a reason.
- `POST /claims/{id}/payment` records an audited payment equal to the
  approved claim total. `GET /claims/{id}/payments` exposes payment details
  only to the owner or authorized finance/admin roles.
- `GET` and `POST /admin/reimbursement-rates`: read and append
  non-overlapping effective-dated rates; historical rates are not edited.
- `GET /admin/expenses`: finance-scoped expense review with employee metadata,
  optional employee/date filters, and a bounded result size.
- `GET /payments/queue` and `GET /admin/payments`: approved claims awaiting
  payment and finance-scoped payment history.
- `POST /admin/expenses/categories`: adds a category.

## Reports and administration

Authenticated reporting endpoints are `GET /reports/attendance`,
`/reports/travel`, `/reports/petrol`, `/reports/expenses`, `/reports/claims`,
and `/reports/export`. Query reports with `start_date` and `end_date`
(`YYYY-MM-DD`). CSV export is restricted by role and manager scope.
Every CSV report includes `employee_name` alongside `employee_user_id` to
make exported records easier to identify.
`GET /admin/employees` and `POST /admin/employees` provide employee
administration. `GET` and `POST /admin/departments` manage departments.
`GET /admin/audit-logs` is super-administrator-only. Report periods are
limited to 366 days.

## Access control

All access-control endpoints require a super-administrator account:

- `GET /admin/access-control/permissions` returns the assignable permission
  catalog.
- `GET` and `POST /admin/access-control/roles` list and create custom roles.
- `PUT` and `DELETE /admin/access-control/roles/{id}` update or delete a
  custom role. Deletion is rejected while users are assigned.
- `GET /admin/access-control/users` lists existing login accounts.
- `PUT /admin/access-control/users/{id}/role` assigns a custom role or
  restores the account's built-in permissions with `access_role_id: null`.

Super-administrator and employee accounts cannot be assigned custom roles;
administrator login accounts continue to be provisioned through the backend
CLI, while employee mobile login accounts are managed through the employee
administration endpoints above. For HR, manager and accounts users, an
assigned custom role replaces the built-in feature permissions. The account's
base role and employee/manager reporting
assignment continue to determine organization scope. Permission changes and
assignments are audited and revoke the affected users' sessions; users must
sign in again to receive their updated permissions.

## Error behavior

Validation errors return HTTP 422. Missing or invalid authentication returns
401; insufficient permission/team scope returns 403 (or 404 for private resources
where existence is concealed); duplicate state transitions and conflicting
UUIDs return 409. GPS batch validation is per record so accepted points are
acknowledged separately from rejected/conflicting items.

The Android sync worker uploads attendance and receipt attachments before
their dependent records, then tracking sessions and bounded GPS batches. It
finalizes a tracking session only after every local GPS queue item is
acknowledged. Claim submission waits for referenced expenses to synchronize,
creates or updates the claim idempotently, and marks it submitted locally only
after server acknowledgement. Expense deletion removes the server draft before
its now-unreferenced receipt; local expense and receipt data are removed only
after server acknowledgement. Per-record GPS acknowledgements are applied
independently. A pending device remains queued until approval.
