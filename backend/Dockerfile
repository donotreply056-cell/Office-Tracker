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
COPY entrypoint.sh ./entrypoint.sh
RUN chmod 0755 ./entrypoint.sh
USER officetrack

EXPOSE 8000
HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
    CMD python -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8000/health', timeout=3)" || exit 1
CMD ["/app/entrypoint.sh"]
