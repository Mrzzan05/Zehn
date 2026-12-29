"""
Tests for reality/projections.py: read-only Reality Model projections
(entity profiles, RFC-004 §11 attribute provenance & history, timeline,
fragmentation diagnostics, and graph projection).
"""

import ast
from pathlib import Path

from reality import db, engine, projections
from reality.schemas import Assertion, Observation

PROJECTIONS_SOURCE = Path(__file__).resolve().parents[2] / "reality" / "projections.py"
ALLOWED_IMPORTS = {
    "dataclasses",
    "datetime",
    "typing",
    "reality.engine",
    "reality.schemas",
    "reality.vocabulary",
}


def _imported_modules(path: Path) -> set[str]:
    tree = ast.parse(path.read_text(encoding="utf-8"))
    modules: set[str] = set()
    for node in ast.walk(tree):
        if isinstance(node, ast.Import):
            modules.update(alias.name for alias in node.names)
        elif isinstance(node, ast.ImportFrom) and node.module:
            modules.add(node.module)
    return modules


def _ingest(text: str, *assertions_spec):
    obs = engine.process_observation(Observation(raw_text=text))
    results = []
    for spec in assertions_spec:
        results.append(engine.process_assertion(Assertion(observation_id=obs.id, **spec)))
    return obs, results


def test_entity_profile_derives_attribute_history_provenance_and_relationships():
    obs1, res1 = _ingest(
        "Sara works at Acme",
        dict(
            assertion_type="relationship",
            subject="Sara", subject_type="Person",
            predicate="works_at",
            object="Acme", object_type="Company",
        ),
    )
    obs2, _ = _ingest(
        "Sara is happy",
        dict(
            assertion_type="attribute",
            subject="Sara", subject_type="Person",
            predicate="mood", object="happy",
        ),
    )
    obs3, res3 = _ingest(
        "Sara is sad",
        dict(
            assertion_type="attribute",
            subject="Sara", subject_type="Person",
            predicate="mood", object="sad",
        ),
    )

    sara_id = res1[0].subject_entity.id
    acme_id = res1[0].object_entity.id
    before_bytes = db.DB_PATH.read_bytes()

    sara = projections.get_entity_profile(sara_id)
    acme = projections.get_entity_profile(acme_id)

    assert sara is not None and acme is not None
    assert db.DB_PATH.read_bytes() == before_bytes  # strictly read-only

    # Attribute provenance points to latest assertion (RFC-004 §11) and preserves full history.
    assert len(sara.attributes) == 1
    mood = sara.attributes[0]
    assert mood.key == "mood"
    assert mood.current_value == "sad"
    assert mood.latest_assertion_id == res3[0].assertion.id
    assert mood.latest_observation_id == obs3.id
    assert mood.latest_observation_text == "Sara is sad"
    assert [h.value for h in mood.history] == ["happy", "sad"]
    assert [h.observation_id for h in mood.history] == [obs2.id, obs3.id]

    # Outgoing vs incoming relationships with full observation text.
    assert len(sara.outgoing) == 1 and sara.incoming == ()
    assert sara.outgoing[0].relation_type == "works_at"
    assert sara.outgoing[0].target_entity_name == "Acme"
    assert sara.outgoing[0].observation_id == obs1.id
    assert len(acme.incoming) == 1 and acme.outgoing == ()
    assert sara.supporting_observation_ids == (obs1.id, obs2.id, obs3.id)


def test_unknown_entity_profile_returns_none():
    assert projections.get_entity_profile(9999) is None


def test_timeline_groups_assertions_under_each_observation_in_id_order():
    obs1, _ = _ingest("No claims here")
    obs2, _ = _ingest(
        "Sara is happy",
        dict(assertion_type="attribute", subject="Sara", subject_type="Person", predicate="mood", object="happy"),
    )

    timeline = projections.get_timeline()

    assert [t.observation.id for t in timeline] == [obs1.id, obs2.id]
    assert timeline[0].assertions == ()
    assert len(timeline[1].assertions) == 1
    assert timeline[1].assertions[0].predicate == "mood"


def test_fragmentation_detector_flags_case_and_persian_variants_without_mutating_reality():
    _ingest("Sara", dict(assertion_type="attribute", subject="Sara", subject_type="Person", predicate="mood", object="happy"))
    _ingest("sara", dict(assertion_type="attribute", subject="sara", subject_type="Person", predicate="city", object="Tehran"))
    # Persian Yeh/Kaf vs Arabic Yeh/Kaf
    _ingest("fa1", dict(assertion_type="attribute", subject="آکمه", subject_type="Company", predicate="size", object="small"))
    _ingest("fa2", dict(assertion_type="attribute", subject="آكمه", subject_type="Company", predicate="city", object="Tehran"))
    # Different entity_type must NOT be grouped as fragmentation
    _ingest("planet", dict(assertion_type="attribute", subject="sara", subject_type="Planet", predicate="mass", object="1"))

    snap = engine.get_reality_snapshot()
    before_bytes = db.DB_PATH.read_bytes()

    candidates = projections.detect_fragmentation_candidates(snap)

    assert db.DB_PATH.read_bytes() == before_bytes
    assert len(candidates) == 2
    by_type = {c.entity_type: c for c in candidates}
    assert set(by_type["Person"].names) == {"Sara", "sara"}
    assert set(by_type["Company"].names) == {"آکمه", "آكمه"}


def test_graph_projection_computes_degrees_and_traceable_edges():
    _ingest(
        "Sara works at Acme",
        dict(
            assertion_type="relationship",
            subject="Sara", subject_type="Person",
            predicate="works_at",
            object="Acme", object_type="Company",
        ),
    )

    graph = projections.get_graph_projection()

    assert len(graph.nodes) == 2
    assert len(graph.edges) == 1
    nodes = {n.name: n for n in graph.nodes}
    assert (nodes["Sara"].out_degree, nodes["Sara"].in_degree) == (1, 0)
    assert (nodes["Acme"].out_degree, nodes["Acme"].in_degree) == (0, 1)
    assert graph.edges[0].observation_text == "Sara works at Acme"


def test_projections_module_imports_only_its_strict_read_only_allowlist():
    assert _imported_modules(PROJECTIONS_SOURCE) - ALLOWED_IMPORTS == set()
