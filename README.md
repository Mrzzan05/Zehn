# Zehn — Personal Reality Management System

> **AI may interpret reality, but it must never silently define reality.**

Zehn is a **Personal Reality Management System** built as a Bachelor's Computer Engineering graduation project. Rather than storing isolated notes, flat task lists, or chat logs, Zehn maintains an evolving, queryable model of a person's reality — **Observations**, **Entities**, and **Relationships** — with strict boundaries between probabilistic LLM interpretation and authoritative state mutation.

---

## Core Architecture

```text
Human Sentence
   │
   ▼
[1] Observation (immutable raw evidence, persisted first)
   │
   ├──► [2] Extraction Pipeline (OpenAI-compatible LLM or offline Replay)
   │         ├─ Normalization & Bounded Projection
   │         ├─ Semantic Validation against Closed Vocabulary
   │         └─ Rejected Claims ──► [5] Persistent Audit Store (data/audit.db)
   │
   ├──► [3] Reality Engine (sole write authority, atomic per-assertion transactions)
   │         └─ Entity Resolution, Attribute Evolution, Traceable Relationships
   │            ──► [4] SQLite Persistence (data/zehn.db)
   │            ──► Read-Only Reality Snapshot & Projections
   │
   └──► [6] Classification Side Branch (--classify, opt-in & strictly isolated)
             └─ Two-Stage Semantic Firewall (Deeply Immutable Proposals, display only)
```

### Architectural Invariants

- **LLM Output Is Untrusted**: Providers return opaque raw output or raise declared `ProviderError`s; they never resolve entities, write to SQLite, or repair malformed JSON.
- **Reality Engine Owns Truth**: `reality/engine.py` is the only module allowed to mutate `zehn.db`. Every assertion is atomic and idempotent on 7-field replay.
- **Provenance First**: Every `Relationship` traces directly back to `Assertion → Observation`, and every `Attribute` traces to its originating `Observation` history.
- **Physically Isolated Audit**: `data/audit.db` is append-only, schema-versioned (`PRAGMA user_version = 1`), and completely separate from `data/zehn.db`, storing SHA-256 hashed bounded snapshots.
- **Isolated Classification Branch (`I-31`/`I-32`)**: The `reality/classification/` Semantic Firewall runs strictly after Reality completes and leaves `zehn.db`, `audit.db`, and exit codes untouched.

---

## Requirements & Setup

- **Python 3.12+** (tested on Python 3.14.4; PEP 695 `type` aliases require >= 3.12)
- Runtime dependency: `pydantic>=2.13` (HTTP transport uses Python stdlib `urllib.request` only)

```bash
pip install -e ".[dev,web,eval]"
# or minimally:
pip install -r requirements.txt
```

---

## Running the CLI

### 1. Offline Deterministic Replay (No LLM Server Required)

```bash
python -m reality.cli --interactive --claims examples/defense-demo.json -v --fresh
```

### 2. Local LLM via Ollama or LM Studio

```bash
# Ollama (default port 11434) with classification side branch
python -m reality.cli "Sara works at Acme" \
  --model qwen3:4b \
  --llm-url http://127.0.0.1:11434/v1 \
  --classify -v --fresh

# Persian sentence example (UTF-8 & ZWNJ preserved end-to-end)
python -m reality.cli "سارا در شرکت آکمه کار می‌کند" \
  --model qwen3:4b \
  --llm-url http://127.0.0.1:11434/v1 \
  --classify -v

# LM Studio (default http://127.0.0.1:1234/v1)
python -m reality.cli --interactive --model qwen3-8b --classify
```

### 3. Hosted OpenAI-Compatible Endpoint

```bash
python -m reality.cli "Sara works at Acme" \
  --model gpt-4o-mini \
  --llm-url https://api.openai.com/v1 \
  --api-key "$OPENAI_API_KEY" \
  --classify -v
```

---

## Read-Only Projections (`reality/projections.py` — Frozen Read-Only View Layer)

Directly implementing RFC-001's principle that views are derived from Reality without duplicating truth (`Reality Model -> Read-only View`, never a second Reality Model):
- `get_entity_profile(entity_id)` — full entity profile with **RFC-004 §11 attribute provenance**, full attribute evolution history, and incoming/outgoing traceable relationships.
- `get_timeline()` — chronological Observation → Assertions view.
- `detect_fragmentation_candidates(snapshot)` — transparent read-only diagnostic highlighting case and Persian/Arabic letter (`ي/ی`, `ك/ک`, ZWNJ) fragmentation clusters without silently merging entities (detection ≠ resolution).
- `get_graph_projection()` — nodes with degrees + traceable directed edges.

---

## Multi-Model Bilingual Evaluation Suite (`evaluation/`)

Evaluates multiple local LLMs (Ollama/LM Studio) plus optional Cloud Oracle references (`--api-key`, benchmark comparison only) and built-in `Replay-Golden` / `Replay-Adversarial` baselines on 20 curated English & Persian sentences via the single shared `create_runtime()` composition root. Generates JSON, Markdown (with an executive thesis table covering F1, Determinism, Hallucination, JSON Valid, Firewall Reject, Avg Latency, and Provider Err), LaTeX `booktabs` tables, and comparison charts:

```bash
# Offline deterministic baselines (generates JSON, Markdown, LaTeX tables & PNG chart)
python -m evaluation.runner --include-baselines --repeats 2 --out-dir evaluation/out

# Multi-model local comparison on RTX 4050 (Ollama / LM Studio)
python -m evaluation.runner \
  --include-baselines \
  --model qwen3-4b=qwen3:4b@http://127.0.0.1:11434/v1 \
  --model gemma3-4b=gemma3:4b@http://127.0.0.1:11434/v1 \
  --repeats 3 \
  --out-dir evaluation/out
```

See [RTX 4050 LLM Selection Guide](docs/knowledge/llm-selection-rtx4050.md) for hardware-optimized local model recommendations.

---

## Optional Demonstration UI (`web/`)

> **Optional Demonstration UI — Not part of the Reality Engine.**
> Removing the entire `web/` package has zero impact on Zehn's core architecture, tests, or CLI.

A frozen, zero-build FastAPI presentation layer built strictly over `reality.cli.create_runtime()` and read-only projections (`reality.projections`, `reality.audit_diagnostics`). Enforced by AST tests to contain zero SQL, zero repository access, zero provider/firewall wiring, and zero domain rules:

```bash
python -m uvicorn web.app:app --reload --port 8000
```

Displays live ingestion (real LLM or offline Replay), interactive SVG Reality Graph, Entity Profiles & Attribute Evolution History, Relationship Provenance Trace, Persistent Audit Store (`audit.db`), Fragmentation Diagnostics, and the isolated Classification Side Branch (`--classify`).

---

## Running Tests

```bash
python -m pytest tests -q
```

All architectural boundaries (module import direction, deep immutability, zero SQL in CLI/orchestrator, zero HTTP in core, validation-engine contract equivalence, and shared transport behavior over loopback HTTP) are verified automatically.

---

## Documentation

- [Project Identity](docs/00_PROJECT.md) & [Architecture](docs/01_ARCHITECTURE.md)
- [Architectural Decisions](docs/02_DECISIONS.md) & [ADRs](docs/adr/)
- [RFC Index](docs/rfc/RFC_INDEX.md):
  - [RFC-001: Reality Model](docs/rfc/RFC-001-reality-model.md)
  - [RFC-002: Semantic Proposal & Semantic Firewall](docs/rfc/RFC-002-semantic-firewall.md)
  - [RFC-003: Extraction Pipeline & Provider Boundary](docs/rfc/RFC-003-extraction-pipeline.md)
  - [RFC-004: Assertion Engine, Orchestration & Persistent Audit](docs/rfc/RFC-004-assertion-engine.md)
  - [RFC-005: Context Generation](docs/rfc/RFC-005-context-generation.md)
- [Glossary](docs/05_GLOSSARY.md) & [Roadmap](docs/04_ROADMAP.md)
- [RTX 4050 LLM Selection Guide](docs/knowledge/llm-selection-rtx4050.md)
- [Related Work Comparison](docs/knowledge/related-work-comparison.md)
- [Threats to Validity](docs/knowledge/threats-to-validity.md)
- [Known Limitations](docs/knowledge/known-limitations.md)
- [5-Minute Thesis Defense Demo Script](docs/knowledge/defense-demo-script.md)
- [Reproducibility Guide](docs/knowledge/reproducibility.md)
