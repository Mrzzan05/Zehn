# Zehn v2 — Independent Server Container (FastAPI + Reality Engine + Optional Local Voice STT)
# Lightweight cloud/Android-speech build (default):
#   docker build -t zehn-server .
# Full offline local Whisper STT build:
#   docker build --build-arg INSTALL_VOICE=true -t zehn-server:voice .

FROM python:3.12-slim

ARG INSTALL_VOICE=false

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1

WORKDIR /app

# Install minimal runtime deps (ffmpeg libs only when local faster-whisper is requested)
RUN if [ "$INSTALL_VOICE" = "true" ]; then \
        apt-get update && apt-get install -y --no-install-recommends libgomp1 && rm -rf /var/lib/apt/lists/*; \
    fi

COPY pyproject.toml README.md ./
COPY reality ./reality
COPY voice ./voice
COPY web ./web

RUN pip install --upgrade pip \
    && if [ "$INSTALL_VOICE" = "true" ]; then \
        pip install ".[web,voice]"; \
    else \
        pip install ".[web]"; \
    fi

RUN useradd --create-home --shell /bin/bash zehn \
    && mkdir -p /app/data \
    && chown -R zehn:zehn /app/data

USER zehn

VOLUME ["/app/data"]
EXPOSE 8000

HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
    CMD python -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8000/api/health', timeout=3)"

CMD ["uvicorn", "web.app:app", "--host", "0.0.0.0", "--port", "8000"]
