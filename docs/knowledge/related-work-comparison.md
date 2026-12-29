# Related Work Comparison — Positioning Zehn

This document positions **Zehn** against existing personal knowledge management, RAG, and LLM memory architectures for the thesis literature review and defense committee.

## Core Thesis Positioning

Zehn is **not** a chatbot, a note-taking application, a generic RAG pipeline, or a free-form LLM-managed knowledge graph. It is a **Personal Reality Management System** whose primary engineering contribution is enforcing strict **epistemic and architectural separation** between probabilistic LLM interpretation and deterministic state mutation on local consumer hardware.

## Architectural Comparison Matrix

| Dimension | Traditional Note Apps (Obsidian / Notion) | Standard Document RAG | GraphRAG / OpenIE + KG | LLM Memory Frameworks (Mem0 / Zep / LangMem) | **Zehn (This Project)** |
|---|---|---|---|---|---|
| **Primary Unit of State** | User-authored documents / folders / tags | Embedded text chunks | Extracted entities & graph summaries | Extracted memory facts / episodic nodes | **Immutable Observations + Typed Entities + Traceable Relationships** |
| **Who Owns State Mutation?** | User manually | Indexer appends chunks | LLM extractor writes graph directly | LLM extractor / updater directly adds, updates, or deletes memories | **Sole Write Authority: Deterministic `Reality Engine`** (`reality/engine.py`) |
| **Handling of Untrusted LLM Output** | N/A | Stored verbatim | Best-effort parsing / heuristic repair | Prompt-guided JSON + soft fallbacks | **Rejection-Only Two-Stage Semantic Firewall** (zero repair, zero defaulting, bounded snapshots) |
| **Rejected Output Observability** | N/A | N/A | Typically logged or silently discarded | Typically dropped or retried invisibly | **Physically Isolated Append-Only `audit.db`** (SHA-256 hashed, schema-versioned, survives Engine rollbacks) |
| **Provenance & Replayability** | Manual backlinks | Chunk citation only | Partial source-chunk linkage | Varies; memory overwrites often obscure raw history | **Full `Relationship → Assertion → Observation` trace + RFC-004 §11 attribute history + 7-Field Idempotent Replay** |
| **Entity Fragmentation Policy** | Manual renaming | N/A | Heuristic or embedding-based auto-merge | Embedding similarity auto-merge/update | **Conservative exact-match + Read-Only Fragmentation Diagnostics** (never silently guesses/merges truth) |
| **Architectural Boundary Verification** | Manual code review | Application tests | Pipeline tests | Integration tests | **Mechanical AST-Enforced Boundary Tests** (`735` automated tests verifying zero SQL/HTTP/branch leaks) |
| **Target Deployment & Bilingual Scope** | Local / Cloud | Cloud / Hybrid | Typically large cloud LLMs | Typically hosted APIs / vector DBs | **Local-First Consumer GPU (RTX 4050 6 GB)**, stdlib HTTP transport, bilingual **English + Persian (ZWNJ-safe)** |

## Summary of Scientific Contribution (Bachelor's Thesis Scope)

1. **Authority Separation as a Testable Invariant:** Demonstrates that treating LLMs strictly as untrusted proposal generators behind a rejection-only Semantic Firewall prevents malformed, authority-smuggling, or adversarial outputs from corrupting personal state — verified structurally via AST boundary tests and empirically via adversarial replay and live LLM runs.
2. **Rollback-Resilient Epistemic Auditing:** Decouples audit persistence (`audit.db`) physically from Reality persistence (`zehn.db`) with bounded deterministic projections (`SNAPSHOT_VERSION = 1`), guaranteeing that rejected LLM attempts remain inspectable even when downstream state transactions fail.
3. **Empirical Multi-Model Bilingual Evaluation:** Provides a reproducible benchmark harness evaluating local 4B–7B models (and optional external cloud baselines) on English and Persian inputs across extraction F1, zero-signal hallucination, multi-run determinism, JSON validity, firewall rejection rates, and side-branch isolation (`I-31`).
