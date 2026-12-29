# RFC-003: Extraction Pipeline & Provider Boundary

**Status:** Active — implemented in `reality/extraction/` and `reality/providers/` (R0, R1, R2, T2, T3)
**Extends:** [RFC-001: Reality Model](RFC-001-reality-model.md)
**Related:** [RFC-004: Assertion Engine, Orchestration & Persistent Audit](RFC-004-assertion-engine.md)
**Primary Modules:** `reality/extraction/*`, `reality/provider_errors.py`, `reality/providers/_transport.py`, `reality/providers/openai_compatible.py`, `reality/providers/classification.py`

---

## 1. Abstract

RFC-003 defines the **Extraction Pipeline** that converts a persisted `Observation` into zero or more validated `Assertion` candidates ready for the Reality Engine, together with the neutral **Provider Boundary** and the **OpenAI-compatible LLM adapter** contracts.

Extraction has **zero write authority**: it never imports `reality.engine`, `reality.repository`, or `reality.db`. Its sole responsibilities are invoking an injected provider, normalizing raw output structurally, validating semantic declarations against the closed vocabulary, and auditing every rejected item through an injected `AuditSink`.

---

## 2. Pipeline Stages (`reality/extraction/`)

```text
Persisted Observation (observation.id is int)
   ↓
Step 1: Provider.extract(observation) -> Any (opaque raw output)
   ↓
Step 2: normalize(raw_output) -> NormalizationSuccess | NormalizationMalformed
   ├─ Malformed root -> audit stamped drop + raise ExtractionMalformedOutput
   └─ Per-fragment drops -> audit stamped drops immediately
   ↓
Step 3: validate(claim, observation.id) -> ValidationSuccess | ValidationRejected
   ├─ Rejected claim -> audit stamped drop with 7-field verbatim projection
   └─ Valid claim -> collect Assertion
   ↓
Return list[Assertion]
```

### 2.1. Explicit Dependency Injection (`RFC-004 A8, A11, I-24`)
`extract(observation, *, provider: Provider, audit_sink: AuditSink) -> list[Assertion]` requires both collaborators as keyword-only arguments. There are no module-level registries and no implicit fallback to `NullAuditSink`: an unaudited run happens only when a caller deliberately passes `NullAuditSink()`. Preconditions (`observation.id is None`, `provider is None`, `audit_sink is None`) raise `ValueError` before any collaborator is touched.

### 2.2. Output Classification Taxonomy (Classes 1–6)
- **Class 1 (Zero signal)**: Provider returns `[]` → valid empty `list[Assertion]`, zero audit drops. Distinct from provider failure.
- **Class 2 (Valid claims)**: List of valid fragments → transcribed 1:1 into `Assertion` objects.
- **Class 3 (Malformed root)**: Provider returns non-`list` (e.g. prose string, `None`, bare `dict`, `tuple`) → `normalize()` returns `NormalizationMalformed`; `extract()` audits one stamped normalization-stage drop using `bounded_snapshot.project(raw_output)` (`R2-D13`) and raises `ExtractionMalformedOutput`.
- **Class 4 (Structural fragment drop)**: Non-`dict` fragment, extra unknown fields (such as smuggled `id`, `entity_uuid`, `observation_id`, `confidence`), or wrong field types in `NormalizedClaim` → dropped at `stage="normalization"` with deterministic dotted field paths (`_format_error_paths`) and bounded JSON projection (`bounded_snapshot.project()`).
- **Class 5 (Semantic validation drop)**: Well-structured `NormalizedClaim` violating vocabulary or declaration rules → rejected by `validate()` and audited at `stage="validation"` with the 7 verbatim provider fields (`subject_text`, `object_text`, `predicate`, `type_hints`, `assertion_type`, `subject_type`, `object_type`; `R2-D3`).
- **Class 6 (Internal error)**: Any unexpected non-domain exception (including audit sink failure or undeclared provider bug) is wrapped in `ExtractionInternalError` with `__cause__` chained.

### 2.3. Transcription-Only Validation (`validation.py`, `RFC-004 §9`)
`validate(claim, observation_id)` checks rules in the **exact same order** as the Reality Engine:
1. `assertion_type` is declared (`not None`) and in `reality.vocabulary.SUPPORTED_ASSERTION_TYPES`.
2. Every required type field in `TYPE_FIELD_RULES[kind].required` is declared.
3. No forbidden type field in `TYPE_FIELD_RULES[kind].forbidden` is declared.
4. `Assertion(...)` Pydantic constraints hold (non-blank `subject`, `predicate`, `object`, and any declared `subject_type`/`object_type`).

`type_hints` is stored verbatim into `Assertion.metadata` and is **never** inspected to infer `assertion_type`, `subject_type`, or `object_type` (`I-10`). Rejection reasons name rules and field names only — never provider content.

### 2.4. Drop Provenance Authority (`R2-D1`)
`normalize()` and `validate()` never see the `Observation` and produce `DroppedClaim` instances with `observation_id=None`. `extract()` is the sole provenance authority: every `audit_sink.record(...)` call passes a shallow copy produced by `_stamped(drop, observation.id)`, overwriting any pre-existing value.

---

## 3. Neutral Provider Failure Taxonomy (`reality/provider_errors.py`, `A7, A10, I-25`)

Provider capability failures belong to neither `ExtractionError` nor `ClassificationError`:
- `ProviderError` (base)
  - `ProviderUnavailable`: server unreachable, connection failed, or HTTP error status.
  - `ProviderTimeout`: server did not respond within deadline.
  - `ProviderInvalidResponse`: unreadable response envelope or empty/blank content (for example, a thinking model exhausting tokens before producing an answer).

Both `extract()` and `classify_observation()` propagate `ProviderError` subclasses unchanged so orchestration can decide retry/alerting policy. A provider must **never** convert a failure into `[]`.

---

## 4. OpenAI-Compatible Provider Adapters (`reality/providers/`)

Both `OpenAICompatibleProvider` (extraction) and `OpenAICompatibleClassificationProvider` (classification) delegate wire handling to the neutral `reality/providers/_transport.py::OpenAIChatTransport` (standard-library `urllib.request` only; zero third-party HTTP dependencies):

1. **Single request per call**: `POST {base_url}/chat/completions`, `stream: false`, optional `Authorization: Bearer <api_key>`, no sampling/length parameters (`temperature`, `top_p`, `max_tokens`, etc. omitted so local model presets govern). Retry is strictly outside providers.
2. **Derived structured-output schemas (`T2.3`, `T3.2`)**:
   - Extraction schema uses `anyOf` variants derived directly from `TYPE_FIELD_RULES` (`relationship` requires `subject_type` and `object_type`; `attribute` requires `subject_type` and omits `object_type`).
   - Classification schema is derived from `SemanticProposal` and its `Literal` vocabularies, pinning `source_observation_id` and `derivation_metadata.engine` per call as guidance (still verified by the firewall).
   - Can be disabled via `structured_output=False` (`--no-structured-output`).
3. **Envelope-only decoding (never content repair)**:
   - Strips an inline reasoning prefix ending in `</think>` if closed; ignores `reasoning_content` completely.
   - Empty content after stripping raises `ProviderInvalidResponse` naming `finish_reason`.
   - Parses JSON when valid and unwraps only the exact single-key envelope (`{"claims": ...}` or `{"proposals": ...}`); prose, code fences, or other JSON values are returned raw for the firewall to audit.
4. **Error privacy**: Exception messages never echo prompts, endpoints, response bodies, or API keys.

---

## 5. Dependency Invariants

- `reality/extraction/*` never imports `reality.classification`, `reality.engine`, `reality.repository`, `reality.db`, `reality.audit_store`, or `reality.providers`.
- `reality/providers/_transport.py` imports only stdlib and `reality.provider_errors`.
- `openai_compatible.py` and `classification.py` never import each other.
- Nothing in the core (`engine`, `repository`, `db`, `orchestrator`, `extraction`, `classification`) imports HTTP modules or `reality.providers`.
