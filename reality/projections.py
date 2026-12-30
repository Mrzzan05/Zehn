"""
reality/projections.py

Pure, read-only Projections derived from RealitySnapshot (RFC-001 §4, §12;
RFC-004 §11).

A Projection is NEVER a source of truth and NEVER mutates Reality State.
Every function here is a pure transformation over ``RealitySnapshot`` (with
thin convenience wrappers calling ``get_reality_snapshot()``).

Provided projections:
  * EntityProfile & AttributeProvenance — resolves RFC-004 §11 attribute
    provenance and full attribute evolution history back to Observations;
  * TimelineEntry — chronological record of how Observations produced
    Assertions over time;
  * FragmentationCandidate — transparent read-only diagnostic highlighting
    entities of the same type whose normalized names collide or overlap
    (e.g. case differences or Persian Arabic-letter/ZWNJ variants) without
    silently merging them;
  * RealityGraphProjection — JSON-friendly graph structure (nodes + traceable
    directed edges) for visualization and graph inspection.

Dependency boundary: imports ONLY stdlib, ``reality.engine`` (read-only
snapshot types) and ``reality.schemas``. No SQL, no HTTP, no audit_store,
no classification, no providers.
"""

from dataclasses import dataclass
from datetime import datetime
from typing import Any

from reality.engine import RealitySnapshot, get_reality_snapshot
from reality.schemas import Assertion, Entity, Observation
from reality.vocabulary import ATTRIBUTE_ASSERTION_TYPE

__all__ = [
    "AttributeHistoryEntry",
    "AttributeProvenance",
    "RelationshipView",
    "EntityProfile",
    "TimelineEntry",
    "FragmentationCandidate",
    "GraphNode",
    "GraphEdge",
    "RealityGraphProjection",
    "normalize_entity_label",
    "build_entity_profile",
    "build_all_entity_profiles",
    "build_timeline",
    "detect_fragmentation_candidates",
    "build_graph_projection",
    "get_entity_profile",
    "get_timeline",
    "get_graph_projection",
]


@dataclass(frozen=True)
class AttributeHistoryEntry:
    assertion_id: int
    observation_id: int
    observation_text: str
    value: str
    asserted_at: datetime


@dataclass(frozen=True)
class AttributeProvenance:
    """RFC-004 §11: attribute provenance derived from attribute assertions in id order."""

    key: str
    current_value: Any
    latest_assertion_id: int | None
    latest_observation_id: int | None
    latest_observation_text: str | None
    history: tuple[AttributeHistoryEntry, ...]


@dataclass(frozen=True)
class RelationshipView:
    relationship_id: int
    relation_type: str
    source_entity_id: int
    source_entity_name: str
    target_entity_id: int
    target_entity_name: str
    assertion_id: int
    observation_id: int
    observation_text: str
    created_at: datetime


@dataclass(frozen=True)
class EntityProfile:
    entity: Entity
    attributes: tuple[AttributeProvenance, ...]
    outgoing: tuple[RelationshipView, ...]
    incoming: tuple[RelationshipView, ...]
    supporting_observation_ids: tuple[int, ...]


@dataclass(frozen=True)
class TimelineEntry:
    observation: Observation
    assertions: tuple[Assertion, ...]


@dataclass(frozen=True)
class FragmentationCandidate:
    entity_type: str
    entity_ids: tuple[int, ...]
    names: tuple[str, ...]
    normalized_key: str


@dataclass(frozen=True)
class GraphNode:
    id: int
    name: str
    entity_type: str
    attributes: dict[str, Any]
    in_degree: int
    out_degree: int


@dataclass(frozen=True)
class GraphEdge:
    relationship_id: int
    source_id: int
    target_id: int
    relation_type: str
    assertion_id: int
    observation_id: int
    observation_text: str


@dataclass(frozen=True)
class RealityGraphProjection:
    nodes: tuple[GraphNode, ...]
    edges: tuple[GraphEdge, ...]


def normalize_entity_label(text: str) -> str:
    """Case-fold and unify Persian/Arabic Kaf, Yeh, tatweel and ZWNJ for read-only comparison."""
    cleaned = text.strip().lower()
    cleaned = (
        cleaned.replace("\u064a", "\u06cc")
        .replace("\u0643", "\u06a9")
        .replace("\u200c", " ")
        .replace("\u0640", "")
    )
    return " ".join(cleaned.split())


def _index_snapshot(
    snapshot: RealitySnapshot,
) -> tuple[dict[int, Observation], dict[int, Assertion], dict[int, Entity]]:
    obs_by_id = {o.id: o for o in snapshot.observations if o.id is not None}
    asr_by_id = {a.id: a for a in snapshot.assertions if a.id is not None}
    ent_by_id = {e.id: e for e in snapshot.entities if e.id is not None}
    return obs_by_id, asr_by_id, ent_by_id


def _relationship_view(
    rel: Any,
    obs_by_id: dict[int, Observation],
    asr_by_id: dict[int, Assertion],
    ent_by_id: dict[int, Entity],
) -> RelationshipView:
    assertion = asr_by_id[rel.assertion_id]
    observation = obs_by_id[assertion.observation_id]
    source = ent_by_id[rel.source_entity_id]
    target = ent_by_id[rel.target_entity_id]
    return RelationshipView(
        relationship_id=rel.id,
        relation_type=rel.relation_type,
        source_entity_id=rel.source_entity_id,
        source_entity_name=source.name,
        target_entity_id=rel.target_entity_id,
        target_entity_name=target.name,
        assertion_id=rel.assertion_id,
        observation_id=observation.id,
        observation_text=observation.raw_text,
        created_at=rel.created_at,
    )


def build_entity_profile(snapshot: RealitySnapshot, entity_id: int) -> EntityProfile | None:
    """Build a complete read-only profile with attribute evolution & relationship provenance."""
    obs_by_id, asr_by_id, ent_by_id = _index_snapshot(snapshot)
    entity = ent_by_id.get(entity_id)
    if entity is None:
        return None

    # Gather attribute assertions for this entity in id order (RFC-004 §11).
    attr_history: dict[str, list[AttributeHistoryEntry]] = {}
    supporting_obs: set[int] = set()

    for a in snapshot.assertions:
        if (
            a.assertion_type == ATTRIBUTE_ASSERTION_TYPE
            and a.subject == entity.name
            and a.subject_type == entity.entity_type
            and a.id is not None
        ):
            obs = obs_by_id.get(a.observation_id)
            obs_text = obs.raw_text if obs is not None else ""
            supporting_obs.add(a.observation_id)
            attr_history.setdefault(a.predicate, []).append(
                AttributeHistoryEntry(
                    assertion_id=a.id,
                    observation_id=a.observation_id,
                    observation_text=obs_text,
                    value=a.object,
                    asserted_at=a.created_at,
                )
            )

    all_keys = list(dict.fromkeys([*entity.attributes.keys(), *attr_history.keys()]))
    attributes: list[AttributeProvenance] = []
    for key in all_keys:
        hist = tuple(attr_history.get(key, ()))
        latest = hist[-1] if hist else None
        attributes.append(
            AttributeProvenance(
                key=key,
                current_value=entity.attributes.get(key),
                latest_assertion_id=latest.assertion_id if latest else None,
                latest_observation_id=latest.observation_id if latest else None,
                latest_observation_text=latest.observation_text if latest else None,
                history=hist,
            )
        )

    outgoing: list[RelationshipView] = []
    incoming: list[RelationshipView] = []
    for rel in snapshot.relationships:
        if rel.source_entity_id == entity_id or rel.target_entity_id == entity_id:
            view = _relationship_view(rel, obs_by_id, asr_by_id, ent_by_id)
            supporting_obs.add(view.observation_id)
            if rel.source_entity_id == entity_id:
                outgoing.append(view)
            if rel.target_entity_id == entity_id:
                incoming.append(view)

    return EntityProfile(
        entity=entity,
        attributes=tuple(attributes),
        outgoing=tuple(outgoing),
        incoming=tuple(incoming),
        supporting_observation_ids=tuple(sorted(supporting_obs)),
    )


def build_all_entity_profiles(snapshot: RealitySnapshot) -> tuple[EntityProfile, ...]:
    profiles: list[EntityProfile] = []
    for entity in snapshot.entities:
        if entity.id is not None:
            profile = build_entity_profile(snapshot, entity.id)
            if profile is not None:
                profiles.append(profile)
    return tuple(profiles)


def build_timeline(snapshot: RealitySnapshot) -> tuple[TimelineEntry, ...]:
    """Chronological projection grouping assertions under each Observation in id order."""
    by_obs: dict[int, list[Assertion]] = {}
    for a in snapshot.assertions:
        by_obs.setdefault(a.observation_id, []).append(a)
    return tuple(
        TimelineEntry(
            observation=obs,
            assertions=tuple(by_obs.get(obs.id, ())) if obs.id is not None else (),
        )
        for obs in snapshot.observations
    )


def detect_fragmentation_candidates(
    snapshot: RealitySnapshot,
) -> tuple[FragmentationCandidate, ...]:
    """
    Surface potential entity-fragmentation clusters without altering Reality.
    Groups distinct entities of the same entity_type (case-insensitive) that
    share an identical normalized label (case/whitespace/Persian-letter/ZWNJ
    normalization).
    """
    buckets: dict[tuple[str, str], list[Entity]] = {}
    for entity in snapshot.entities:
        if entity.id is None:
            continue
        key = (entity.entity_type.strip().casefold(), normalize_entity_label(entity.name))
        buckets.setdefault(key, []).append(entity)

    candidates: list[FragmentationCandidate] = []
    for (_type_fold, norm_key), group in sorted(buckets.items()):
        if len(group) > 1:
            canonical_type = next(
                (e.entity_type for e in group if e.entity_type[:1].isupper()),
                group[0].entity_type,
            )
            candidates.append(
                FragmentationCandidate(
                    entity_type=canonical_type,
                    entity_ids=tuple(e.id for e in group if e.id is not None),
                    names=tuple(e.name for e in group),
                    normalized_key=norm_key,
                )
            )
    return tuple(candidates)


def build_graph_projection(snapshot: RealitySnapshot) -> RealityGraphProjection:
    """Build a graph view (nodes + traceable edges) suitable for inspection or visualization."""
    obs_by_id, asr_by_id, ent_by_id = _index_snapshot(snapshot)
    in_deg: dict[int, int] = {e.id: 0 for e in snapshot.entities if e.id is not None}
    out_deg: dict[int, int] = {e.id: 0 for e in snapshot.entities if e.id is not None}

    edges: list[GraphEdge] = []
    for rel in snapshot.relationships:
        view = _relationship_view(rel, obs_by_id, asr_by_id, ent_by_id)
        out_deg[rel.source_entity_id] = out_deg.get(rel.source_entity_id, 0) + 1
        in_deg[rel.target_entity_id] = in_deg.get(rel.target_entity_id, 0) + 1
        edges.append(
            GraphEdge(
                relationship_id=view.relationship_id,
                source_id=view.source_entity_id,
                target_id=view.target_entity_id,
                relation_type=view.relation_type,
                assertion_id=view.assertion_id,
                observation_id=view.observation_id,
                observation_text=view.observation_text,
            )
        )

    nodes = tuple(
        GraphNode(
            id=e.id,
            name=e.name,
            entity_type=e.entity_type,
            attributes=dict(e.attributes),
            in_degree=in_deg.get(e.id, 0),
            out_degree=out_deg.get(e.id, 0),
        )
        for e in snapshot.entities
        if e.id is not None
    )
    return RealityGraphProjection(nodes=nodes, edges=tuple(edges))


# Convenience read-only entry points over the live Reality store.

def get_entity_profile(entity_id: int) -> EntityProfile | None:
    return build_entity_profile(get_reality_snapshot(), entity_id)


def get_timeline() -> tuple[TimelineEntry, ...]:
    return build_timeline(get_reality_snapshot())


def get_graph_projection() -> RealityGraphProjection:
    return build_graph_projection(get_reality_snapshot())
