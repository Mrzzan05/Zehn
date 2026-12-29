# ADR-002: Semantic Firewall & Isolated Classification Side Branch

## Status

Accepted (Implemented — Classification Firewall + T3.2/T3.3)

## Context

Zehn models rich epistemic proposals (`Fact`, `Belief`, `Memory`, `Goal`, `Commitment`, `Preference` with temporal markers and derivation metadata) in `reality/classification/`, while the persisted Reality Core currently commits strictly typed `attribute` and `relationship` assertions.

## Decision

1. All classification models enforce deep immutability (`frozen=True, strict=True, extra="forbid"`, zero mutable container fields) and a two-stage rejection-only firewall (JSON-domain + schema + semantic rules).
2. In the vertical slice, classification runs as an explicit opt-in **isolated side branch** (`--classify` in `reality/cli.py`, invariants `I-31` and `I-32`): it runs only after Reality completes, displays results/drops without persisting them, never retries, and never alters Reality State, audit rows, or exit codes.

## Consequences

### Positive
- Enables live real-model experimentation and thesis evaluation of rich semantic classification without risking corruption of persisted Reality State.
- Both directions of isolation are mechanically verified by AST tests.

### Negative
- Classification proposals are currently ephemeral (display/evaluation only) until a future milestone defines proposal-to-assertion reconciliation policy.

## Related RFC
- [RFC-002](../rfc/RFC-002-semantic-firewall.md)
- [RFC-004](../rfc/RFC-004-assertion-engine.md)
