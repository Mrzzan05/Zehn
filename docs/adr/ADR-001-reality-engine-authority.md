# ADR-001: Reality Engine Authority & Closed Assertion Vocabulary

## Status

Frozen (Implemented — R0.1–R0.8)

## Context

LLM outputs are probabilistic and cannot safely mutate persisted personal knowledge directly. Early prototypes risked leaking inference, defaulting, or entity resolution into extraction or repository helpers.

## Decision

1. `reality/engine.py` is the sole authority permitted to mutate Reality State (`zehn.db`) and owns every database transaction boundary.
2. The supported assertion vocabulary is closed and defined in a single neutral module (`reality/vocabulary.py`: `attribute`, `relationship`) with explicit `TYPE_FIELD_RULES`.
3. `reality/extraction/validation.py` and `reality/engine.py` enforce the exact same boundary contract without guessing, defaulting, or reading behavior from `Assertion.metadata`.

## Consequences

### Positive
- Exact agreement between validation admission and Engine contract enforcement (pinned by `tests/persistence/test_validation_engine_agreement.py`).
- Every write is atomic and idempotent on 7-field replay.

### Negative
- Adding a new assertion type requires an explicit RFC amendment and coordinated schema/engine updates.

## Related RFC
- [RFC-001](../rfc/RFC-001-reality-model.md)
- [RFC-004](../rfc/RFC-004-assertion-engine.md)
