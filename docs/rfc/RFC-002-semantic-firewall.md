# RFC-002: Semantic Proposal & Semantic Firewall

**Status:** Active — implemented in `reality/classification/` and integrated as an isolated side branch in `reality/cli.py` (T3.2, T3.3)
**Extends:** [RFC-001: Reality Model](RFC-001-reality-model.md)
**Primary Modules:** `reality/classification/schemas.py`, `reality/classification/contracts.py`, `reality/classification/adapters.py`, `reality/classification/normalization.py`, `reality/classification/semantic_rules.py`, `reality/classification/pipeline.py`, `reality/classification/exceptions.py`, `reality/bounded_snapshot.py`

---

## 1. Abstract

RFC-002 defines the **Semantic Proposal** model and the two-stage **Semantic Firewall** that protects Zehn from untrusted LLM classification output. Every classification output is treated as untrusted data: it is checked for strict JSON-domain membership, strict Pydantic schema conformance, provenance match against the source `Observation`, and domain-independent semantic coherence. Nothing is coerced, repaired, or inferred.

In the current vertical slice (`RFC-004 §3`, invariants `I-31`/`I-32`), classification operates as an **isolated side branch**: it annotates a persisted `Observation` for display and evaluation, never mutates Reality State, and never writes to `zehn.db` or `audit.db`.

---

## 2. Motivation & Problem Statement

Large Language Models produce probabilistic, occasionally malformed, and sometimes authority-smuggling outputs (for example, inventing entity UUIDs, returning prose instead of JSON, widening integer `1` into float `1.0`, returning wrong observation IDs, or emitting blank predicates).

Without a dedicated rejection-only boundary:
1. Ambiguous or malformed interpretations could corrupt persisted state.
2. Provider internals or hostile payloads (deeply nested structures, cyclic references, DAG bombs, oversized keys, huge integers) could crash the host process or bloat audit records.
3. Classifier confidence (`classification_confidence`) could be conflated with Reality truth confidence.

---

## 3. Core Models (`reality/classification/schemas.py`)

All models in `reality/classification/schemas.py` and `reality/classification/contracts.py` satisfy **deep immutability** and **strict validation**:
- `ConfigDict(frozen=True, extra="forbid", strict=True)` on every model.
- **No mutable containers (`dict`, `list`, `set`, `bytearray`)** in any field annotation (enforced structurally by `tests/classification/test_immutability.py`); sequences use `tuple[...]` of frozen models.

### 3.1. `ClassificationObservation` & Adapter
`reality/classification/adapters.py::to_classification_observation(observation: Observation)` projects a persisted canonical `Observation` (`observation.id is not None`) into a minimal read-only view (`observation_id=str(observation.id)`, `raw_content=observation.raw_text`, `timestamp=observation.created_at`, `modality_metadata=()`). The canonical `Observation` remains the single source of truth; `ClassificationObservation` is never persisted.

### 3.2. `SemanticProposal`
An immutable, non-authoritative interpretation of one `Observation`:
- `source_observation_id: str` — must exactly match the classified `Observation` id.
- `semantic_type: Literal["Fact", "Belief", "Memory", "Goal", "Commitment", "Preference"]`.
- `candidate_subject_descriptor: CandidateSubjectDescriptor | None` — human-readable `label` (regex `^[^:]+$` to block identity smuggling like `"Sara:person_123"`) plus `attributes: tuple[CandidateAttribute, ...]`.
- `predicate: str` (1–128 chars) and `object_text: str | None`.
- `temporal_markers: tuple[TemporalMarker, ...]` with closed `TemporalLabel` vocabulary: `"before" | "after" | "during" | "at" | "starts" | "ends"`.
- `classification_confidence: float` in `[0.0, 1.0]` with an explicit `type(value) is float` validator (no numeric widening from `int`/`bool`/`str`). Represents mechanical classifier certainty, never Reality truth.
- `derivation_metadata: DerivationMetadata` with closed `derivation_type: Literal["explicit", "inferred", "hypothesis", "suggested"]` (forbids absolute-truth claims), `engine: str`, and optional `reasoning_trace_id`.

---

## 4. Two-Stage Semantic Firewall

Pipeline flow (`reality/classification/pipeline.py::classify_observation`):

```text
ClassificationObservation
   ↓
ClassificationProvider.classify()
   ↓
Stage 1: Schema Firewall (normalization.py::normalize_classification)
   ↓
Stage 2: Semantic Rules Firewall (semantic_rules.py::apply_semantic_rules)
   ↓
ClassificationResult(accepted: tuple[SemanticProposal, ...], dropped: tuple[DroppedProposal, ...])
```

### 4.1. Stage 1 — Schema Firewall (`normalization.py`)
1. **Root container check**: `None` → `NULL_OUTPUT`; non-`list` (including bare `dict` or `tuple`) → `INVALID_ROOT_TYPE`.
2. **Per-candidate checks (rejection-only, no repair)**:
   - Not a `dict` → `NOT_A_DICTIONARY`.
   - Exact JSON-domain gate (`_is_json_domain`): exact Python `dict` (str keys), `list`/`tuple`, `str`, `bool`, `int` ($|n| < 2^{63}$), finite `float`, `None`; bounded by `MAX_DOMAIN_NODES = 100_000` and depth `64` (blocks DAG bombs, cycles, subclasses, and numpy scalars) → `NOT_JSON_DOMAIN`.
   - Strict JSON validation (`SemanticProposal.model_validate_json(json.dumps(candidate, allow_nan=False))`) → `SCHEMA_VIOLATION` with bounded, payload-free `ErrorDetail` entries (max 32 details, max 16 `loc` parts, max 256 chars; Pydantic `input` and `ctx` excluded).
   - **Provenance verification**: `proposal.source_observation_id != observation_id` → `PROVENANCE_MISMATCH`.

### 4.2. Stage 2 — Semantic Rules Firewall (`semantic_rules.py`)
Inspects already-valid `SemanticProposal` instances and collects **all** violations per proposal (`SEMANTIC_RULE_VIOLATION`):
- `rule.predicate_blank`: whitespace-only `predicate`.
- `rule.object_required`: `Goal` or `Preference` missing `object_text`.
- `rule.object_blank`: whitespace-only `object_text`.
- `rule.label_blank`, `rule.attribute_blank`, `rule.attribute_duplicate`: descriptor coherence.
- `rule.temporal_value_blank`, `rule.temporal_label_duplicate`: temporal marker coherence.

Policy thresholds (such as dropping low-confidence beliefs) are deliberately excluded from firewall invariants.

---

## 5. Bounded Drops & Closed Taxonomy (`contracts.py`, `bounded_snapshot.py`)

Rejected payloads are never retained verbatim. `create_drop()` converts any untrusted payload via `reality.bounded_snapshot.snapshot()` into:
- `payload_preview` (ASCII canonical JSON truncated at `1024` chars),
- `payload_truncated: bool`,
- `projection_hash` (64-char SHA-256 hex digest of the full bounded projection).

Closed mapping (`REASON_CODE_TO_ERROR_TYPE`, pinned by tests):
- `NULL_OUTPUT`, `INVALID_ROOT_TYPE` → `MalformedContainer`
- `NOT_A_DICTIONARY`, `NOT_JSON_DOMAIN` → `InvalidPayloadType`
- `SCHEMA_VIOLATION`, `PROVENANCE_MISMATCH` → `FirewallRejection`
- `SEMANTIC_RULE_VIOLATION` → `SemanticRejection`

---

## 6. Failure Model (`exceptions.py`)

Bad provider *output* becomes a `DroppedProposal` inside `ClassificationResult.dropped` (no exception). Provider *failures* propagate as exceptions and are never converted to an empty result:
- `ProviderError` (`ProviderUnavailable`, `ProviderTimeout`, `ProviderInvalidResponse`) from neutral `reality.provider_errors`: propagates unchanged.
- `ClassificationError`: subsystem base exception.
- Any unexpected exception: wrapped in `ClassificationInternalError(f"Unexpected error during classification: {type(exc).__name__}")` with `__cause__` preserved and original message deliberately withheld to prevent secret leakage.

---

## 7. Invariants

1. **Deep immutability**: No classification schema or contract model holds a mutable container.
2. **Rejection-only**: Neither firewall stage coerces, repairs, or defaults provider payloads.
3. **Provenance authority**: `observation_id` is anchored by the caller, never trusted from the provider.
4. **Resource safety**: Adversarial object graphs, huge integers, non-finite floats, and giant error locations are strictly bounded.
5. **Side-branch isolation (`I-31`, `I-32`)**: `reality/classification/` imports nothing from `engine`, `repository`, `db`, `orchestrator`, `extraction`, or `audit_store`, and its outputs or failures never affect Reality State.
