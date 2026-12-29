# Architectural Decisions

## Purpose

This document provides a high-level index of important architectural decisions made during Zehn development.

Detailed explanations of individual decisions are stored as ADR documents.

This file should answer:

- What decisions define the architecture?
- Which decisions are frozen?
- Which decisions are still open?
- Which approaches were rejected?

---

# Decision Status Definitions

## Frozen

A decision is considered part of the architecture and should not change without strong justification and an ADR.

---

## Accepted

A decision is approved but may evolve with future requirements.

---

## Proposed

A possible direction currently under discussion.

---

## Rejected

A considered approach that was intentionally not selected.

---

# Decision Index

Authoritative, implementation-synchronized ADRs live in [docs/adr/](adr/). The table below maps Zehn's core architectural principles and concrete ADR documents without numbering conflicts:

| ID | Decision | Status | ADR Document |
|---|---|---|---|
| **ADR-001** | Reality Engine as sole write authority & closed assertion vocabulary (`attribute`, `relationship`) | Frozen | [ADR-001](adr/ADR-001-reality-engine-authority.md) |
| **ADR-002** | Semantic Firewall (deeply immutable proposals, rejection-only) & isolated Classification Side Branch (`I-31`/`I-32`) | Accepted | [ADR-002](adr/ADR-002-semantic-firewall-and-side-branch.md) |
| **ADR-003** | Physically isolated, append-only Persistent Audit Store (`data/audit.db`) with bounded SHA-256 snapshots & schema versioning | Accepted | [ADR-003](adr/ADR-003-separate-persistent-audit-store.md) |
| **ADR-004** | Standard-library OpenAI-compatible provider transport (`_transport.py`), derived schemas & envelope-only decoding | Accepted | [ADR-004](adr/ADR-004-stdlib-openai-compatible-providers.md) |
| **P-01** | AI models cannot directly modify reality (Foundational Principle, RFC-001) | Frozen | Enforced by ADR-001 & ADR-002 |
| **P-02** | Strict contract-based module boundaries verified by AST tests | Frozen | Enforced across `tests/` |
| **P-03** | SQLite as local-first initial persistence layer (`zehn.db`, `audit.db`) | Accepted | Implemented in `reality/db.py`, `reality/audit_store.py` |
| **P-04** | RFC/ADR-driven development process (RFCs synchronize with code) | Accepted | [RFC Index](rfc/RFC_INDEX.md) |
| **P-05** | Read-only Graph & Provenance Projections (`RealitySnapshot -> View`) | Accepted (Frozen) | Implemented in `reality/projections.py` |
| **P-06** | Local-first LLM support on consumer GPU (RTX 4050 6 GB) with optional Cloud Oracle benchmark | Accepted | [RTX 4050 Model Guide](knowledge/llm-selection-rtx4050.md) |

---

# Frozen & Accepted Decisions Summary

> **Canonical Reference:** Detailed context, consequences, and RFC links for `ADR-001` through `ADR-004` live in [docs/adr/](adr/). The narrative sections below summarize the foundational principles (`P-01`–`P-06`) that govern Zehn's identity.

---

# Principle P-01 (ADR-001)

## Reality Engine Authority

Status:

Frozen

Decision:

The Reality Engine is the only component allowed to modify the Reality State.

Reason:

AI systems and external inputs are probabilistic and cannot be trusted as direct sources of truth.

All changes must pass through controlled logic.

---

# Principle P-01b (RFC-001 / ADR-002)

## AI Is Not Reality Authority

Status:

Frozen

Decision:

Large Language Models are semantic interpreters, not truth sources.

AI output can:

- extract information
- classify information
- suggest changes

AI output cannot:

- directly write reality
- silently update entities
- override conflicts

---

# Principle P-02 (ADR-002 / ADR-003)

## Semantic Firewall & Isolated Audit

Status:

Frozen

Decision:

All AI-generated semantic output must pass through a rejection-only validation boundary before entering the reality system, and rejected extraction items are persisted to an isolated append-only audit store (`data/audit.db`).

The firewall protects against:

- malformed output
- unexpected structures
- invalid assumptions
- unreliable interpretation

---

# Principle P-02b (RFC-004 §3)

## Reality Transformation Pipeline (Vertical Slice v0.4)

Status:

Frozen

Decision:

In the implemented v0.4 vertical slice, persisted Observations feed two strictly separated paths:

```text
Observation (zehn.db)
 ├──► Extraction → Normalize → Validate → Assertion → Reality Engine → Reality State (zehn.db)
 │                                  └─► Drops → Persistent Audit Store (audit.db)
 └──► Classification Side Branch (opt-in --classify) → Semantic Firewall → Display/Eval Only
```

Each stage has a separate responsibility and AST-verified module boundary.

---

# Principle P-02c

## Strict Module Boundaries

Status:

Frozen

Decision:

Modules communicate through explicit contracts.

Examples:

Extraction cannot:

- modify database
- call Reality Engine
- create entities

Classification cannot:

- mutate state
- bypass validation

Repository cannot:

- contain business decisions

---

# Principle P-03

## SQLite Initial Storage

Status:

Accepted

Decision:

SQLite is used as the initial persistence layer (`data/zehn.db` for Reality, `data/audit.db` for isolated append-only audit drops).

Reasons:

- simple deployment
- reliability
- local-first compatibility
- sufficient performance for single-user personal reality workloads

Future storage technologies may be considered if requirements change.

---

# Principle P-04

## RFC and ADR Workflow

Status:

Accepted

Decision:

Major architectural changes are documented and kept synchronized with code.

RFCs describe:

- problems
- implemented contracts and invariants
- alternatives and explicit scope boundaries

ADRs record:

- concrete architectural decisions
- reasoning
- consequences

---

# Principle P-05

## Read-Only Reality Graph Projections

Status:

Accepted (Frozen Read-Only Surface)

Decision:

Graph views, timelines, attribute provenance histories, and fragmentation diagnostics are pure stateless read-only projections over `RealitySnapshot` (`reality/projections.py`), never an independent second database or truth store.

---

# Principle P-06 (ADR-004)

## Local-First AI Support with Optional Cloud Benchmark Oracle

Status:

Accepted

Decision:

Zehn runs local OpenAI-compatible models via Python stdlib (`reality/providers/_transport.py`) on consumer hardware (RTX 4050 6 GB / Ollama / LM Studio). Optional hosted API keys (`--api-key`) are supported for external benchmark reference comparisons only and are never required for runtime operation.

---

# Pending Decisions

The following decisions are intentionally not finalized.

---

## Memory Storage Strategy

Questions:

- relational database only?
- graph database?
- hybrid model?

---

## Embedding Strategy

Questions:

- local embeddings?
- external embedding providers?
- hybrid approach?

---

## Synchronization Model

Questions:

- single-device first?
- cloud synchronization?
- peer-to-peer?

---

## User Confirmation Model

Questions:

- when should the system ask confirmation?
- which changes require approval?

---

## Proactive Assistance Rules

Questions:

- when should Zehn initiate suggestions?
- how much autonomy is acceptable?

---

# Rejected Approaches

---

# Direct LLM Database Writing

Status:

Rejected

Reason:

A language model output is probabilistic and cannot be trusted as a direct state mutation mechanism.

---

# Pure Chatbot Architecture

Status:

Rejected

Reason:

Conversation alone does not create a persistent reality model.

---

# Traditional Note-Based Architecture

Status:

Rejected

Reason:

Notes store information but do not represent relationships and evolving state.

---

# Feature-First Development

Status:

Rejected

Reason:

Adding features before stabilizing the reality model would create technical debt and architectural instability.

---

# Decision Evolution Rule

A frozen decision can only change when:

1. The current decision creates a proven limitation.
2. A replacement provides clear improvement.
3. Existing contracts and consequences are analyzed.
4. A new ADR documents the change.

---

# Current Architectural Principle

The current decision foundation of Zehn is:

```
Human provides observations.

AI proposes meaning.

Validation protects integrity.

Reality Engine controls change.

Storage preserves history.
```