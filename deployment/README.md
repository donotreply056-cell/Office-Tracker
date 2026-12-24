# OfficeTrack Deployment

This directory contains the Docker Compose configuration for deploying the
OfficeTrack API, PostgreSQL and admin portal to Coolify.

## Coolify

Use the `coolify/` Compose application from this repository. Coolify should
provide the public HTTPS domains and routes:

- API: `https://api.example.com`
- Admin: `https://admin.example.com`

Before deployment, create the application environment variables described in
[`coolify/.env.example`](./coolify/.env.example). Set `VITE_API_BASE_URL` to
the public API URL ending in `/api/v1`, set CORS to the public admin origin,
and use unique secrets/passwords. A PostgreSQL password should be URL-safe
unless the composed `DATABASE_URL` is separately percent-encoded.

The API container runs Alembic migrations before starting Uvicorn. The
PostgreSQL and API services depend on their health checks.

The Android application is not a web deployment target. Deploy the API/admin
components to Coolify, then build and distribute the signed Android APK
separately.

