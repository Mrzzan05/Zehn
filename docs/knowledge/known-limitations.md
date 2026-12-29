# Known Limitations (v0.4 — Thesis Freeze Baseline)

This document transparently inventories the known architectural, functional, and operational limitations of Zehn v0.4. Each limitation is either an intentional scope boundary for the Bachelor's thesis vertical slice or a deliberate trade-off preserving Reality Engine integrity.

---

## 1. Epistemic & Reality Engine Limitations

1. **No Automatic Entity Merging or Cross-Lingual Alias Resolution:**
   - `reality/engine.py` performs strict exact-match entity resolution on `(name, entity_type)`.
   - Variants such as `"Sara"` vs `"sara"`, `"Mehrsan"` vs `"مهرسان"`, or `"آکمه"` vs `"آكمه"` create distinct entities rather than silently merging them.
   - *Design rationale:* Guessing entity identity silently violates RFC-001's principle that the system must not fabricate settled truth. Instead, `reality/projections.py::detect_fragmentation_candidates()` transparently surfaces likely duplicate clusters for future human-confirmed reconciliation.
2. **No Relationship Contradiction, Superseding, or Temporal Validity Lifecycle:**
   - Attribute updates overwrite the current key while preserving full history in `assertions` (reconstructed via RFC-004 §11).
   - Relationships, however, are currently immutable append-only traceable edges without `valid_from` / `valid_until` windows, `superseded_by` links, or automated conflict-tension scoring.
3. **No Persisted Confidence Model on Reality State:**
   - `zehn.db` does not yet store dynamic truth confidence scores on Entities or Relationships. `classification_confidence` exists exclusively on ephemeral `SemanticProposal` objects in the unstored side branch and carries zero write authority.
4. **Classification Side Branch Is Display & Evaluation Only (`I-31` / `I-32`):**
   - `reality/classification/` validates rich epistemic types (`Fact`, `Belief`, `Memory`, `Goal`, `Commitment`, `Preference`) and temporal markers through a two-stage Semantic Firewall, but its output is never persisted to `zehn.db` or `audit.db` and does not yet feed a proposal-to-assertion reconciliation policy.

---

## 2. Pipeline & Reliability Limitations

5. **Orphan Observations on Exhausted Provider Failures:**
   - By design (`RFC-004 §6`, `I-17`/`I-18`), `orchestrator.ingest_observation()` commits the `Observation` before calling the LLM provider so no SQLite write lock is held across network I/O.
   - If the provider exhausts its retries (e.g., `ProviderTimeout` or `ProviderUnavailable`), the raw `Observation` remains persisted in `zehn.db` with zero assertions, and resubmitting the same text creates a second `Observation` row.
6. **Closed Assertion Vocabulary (`attribute`, `relationship`):**
   - Only two assertion types are admitted by `reality/vocabulary.py`. Richer event, task, commitment, or n-ary reified claims require an explicit RFC amendment and coordinated Engine/schema updates.
7. **LLM Semantic Errors Remain Bounded Only by Structure & Provenance:**
   - The Semantic Firewall rejects malformed roots, extra authority-smuggling fields, invalid vocabularies, blank strings, and provenance mismatches, but cannot verify real-world factual truth when an LLM emits a syntactically valid hallucination (observed empirically on zero-signal sentences).

---

## 3. Persistence & Scalability Limitations

8. **SQLite Main Store Hardening Lag vs Audit Store:**
   - While `data/audit.db` (`reality/audit_store.py`) enforces `PRAGMA user_version = 1`, column-level schema verification, and explicit path injection, `data/zehn.db` (`reality/db.py`, frozen in Milestone 1) still uses a module-level `db.DB_PATH` global without `PRAGMA user_version` migrations or WAL mode.
9. **Unbounded Full-Snapshot Loading:**
   - `engine.get_reality_snapshot()` and `reality/projections.py` load all rows in `id ASC` order without pagination. This is fast (single-digit milliseconds) for personal single-user datasets of hundreds to thousands of observations, but is not engineered for multi-million-row graph workloads.
10. **Single-Device Local Storage Only (No Distributed Sync):**
    - Zehn operates strictly on local SQLite files with no multi-device synchronization, CRDT conflict merging, or cloud database replication.

---

## 4. Modality, Retrieval & Interface Limitations

11. **Text Input Only (No Voice or Multimodal Pipeline):**
    - No speech-to-text (Whisper), image, document, or external sensor ingestion pipeline is implemented in v0.4.
12. **No Long-Term Embedding / Semantic Retrieval Layer:**
    - There is no vector database or embedding index; querying operates strictly via exact SQL lookups, provenance traces, and deterministic read-only projections.
13. **Optional, Frozen Demonstration Web UI (`web/`):**
    - `web/app.py` and `web/static/index.html` exist strictly as an optional single-user local demonstration showcase (no authentication, no multi-user concurrency hardening, no entity editing UI, and `/api/demo/seed` resets local demo DB files). Removing `web/` has zero effect on core Zehn.
