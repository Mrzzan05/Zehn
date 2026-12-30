# Zehn v2 — Independent Docker Deployment

This guide deploys the Zehn FastAPI server (`web/app.py` + `reality/` + `voice/`)
independently of a developer laptop so the Android client can connect over LAN,
VPN/Tailscale, or a cloud VPS without needing USB `adb reverse`.

## Quick Start (Lightweight — Android Speech / Gemini API)

```bash
# Optional: export your Gemini key in the host shell (never commit it)
export GEMINI_API_KEY="your-key-here"

docker compose up --build -d
curl http://127.0.0.1:8000/api/health
```

## Full Offline Voice Build (Local CPU `faster-whisper`)

```bash
ZEHN_INSTALL_VOICE=true docker compose up --build -d
```

## Connecting to Local Ollama on the Host Machine

`docker-compose.yml` maps `host.docker.internal` to the host gateway. In Zehn
Android Settings set:
- **Server URL:** `http://<server-ip-or-tailscale-host>:8000`
- **LLM Base URL (if using host Ollama):** `http://host.docker.internal:11434/v1`
- **LLM Base URL (if using Gemini directly):** `https://generativelanguage.googleapis.com/v1beta/openai`

## Persistence & Backups

Both SQLite databases (`data/zehn.db` and `data/audit.db`) are bind-mounted at
`./data:/app/data`. Backing up `./data/` preserves the complete immutable
Observation history, Assertions, Reality Model, curation history, and Audit trail.
