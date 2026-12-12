FROM python:3.13-slim

ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1 PIP_NO_CACHE_DIR=1 PORT=8001
WORKDIR /app

COPY requirements.txt .
RUN pip install -r requirements.txt

COPY app ./app
COPY migrations ./migrations
COPY alembic.ini .

RUN useradd --create-home --uid 10001 eventflow && mkdir -p /data/storage && chown -R eventflow /data
USER eventflow

EXPOSE 8001
# Also set in docker-compose.yml. start-period covers waiting for the database and running migrations.
HEALTHCHECK --interval=10s --timeout=5s --start-period=90s --retries=3 \
  CMD python -c "import os,sys,urllib.request; sys.exit(0 if urllib.request.urlopen('http://127.0.0.1:%s/api/v1/health' % os.environ.get('PORT','8001'), timeout=4).status == 200 else 1)"

# 1. Wait for PostgreSQL and apply only new migrations (app/migrate.py).
# 2. Start the API. If migrations fail, the API does not start and the container exits.
# Proxy headers (real client IP) are trusted only from these addresses: localhost and the Docker
# bridge that nginx reaches the container through. Override with FORWARDED_ALLOW_IPS in .env.
ENV FORWARDED_ALLOW_IPS=127.0.0.1,172.16.0.0/12
CMD ["sh", "-c", "python -m app.migrate && exec uvicorn app.main:app --host 0.0.0.0 --port ${PORT} --workers 2 --proxy-headers --limit-concurrency ${LIMIT_CONCURRENCY:-200} --timeout-keep-alive 5 --no-server-header"]
