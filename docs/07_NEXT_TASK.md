# Zehn Next Task

## Current Objective

### Title

Thesis Completion: Evaluation Suite, Read-Only Projections & Interactive Demo

### Description

Complete Zehn for Bachelor's thesis defense without breaking any frozen RFC-001–RFC-004 invariants:

1. Synchronize all RFCs, ADRs, packaging (`pyproject.toml`), root `README.md`, and helper scripts (completed).
2. Build a multi-model bilingual (Persian + English) evaluation benchmark suite generating thesis-ready comparison reports (`evaluation/`).
3. Add strictly read-only Reality Model projections (entity profile, attribute provenance & history, relationship timeline, entity fragmentation diagnostics) over `get_reality_snapshot()` with zero schema/write-path changes.
4. Build a lightweight read-only + ingestion web demo UI (FastAPI) showcasing the Reality Graph, Provenance Trace, Persistent Audit Store, and Isolated Classification Side Branch.

### Acceptance Criteria

- All existing 708+ tests remain green with zero weakened assertions.
- All new features have unit, integration, and AST boundary tests.
- Evaluation harness runs both offline (deterministic replay / `StubLLMServer`) and live (Ollama / LM Studio / hosted OpenAI-compatible models) and outputs JSON + academic Markdown/LaTeX tables.
