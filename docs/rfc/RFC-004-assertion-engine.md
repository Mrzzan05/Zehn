# RFC-004: Assertion Engine, Orchestration & Persistent Audit

**Status:** Active — implemented across milestones R0, R1, R2, T1, T2, T3
**Extends:** [RFC-001: Reality Model](RFC-001-reality-model.md), [RFC-002: Semantic Proposal & Semantic Firewall](RFC-002-semantic-firewall.md), [RFC-003: Extraction Pipeline & Provider Boundary](RFC-003-extraction-pipeline.md)
**Primary Modules:** `reality/vocabulary.py`, `reality/schemas.py`, `reality/db.py`, `reality/repository.py`, `reality/engine.py`, `reality/orchestrator.py`, `reality/bounded_snapshot.py`, `reality/audit_store.py`, `reality/audit_diagnostics.py`, `reality/projections.py`, `reality/cli.py`

---

## 1. Abstract & Boundary Principle (Section 1)

RFC-004 specifies the concrete runtime contracts that govern Zehn's Reality Core: the closed assertion vocabulary, the Reality Engine boundary contract, typed entity identity, idempotent replay, observation-to-reality orchestration, the separate append-only persistent audit store, read-only diagnostics, and the CLI composition root.

The Reality Engine is the sole semantic mutation authority in Zehn. Every `Assertion` entering `process_assertion()` must already satisfy the boundary contract; violations raise before any write and never silently default or repair data.

---

## 2. Architecture Decisions Summary (A1–A11)

| ID | Decision | Enforcement Location |
|---|---|---|
| **A1** | `NormalizedClaim` transports provider-declared `assertion_type`, `subject_type`, `object_type` unjudged. | `reality/extraction/contracts.py`, `normalization.py` |
| **A2** | `validate()` transcribes declared kind/types 1:1 and rejects missing/unsupported/contradictory declarations; no `"unclassified"` fallback exists. | `reality/extraction/validation.py` |
| **A3** | `Assertion` carries typed `subject_type` and `object_type` fields (`Optional[str]`, non-blank when present). | `reality/schemas.py` |
| **A4** | Assertion identity key is the 7-field tuple `(observation_id, assertion_type, subject, subject_type, predicate, object, object_type)`; `metadata` is excluded. | `reality/db.py`, `reality/repository.py` |
| **A5** | Engine enforces the boundary contract via `AssertionContractViolation` subclasses before any DB write. | `reality/engine.py` |
| **A6** | Closed vocabulary and type-field rules live in one neutral module with zero internal dependencies. | `reality/vocabulary.py` |
| **A7** | Declared `ProviderError` subclasses propagate unchanged through `extract()`. | `reality/extraction/pipeline.py` |
| **A8** | `provider` and `audit_sink` are required keyword-only arguments; global registries are forbidden. | `reality/extraction/pipeline.py`, `reality/orchestrator.py` |
| **A9** | Storage uses `''` (empty string) sentinel rather than `NULL` for absent type fields so SQLite `UNIQUE` enforces uniqueness. | `reality/db.py`, `reality/repository.py` |
| **A10** | `ProviderError` lives in neutral `reality/provider_errors.py`, outside both `ExtractionError` and `ClassificationError`. | `reality/provider_errors.py` |
| **A11** | No implicit fallback provider or `NullAuditSink` default exists anywhere in the pipeline or orchestrator. | `reality/extraction/audit.py`, `reality/orchestrator.py` |

---

## 3. Side-Branch Isolation (Section 3 — Invariants I-31, I-32)

The classification subsystem (`reality/classification/`) is a **sibling branch** of the Reality path, not an upstream gate to `engine.py` in the current slice:
- **I-31**: Classification runs only after the Reality path has completed and been displayed, never writes to `zehn.db` or `audit.db`, and its output or failure leaves Reality State, audit rows, and CLI exit code byte-for-byte identical.
- **I-32**: Nothing downstream in the Reality path depends on classification predicates, confidence scores, or proposals.

---

## 4. Entity Resolution & Reality Engine Contract (Sections 4, 6)

### 4.1. Closed Vocabulary (`reality/vocabulary.py`)
`SUPPORTED_ASSERTION_TYPES = frozenset({"attribute", "relationship"})`.
`TYPE_FIELD_RULES`:
- `"relationship"` → `required={"subject_type", "object_type"}`, `forbidden=frozenset()`
- `"attribute"` → `required={"subject_type"}`, `forbidden={"object_type"}`

### 4.2. Contract Enforcement (`reality/engine.py`)
`_check_contract(assertion)` validates in fixed order before opening any write transaction:
1. `UnsupportedAssertionType` — `assertion_type` not in `SUPPORTED_ASSERTION_TYPES`.
2. `MissingTypeField` — any required type field is `None`.
3. `ContradictoryTypeField` — any forbidden type field is declared.

All three subclass `AssertionContractViolation(ValueError)`. `tests/persistence/test_validation_engine_agreement.py` verifies exact equivalence between `validate()` and `_check_contract()`.

### 4.3. Entity Identity & Effects
- Exact-match entity resolution on `(name, entity_type)` (`UNIQUE (name, entity_type)` in SQLite). Same name with different types (`Mercury/Person` vs `Mercury/Planet`) produces distinct entities.
- **Relationship assertions**: resolve/create subject and object entities, insert a `Relationship` linked to `assertion_id` (`UNIQUE(assertion_id)`), reload entities from storage, return `AssertionResult`.
- **Attribute assertions**: resolve/create subject entity, update `attributes` dictionary by overwriting key `predicate` with `object` (`{**entity.attributes, key: value}`), preserving all other keys.
- **Inert metadata (`I-10`)**: `Assertion.metadata` is persisted as JSON but never read by validation or Engine decision logic.

---

## 5. Transaction Ownership, Atomicity & Idempotency (Sections 7, 8)

- `reality/repository.py` functions accept an open `sqlite3.Connection` and never commit, roll back, or close it.
- `reality/engine.py` owns the transaction boundary via `reality.db.transaction()` (`PRAGMA foreign_keys = ON`):
  - One `Observation` intake = one atomic transaction (`process_observation`).
  - One `Assertion` = one atomic transaction (`process_assertion`). Any failure mid-processing (relationship creation or attribute update) rolls back the assertion, any newly created entities, and the effect completely.
- **7-Field Assertion Identity Key (Section 8)**:
  `UNIQUE (observation_id, assertion_type, subject, subject_type, predicate, object, object_type)` with `''` sentinel for `None`.
  - Replaying an already-processed assertion within the same `Observation` is an idempotent no-op (`_rebuild_result`) that neither duplicates rows nor overwrites newer attribute state.
  - Identical text submitted as a second `Observation` creates a new `observation_id`, new `Assertion`, and (for relationships) a new traceable `Relationship` while reusing existing entities.
- **Read-Only Reality Snapshot (`T1.1`)**: `engine.get_reality_snapshot() -> RealitySnapshot` returns a consistent frozen snapshot of `(observations, assertions, entities, relationships)` in `id ASC` order within a single read transaction.

---

## 6. Orchestration Semantics (Section 10 — Milestone R1)

`reality/orchestrator.py::ingest_observation(observation, *, provider, audit_sink, max_attempts=2) -> OrchestrationResult`:
1. **Preconditions**: rejects already-persisted observations (`observation.id is not None`), `None` collaborators, and `max_attempts < 1` before any side effect.
2. **Intake first (`I-17`, `I-18`)**: persists the `Observation` in its own committed transaction *before* calling the provider. No SQLite write transaction is held open while the provider executes.
3. **Bounded immediate transient retry (`R1-D3`, `I-25`)**: retries **only** `ProviderTimeout` and `ProviderUnavailable` (up to `max_attempts` total calls, no sleep/backoff). `ProviderInvalidResponse`, `ExtractionMalformedOutput`, and `ExtractionInternalError` are terminal. Exhausted retries propagate the last `ProviderError` unchanged.
4. **Extract-before-Engine ordering**: `extract()` completes in full before the first `process_assertion()` call.
5. **Sequential Engine batch**: each valid `Assertion` runs in its own Engine transaction in provider order. Any Engine exception aborts the remaining batch and propagates unchanged, leaving earlier committed units intact.
6. **Completed-only result (`R1-D8`)**: `OrchestrationResult` is a frozen dataclass with no failure field; returning means orchestration completed.

*Known limitation (documented in `orchestrator.py`)*: a failed run leaves its persisted `Observation` in storage without returning its `id`, so resubmitting the same text creates a new `Observation`.

---

## 7. Provenance Rules & Read-Only Projections (Section 11)

- **Relationship provenance**: `engine.get_full_trace(relationship_id)` joins `Relationship → Assertion → Observation`.
- **Attribute provenance**: derived as the latest attribute `Assertion` (in `id DESC` insertion order) for `(subject, subject_type, predicate)`, linking back to its originating `Observation`.
- **Stateless Read-Only Projections (`reality/projections.py`)**: pure functions mapping `RealitySnapshot` to derived read-only views (`EntityProfile` with attribute evolution history, `TimelineEntry`, `RealityGraphProjection`, and diagnostic-only `detect_fragmentation_candidates`). Projections never cache, persist, mutate Reality State, or silently merge entities, and import only `reality.engine`, `reality.schemas`, and `reality.vocabulary`.

---

## 8. Persistent Audit Store & Diagnostics (Milestone R2 — Decisions R2-D1..D15, Invariants I-33..I-40)

### 8.1. Neutral Bounded Snapshot (`reality/bounded_snapshot.py`, `R2-D8`, `R2-D12`)
`project()` and `snapshot()` convert arbitrary untrusted payloads into bounded, ASCII-canonical JSON previews (`MAX_PAYLOAD_PREVIEW_CHARS = 1024`) plus SHA-256 hashes, pinned by `SNAPSHOT_VERSION = 1` and golden tests (`tests/support/snapshot_golden.json`).

### 8.2. Isolated Append-Only Store (`reality/audit_store.py`, `R2-D2..D15`)
- Stored in its **own SQLite file** (`data/audit.db`), with no `ATTACH`, no foreign keys into `zehn.db`, and no imports of Reality storage. A rollback in Reality never rolls back audit drops (`I-33`..`I-36`).
- Public API consists solely of `SqliteAuditSink.record(drop)` (append-only by surface, `R2-D14`).
- Requires explicit `path` (refusing `None`, `""`, `":memory:"`, missing parent directories) and timezone-aware `clock` (stored in UTC).
- Both `drop.reason` and `drop.payload_projection` pass through `snapshot()` (`I-37`) and record `snapshot_version` (`R2-D12`).
- Strict schema versioning (`SCHEMA_VERSION = 1`, `PRAGMA user_version`): new empty DBs are created and stamped in one atomic `BEGIN IMMEDIATE` transaction; mismatches or foreign DBs raise `AuditSchemaMismatch` without ever altering or repairing the file (`I-40`, `R2-D11`, `R2-D15`).
- If the file is deleted after construction, `record()` raises `sqlite3.OperationalError` without recreating it.

### 8.3. Read-Only Diagnostics (`reality/audit_diagnostics.py`, `R2-D7`)
- Exports only `AuditRecord`, `drops_for_observation(path, observation_id)`, and `count_drops(path)`.
- Opens SQLite strictly via URI `?mode=ro`, checks `PRAGMA user_version`, and returns frozen `AuditRecord` tuples ordered by `id ASC` (`I-39`).
- **Dependency direction**: no write-path module (`extraction/*`, `orchestrator.py`, `engine.py`, `repository.py`, `audit_store.py`, `db.py`) may import `audit_diagnostics`.

---

## 9. Single Runtime Composition Root (`reality/cli.py`, Milestones T1–T4)

`reality/cli.py` is the **sole runtime composition root** inside `reality/`, exposing `create_runtime()` and `ZehnRuntime` alongside the CLI runner. It wires providers, `SqliteAuditSink`, `ingest_observation`, `get_full_trace`, `get_reality_snapshot`, `audit_diagnostics`, and the opt-in `--classify` side branch while holding no SQL and no HTTP of its own. External consumer layers (`evaluation/` and the optional demonstration UI in `web/`, which is not part of the Reality Engine) delegate runtime composition strictly to `create_runtime()` and read state strictly via public Engine, Projection, and Audit Diagnostics APIs.
