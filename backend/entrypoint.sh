#!/bin/sh
set -eu

if [ -z "${DATABASE_URL:-}" ]; then
  exec python -c 'import os
from urllib.parse import quote

env = os.environ.copy()
env["DATABASE_URL"] = "postgresql+psycopg://{}:{}@{}:{}/{}".format(
    quote(env["POSTGRES_USER"], safe=""),
    quote(env["POSTGRES_PASSWORD"], safe=""),
    env.get("POSTGRES_HOST", "db"),
    env.get("POSTGRES_PORT", "5432"),
    quote(env.get("POSTGRES_DB", "officetrack"), safe=""),
)
os.execvpe("sh", ["sh", "-c", "alembic upgrade head && exec uvicorn app.main:app --host 0.0.0.0 --port 8000"], env)' 
fi

exec sh -c "alembic upgrade head && exec uvicorn app.main:app --host 0.0.0.0 --port 8000"
