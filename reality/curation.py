"""
reality/curation.py

Phase D (v2) User-Approved Reality Curation:
  * Manual Entity Merge with bit-for-bit Undo (``merge_entities`` / ``undo_merge``)
  * Non-Destructive Assertion Retraction & Restore (``retract_assertion`` / ``restore_assertion``)
  * Curated Read-Only Reality Snapshot (``get_curated_reality_snapshot``)

Architectural invariants preserved:
  * ZERO silent or LLM-driven auto-merge: every merge or retraction is
    explicitly invoked by the user and recorded in append-only curation tables.
  * Raw ``observations`` and ``assertions`` are NEVER deleted or overwritten.
  * ``reality.engine.get_reality_snapshot()`` stays 100% pure raw storage;
    ``get_curated_reality_snapshot()`` filters actively retracted assertions
    and recomputes non-retracted entity attributes strictly for read views.
"""

from dataclasses import dataclass
from datetime import datetime, timezone
import json
from typing import Any

from reality import repository as repo
from reality.db import initialize_database, transaction
from reality.engine import RealitySnapshot, get_reality_snapshot
from reality.schemas import Assertion, Entity, Observation, Relationship
from reality.vocabulary import ATTRIBUTE_ASSERTION_TYPE

__all__ = [
    "CurationError",
    "MergeRecord",
    "RetractionRecord",
    "CurationHistory",
    "merge_entities",
    "undo_merge",
    "retract_assertion",
    "restore_assertion",
    "list_curation_history",
    "get_active_retracted_assertion_ids",
    "get_curated_reality_snapshot",
]


class CurationError(ValueError):
    """Raised when a requested manual curation action is invalid or already applied."""


@dataclass(frozen=True)
class MergeRecord:
    id: int
    source_entity_id: int
    source_name: str
    source_type: str
    target_entity_id: int
    target_name: str
    moved_relationship_ids: tuple[int, ...]
    reason: str
    merged_at: datetime
    undone_at: datetime | None = None


@dataclass(frozen=True)
class RetractionRecord:
    id: int
    assertion_id: int
    reason: str
    retracted_at: datetime
    restored_at: datetime | None = None


@dataclass(frozen=True)
class CurationHistory:
    merges: tuple[MergeRecord, ...]
    retractions: tuple[RetractionRecord, ...]


def _utc_now() -> datetime:
    return datetime.now(timezone.utc)


def _row_to_merge_record(row: Any, target_name: str) -> MergeRecord:
    src = json.loads(row["source_snapshot_json"])
    moved = json.loads(row["moved_relationships_json"])
    return MergeRecord(
        id=row["id"],
        source_entity_id=row["source_entity_id"],
        source_name=src["name"],
        source_type=src["entity_type"],
        target_entity_id=row["target_entity_id"],
        target_name=target_name,
        moved_relationship_ids=tuple(item["id"] for item in moved),
        reason=row["reason"],
        merged_at=datetime.fromisoformat(row["merged_at"]),
        undone_at=datetime.fromisoformat(row["undone_at"]) if row["undone_at"] else None,
    )


def _row_to_retraction_record(row: Any) -> RetractionRecord:
    return RetractionRecord(
        id=row["id"],
        assertion_id=row["assertion_id"],
        reason=row["reason"],
        retracted_at=datetime.fromisoformat(row["retracted_at"]),
        restored_at=datetime.fromisoformat(row["restored_at"]) if row["restored_at"] else None,
    )


def merge_entities(
    source_entity_id: int,
    target_entity_id: int,
    *,
    reason: str = "",
) -> MergeRecord:
    """
    User-approved manual merge of ``source_entity_id`` into ``target_entity_id``.
    Moves all relationships pointing to/from source onto target, folds non-conflicting
    source attributes onto target, removes source from ``entities``, and records a full
    reversible snapshot in ``entity_merges`` so ``undo_merge(merge_id)`` restores exact
    prior state. Raw observations and assertions are never modified or deleted.
    """
    initialize_database()
    if source_entity_id == target_entity_id:
        raise CurationError("Cannot merge an entity into itself.")

    now = _utc_now()
    with transaction() as conn:
        source = repo.get_entity_by_id(conn, source_entity_id)
        target = repo.get_entity_by_id(conn, target_entity_id)
        if source is None:
            raise CurationError(f"Source entity #{source_entity_id} not found.")
        if target is None:
            raise CurationError(f"Target entity #{target_entity_id} not found.")

        source_snapshot = {
            "id": source.id,
            "name": source.name,
            "entity_type": source.entity_type,
            "attributes": dict(source.attributes),
            "created_at": source.created_at.isoformat(),
            "updated_at": source.updated_at.isoformat(),
        }
        target_prev_attrs = dict(target.attributes)

        rels = repo.get_relationships_for_entity(conn, source_entity_id)
        moved_rels: list[dict[str, int]] = []
        for rel in rels:
            moved_rels.append(
                {
                    "id": rel.id,
                    "source_entity_id": rel.source_entity_id,
                    "target_entity_id": rel.target_entity_id,
                }
            )
            new_src = target_entity_id if rel.source_entity_id == source_entity_id else rel.source_entity_id
            new_tgt = target_entity_id if rel.target_entity_id == source_entity_id else rel.target_entity_id
            conn.execute(
                "UPDATE relationships SET source_entity_id = ?, target_entity_id = ? WHERE id = ?",
                (new_src, new_tgt, rel.id),
            )

        # Target attributes take precedence over source attributes on key collision.
        merged_attrs = {**source.attributes, **target.attributes}
        repo.update_entity_attributes(conn, target_entity_id, merged_attrs)

        # Safe to delete source row: all relationships were already re-pointed above.
        conn.execute("DELETE FROM entities WHERE id = ?", (source_entity_id,))

        cursor = conn.execute(
            """
            INSERT INTO entity_merges
                (source_entity_id, target_entity_id, source_snapshot_json,
                 moved_relationships_json, target_prev_attributes_json, reason, merged_at)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """,
            (
                source_entity_id,
                target_entity_id,
                json.dumps(source_snapshot, ensure_ascii=False),
                json.dumps(moved_rels),
                json.dumps(target_prev_attrs, ensure_ascii=False),
                reason.strip(),
                now.isoformat(),
            ),
        )
        row = conn.execute(
            "SELECT * FROM entity_merges WHERE id = ?",
            (cursor.lastrowid,),
        ).fetchone()
        return _row_to_merge_record(row, target.name)


def undo_merge(merge_id: int) -> MergeRecord:
    """
    Reverse a prior manual merge bit-for-bit: re-creates the original source
    entity with its exact original id/attributes, restores every moved
    relationship's endpoints, restores target's pre-merge attributes, and
    stamps ``undone_at`` on the append-only merge record.
    """
    initialize_database()
    now = _utc_now()
    with transaction() as conn:
        row = conn.execute(
            "SELECT * FROM entity_merges WHERE id = ?",
            (merge_id,),
        ).fetchone()
        if row is None:
            raise CurationError(f"Merge record #{merge_id} not found.")
        if row["undone_at"] is not None:
            raise CurationError(f"Merge record #{merge_id} was already undone.")

        src = json.loads(row["source_snapshot_json"])
        moved = json.loads(row["moved_relationships_json"])
        target_prev_attrs = json.loads(row["target_prev_attributes_json"])
        target_id = row["target_entity_id"]

        target = repo.get_entity_by_id(conn, target_id)
        if target is None:
            raise CurationError(
                f"Target entity #{target_id} no longer exists; undo chain must happen in reverse order."
            )
        if repo.get_entity_by_id(conn, src["id"]) is not None:
            raise CurationError(f"Entity id #{src['id']} already exists; cannot restore.")
        if repo.find_entity_by_name_and_type(conn, src["name"], src["entity_type"]) is not None:
            raise CurationError(
                f"An entity named {src['name']!r} ({src['entity_type']}) already exists."
            )

        conn.execute(
            """
            INSERT INTO entities (id, name, entity_type, attributes, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?)
            """,
            (
                src["id"],
                src["name"],
                src["entity_type"],
                json.dumps(src["attributes"], ensure_ascii=False),
                src["created_at"],
                src["updated_at"],
            ),
        )

        for item in moved:
            conn.execute(
                "UPDATE relationships SET source_entity_id = ?, target_entity_id = ? WHERE id = ?",
                (item["source_entity_id"], item["target_entity_id"], item["id"]),
            )

        repo.update_entity_attributes(conn, target_id, target_prev_attrs)
        conn.execute(
            "UPDATE entity_merges SET undone_at = ? WHERE id = ?",
            (now.isoformat(), merge_id),
        )
        updated = conn.execute(
            "SELECT * FROM entity_merges WHERE id = ?",
            (merge_id,),
        ).fetchone()
        return _row_to_merge_record(updated, target.name)


def retract_assertion(assertion_id: int, *, reason: str = "") -> RetractionRecord:
    """
    Non-destructively retract an Assertion by recording a tombstone in
    ``assertion_retractions``. The Assertion and its source Observation stay
    immutable in storage for full auditability, while curated views exclude it.
    """
    initialize_database()
    now = _utc_now()
    with transaction() as conn:
        assertion = repo.get_assertion_by_id(conn, assertion_id)
        if assertion is None:
            raise CurationError(f"Assertion #{assertion_id} not found.")

        existing = conn.execute(
            "SELECT * FROM assertion_retractions WHERE assertion_id = ? AND restored_at IS NULL",
            (assertion_id,),
        ).fetchone()
        if existing is not None:
            return _row_to_retraction_record(existing)

        cursor = conn.execute(
            """
            INSERT INTO assertion_retractions (assertion_id, reason, retracted_at)
            VALUES (?, ?, ?)
            """,
            (assertion_id, reason.strip(), now.isoformat()),
        )
        row = conn.execute(
            "SELECT * FROM assertion_retractions WHERE id = ?",
            (cursor.lastrowid,),
        ).fetchone()
        return _row_to_retraction_record(row)


def restore_assertion(retraction_id: int) -> RetractionRecord:
    """Restore a previously retracted Assertion by stamping ``restored_at``."""
    initialize_database()
    now = _utc_now()
    with transaction() as conn:
        row = conn.execute(
            "SELECT * FROM assertion_retractions WHERE id = ?",
            (retraction_id,),
        ).fetchone()
        if row is None:
            raise CurationError(f"Retraction record #{retraction_id} not found.")
        if row["restored_at"] is None:
            conn.execute(
                "UPDATE assertion_retractions SET restored_at = ? WHERE id = ?",
                (now.isoformat(), retraction_id),
            )
        updated = conn.execute(
            "SELECT * FROM assertion_retractions WHERE id = ?",
            (retraction_id,),
        ).fetchone()
        return _row_to_retraction_record(updated)


def list_curation_history() -> CurationHistory:
    initialize_database()
    with transaction() as conn:
        ent_names = {e.id: e.name for e in repo.list_entities(conn) if e.id is not None}
        merge_rows = conn.execute("SELECT * FROM entity_merges ORDER BY id DESC").fetchall()
        retract_rows = conn.execute("SELECT * FROM assertion_retractions ORDER BY id DESC").fetchall()
        merges = tuple(
            _row_to_merge_record(r, ent_names.get(r["target_entity_id"], f"#{r['target_entity_id']}"))
            for r in merge_rows
        )
        retractions = tuple(_row_to_retraction_record(r) for r in retract_rows)
        return CurationHistory(merges=merges, retractions=retractions)


def get_active_retracted_assertion_ids() -> frozenset[int]:
    initialize_database()
    with transaction() as conn:
        rows = conn.execute(
            "SELECT assertion_id FROM assertion_retractions WHERE restored_at IS NULL"
        ).fetchall()
        return frozenset(int(r["assertion_id"]) for r in rows)


def _active_merge_aliases() -> dict[tuple[str, str], tuple[str, str]]:
    """Map active merged (source_name, source_type) -> current canonical (target_name, target_type)."""
    with transaction() as conn:
        entities_by_id = {e.id: e for e in repo.list_entities(conn) if e.id is not None}
        rows = conn.execute(
            "SELECT source_snapshot_json, target_entity_id FROM entity_merges WHERE undone_at IS NULL ORDER BY id ASC"
        ).fetchall()
        aliases: dict[tuple[str, str], tuple[str, str]] = {}
        for row in rows:
            src = json.loads(row["source_snapshot_json"])
            tgt = entities_by_id.get(row["target_entity_id"])
            if tgt is not None:
                aliases[(src["name"], src["entity_type"])] = (tgt.name, tgt.entity_type)
        return aliases


def get_curated_reality_snapshot() -> RealitySnapshot:
    """
    Read-only snapshot reflecting active user-approved curations:
      * Excludes actively retracted assertions and relationships derived from them.
      * Recomputes entity attributes in memory from remaining non-retracted attribute
        assertions (including assertions originally attributed to merged aliases).
      * Leaves underlying storage untouched.
    """
    initialize_database()
    raw = get_reality_snapshot()
    retracted_ids = get_active_retracted_assertion_ids()
    aliases = _active_merge_aliases()

    if not retracted_ids and not aliases:
        return raw

    active_assertions: list[Assertion] = []
    for a in raw.assertions:
        if a.id is not None and a.id in retracted_ids:
            continue
        # Remap attribute assertions from merged aliases onto canonical target for provenance view.
        if (
            a.assertion_type == ATTRIBUTE_ASSERTION_TYPE
            and a.subject_type is not None
            and (a.subject, a.subject_type) in aliases
        ):
            tgt_name, tgt_type = aliases[(a.subject, a.subject_type)]
            active_assertions.append(
                a.model_copy(update={"subject": tgt_name, "subject_type": tgt_type})
            )
        else:
            active_assertions.append(a)

    active_relationships: tuple[Relationship, ...] = tuple(
        r for r in raw.relationships if r.assertion_id not in retracted_ids
    )

    if not retracted_ids:
        return RealitySnapshot(
            observations=raw.observations,
            assertions=tuple(active_assertions),
            entities=raw.entities,
            relationships=active_relationships,
        )

    # Recompute non-retracted attributes per (name, entity_type) in id order.
    rebuilt_attrs: dict[tuple[str, str], dict[str, Any]] = {}
    for a in active_assertions:
        if a.assertion_type == ATTRIBUTE_ASSERTION_TYPE and a.subject_type is not None:
            rebuilt_attrs.setdefault((a.subject, a.subject_type), {})[a.predicate] = a.object

    curated_entities = tuple(
        e.model_copy(update={"attributes": rebuilt_attrs.get((e.name, e.entity_type), {})})
        for e in raw.entities
    )
    return RealitySnapshot(
        observations=raw.observations,
        assertions=tuple(active_assertions),
        entities=curated_entities,
        relationships=active_relationships,
    )
