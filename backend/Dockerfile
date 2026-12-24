FROM python:3.12-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    ATTACHMENT_DIRECTORY=/var/lib/officetrack/attachments

WORKDIR /app
COPY pyproject.toml ./
COPY app ./app
RUN pip install --no-cache-dir . \
    && addgroup --system officetrack \
    && adduser --system --ingroup officetrack officetrack \
    && mkdir -p /var/lib/officetrack/attachments \
    && chown -R officetrack:officetrack /var/lib/officetrack

COPY alembic.ini ./
COPY alembic ./alembic
USER officetrack

EXPOSE 8000
HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
    CMD python -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8000/health', timeout=3)" || exit 1
CMD ["sh", "-c", "alembic upgrade head && exec uvicorn app.main:app --host 0.0.0.0 --port 8000"]
