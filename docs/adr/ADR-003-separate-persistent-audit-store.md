# ADR-003: Physically Isolated, Append-Only Persistent Audit Store

## Status

Accepted (Implemented — R2.1–R2.7)

## Context

Rejected LLM fragments and malformed provider roots must survive downstream Engine rollbacks and must never corrupt or bloat the Reality database.

## Decision

1. `SqliteAuditSink` (`reality/audit_store.py`) writes to its own separate SQLite database (`data/audit.db`) with no `ATTACH`, no foreign keys into `zehn.db`, and no imports of Reality storage.
2. Its public API exposes only `record(drop)` (append-only). Every `reason` and `payload_projection` is bounded and hashed via neutral `reality/bounded_snapshot.py::snapshot()` alongside `SNAPSHOT_VERSION`.
3. Schema integrity is enforced via `PRAGMA user_version = 1` and full column verification; mismatches fail loudly (`AuditSchemaMismatch`) and never silently modify the database.
4. Read access lives solely in `reality/audit_diagnostics.py` (`?mode=ro`), which the write path is forbidden to import.

## Consequences

### Positive
- Engine rollbacks never erase audit evidence.
- Hostile or oversized LLM payloads cannot bloat disk usage or crash auditing.

### Negative
- Cross-database joins between `zehn.db` and `audit.db` are intentionally disallowed; correlation happens by `observation_id` at the caller/diagnostics layer.

## Related RFC
- [RFC-004](../rfc/RFC-004-assertion-engine.md)
