# Zehn RFC Index

This directory contains the architectural contracts, boundaries, and invariants of Zehn.

## RFC List

| RFC | Title | Status | Primary Code Modules |
|---|---|---|---|
| [RFC-001](RFC-001-reality-model.md) | Reality Model | Active (Foundational) | `reality/schemas.py`, `reality/engine.py`, `reality/repository.py` |
| [RFC-002](RFC-002-semantic-firewall.md) | Semantic Proposal & Semantic Firewall | Active | `reality/classification/*`, `reality/bounded_snapshot.py`, `reality/providers/classification.py` |
| [RFC-003](RFC-003-extraction-pipeline.md) | Extraction Pipeline & Provider Boundary | Active | `reality/extraction/*`, `reality/provider_errors.py`, `reality/providers/openai_compatible.py`, `reality/providers/_transport.py` |
| [RFC-004](RFC-004-assertion-engine.md) | Assertion Engine, Orchestration & Persistent Audit | Active | `reality/vocabulary.py`, `reality/engine.py`, `reality/orchestrator.py`, `reality/audit_store.py`, `reality/audit_diagnostics.py`, `reality/projections.py`, `reality/cli.py` |
| [RFC-005](RFC-005-context-generation.md) | Context Generation & Navigation Layer | Active | `scripts/build_context.py`, `scripts/refresh_graph.py`, `context/generated/` |

## Architectural Data Flow (Current Vertical Slice)

```text
Observation (immutable raw input)
   │
   ├──► [Reality Path]  Orchestrator → Extraction Provider → Normalize → Validate
   │                     → Reality Engine → SQLite (zehn.db)
   │                     └─► Rejected claims → SqliteAuditSink (audit.db)
   │
   └──► [Side Branch]   Adapter → Classification Provider → Schema Firewall
                         → Semantic Rules → ClassificationResult (display only)
```

## Core Constitutional Rule

> LLM output is never the source of truth. Providers generate untrusted proposals or claim candidates; firewalls validate and audit; only the Reality Engine mutates persisted Reality State.
