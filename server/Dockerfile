FROM python:3.13-slim
WORKDIR /srv
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY app ./app
COPY entrypoint.sh /usr/local/bin/entrypoint.sh
# Wird beim Release-Build gesetzt (Workflow „Server-Image“); lokal gebaut steht hier „dev“.
ARG TIKR_VERSION=dev
LABEL org.opencontainers.image.version=$TIKR_VERSION
ENV ZE_DB_PATH=/data/zeiterfassung.db \
    TIKR_VERSION=$TIKR_VERSION \
    PYTHONUNBUFFERED=1
VOLUME /data
EXPOSE 8000
HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
  CMD ["python", "-c", "import urllib.request,sys; sys.exit(0 if urllib.request.urlopen('http://127.0.0.1:8000/health', timeout=4).status == 200 else 1)"]
# Gibt die root-Rechte ab, auch bei vorhandenen Datenordnern, die noch root gehören.
ENTRYPOINT ["sh", "/usr/local/bin/entrypoint.sh"]
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000", "--proxy-headers"]
