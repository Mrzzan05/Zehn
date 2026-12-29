# Reproducibility Guide (Zehn v1.0-thesis)

This document records the exact hardware, software versions, model digests, and commands required to reproduce Zehn's automated test suite, live demonstrations, and multi-model bilingual evaluation results.

---

## 1. Reference Environment

| Component | Verified Value |
|---|---|
| **Operating System** | Windows 11 (x86_64) |
| **Python** | `3.14.4` (minimum supported: Python `>= 3.12` for PEP 695 `type` aliases) |
| **Core Runtime Dependency** | `pydantic 2.13.4` (zero third-party HTTP dependencies; transport uses stdlib `urllib.request`) |
| **Optional Dependencies** | `pytest 9.0.3`, `fastapi 0.136.3`, `uvicorn 0.49.0`, `httpx 0.28.1`, `matplotlib 3.10.9` |
| **GPU** | NVIDIA GeForce RTX 4050 Laptop GPU (`6,141 MiB` VRAM, Driver `616.92`) |
| **System RAM** | 16 GB |
| **Local LLM Runtime** | Ollama `0.34.4` serving OpenAI-compatible API at `http://127.0.0.1:11434/v1` |

---

## 2. Evaluated Local Models (Ollama)

```powershell
ollama pull gemma3:4b
ollama pull qwen3:4b
```

| Model Tag | Ollama ID | Size on Disk | GPU/CPU Fit (RTX 4050, 4K ctx) | Role in Evaluation |
|---|---|---:|---|---|
| `gemma3:4b` | `68ceab7e468a` | 3.4 GB | 100% GPU | Recommended live demo model (`p50 = 1.49s`, highest overall F1 `0.530`) |
| `qwen3:4b` | `359d7dd4bcda` | 2.5 GB | 100% GPU (3.2 GB VRAM) | Thinking-model reasoning comparison (`0.0%` zero-signal hallucination, `p50 = 75.4s`) |
| `qwen-local:latest` | `3d855a63143d` | 4.7 GB | 82% GPU / 18% CPU spill (5.1 GB) | Prior-generation 7B baseline (`F1 = 0.400`, `Determ = 20.0%`) |

---

## 3. Installation & Setup

```powershell
git clone <repository-url>
cd "!zehn demo"
py -3.14 -m pip install -e ".[dev,web,eval]"
```

---

## 4. Reproducing the Automated Test Suite (`735` Tests)

```powershell
py -3.14 -B -m pytest tests -p no:cacheprovider -q
```

Expected result: **`735 passed`** (all architectural AST boundary contracts, extraction/classification firewalls, Reality Engine atomicity/idempotency, persistent audit store, read-only projections, shared runtime composition, evaluation harness, and optional Demo UI tests).

---

## 5. Reproducing the Demonstrations

### Offline Deterministic Replay (No LLM Required)

```powershell
py -3.14 -m reality.cli --interactive --claims examples/defense-demo.json -v --fresh
```

Or single sentence:

```powershell
py -3.14 -m reality.cli "Mehrsan studies at Urmia University." --claims examples/defense-demo.json -v --fresh
```

### Live Local Bilingual CLI (`gemma3:4b` on Ollama)

```powershell
py -3.14 -m reality.cli "Sara works at Acme" --model gemma3:4b --llm-url http://127.0.0.1:11434/v1 --classify -v --fresh
py -3.14 -m reality.cli "سارا در شرکت آکمه کار می‌کند" --model gemma3:4b --llm-url http://127.0.0.1:11434/v1 --classify -v
```

### Optional Demonstration Web Explorer

```powershell
py -3.14 -m uvicorn web.app:app --port 8000
```

Open `http://127.0.0.1:8000` (see [defense-demo-script.md](defense-demo-script.md) for the full 5-minute walkthrough).

---

## 6. Reproducing the Multi-Model & Ablation Evaluations

### Main 3-Repeat Bilingual Multi-Model Benchmark (`evaluation/out/`)

```powershell
py -3.14 -u -m evaluation.runner `
  --include-baselines `
  --model gemma3-4b=gemma3:4b@http://127.0.0.1:11434/v1 `
  --model qwen-local=qwen-local:latest@http://127.0.0.1:11434/v1 `
  --model qwen3-4b=qwen3:4b@http://127.0.0.1:11434/v1 `
  --repeats 3 `
  --timeout 180 `
  --out-dir evaluation/out
```

### Structured-Output Ablation (`evaluation/out/ablation_no_schema/`)

```powershell
py -3.14 -u -m evaluation.runner `
  --model gemma3-4b-no-schema=gemma3:4b@http://127.0.0.1:11434/v1 `
  --model qwen-local-no-schema=qwen-local:latest@http://127.0.0.1:11434/v1 `
  --no-structured-output `
  --repeats 2 `
  --timeout 180 `
  --out-dir evaluation/out/ablation_no_schema
```

*Note:* Every evaluation run uses isolated temporary SQLite directories (`tempfile.TemporaryDirectory`) and never touches workspace `data/zehn.db` or `data/audit.db`.
