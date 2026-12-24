# OfficeTrack Admin

Role-aware React, TypeScript and Tailwind administration portal for the
OfficeTrack FastAPI service.

## Local development

From PowerShell:

```powershell
cd D:\Softwares\Office-Tracker\admin-web
Copy-Item .env.example .env.local
notepad .env.local
npm.cmd install
npm.cmd run dev
```

Set `VITE_API_BASE_URL` to the backend `/api/v1` URL. The API must allow the
portal's exact origin in `CORS_ORIGINS`; do not use a wildcard for an
authenticated deployment.

The map defaults to the public OpenStreetMap tile endpoint in production Compose
configuration. Set `VITE_MAP_TILE_URL` and `VITE_MAP_ATTRIBUTION` to another
organization-approved provider if required. Map tile requests disclose the
viewer's IP and approximate viewport to that provider.

Admin portal login identifies the client as `Web` and does not call the
mobile `/devices/register` endpoint or require device approval. The browser
identifier remains bound to session refresh and can be revoked by an
administrator. Mobile app devices continue to require registration and
approval; the first super-administrator device is automatically trusted by
the API to bootstrap approvals.

## Checks

```powershell
npm.cmd test
npm.cmd run lint
npm.cmd run build
```

`npm run build` type-checks TypeScript and emits the static site to `dist/`.
No production server, HTTPS, CSP, or proxy configuration is included; those
belong to the deferred deployment phase.

## Portal areas

- Dashboard and role-scoped reports/CSV exports.
- Employee create/read/update and soft-deactivation/reactivation; department
  directory, employee mobile-login provisioning/password reset/disablement,
  and mobile-device approvals.
- Attendance evidence, photo preview and append-only correction history.
- Tracking history, stale status, route map and GPS quality.
- Mileage and effective-dated reimbursement rates.
- Finance expense/receipt review, claim approvals and payments.
- Super-administrator audit log.
- A separate Settings menu for custom roles, permission selection and
  assignments to existing HR, manager and accounts login accounts.

The portal uses the backend as its authorization boundary. Custom role
changes replace built-in feature permissions and revoke affected sessions;
employee and manager data scope remains tied to the account's organization
assignment. Super-administrator and employee role assignments are protected.
The portal provisions employee-only mobile login accounts; administrator
account provisioning remains a backend CLI operation. Policy/retention
configuration and a full employee profile detail endpoint are not currently
available. Browser access tokens are kept in memory; rotating refresh tokens
are stored in tab-scoped
`sessionStorage`, and the generated browser device UUID is stored in
`localStorage` for refresh-token binding and revocation.

Backend integration cannot be end-to-end tested until Python and PostgreSQL
are available and the API is running with a development CORS origin.
