"""
Phase D (v2) tests:
  * Case-insensitive entity_type fragmentation detection
  * Explicit Self Entity resolution & canonical Title-Case entity_type normalization
  * User-approved Manual Entity Merge with bit-for-bit Undo
  * Non-destructive Assertion Retraction & Restore (immutable history preserved)
"""

import pytest

from reality import curation, db, engine, projections
from reality.cli import create_runtime
from reality.schemas import Assertion, Observation
from reality.self_resolution import canonicalize_entity_type, resolve_self_and_types


def _ingest(text: str, *assertions_spec):
    obs = engine.process_observation(Observation(raw_text=text))
    results = []
    for spec in assertions_spec:
        results.append(engine.process_assertion(Assertion(observation_id=obs.id, **spec)))
    return obs, results


def test_fragmentation_detector_catches_entity_type_casing_differences():
    _ingest("1", dict(assertion_type="attribute", subject="سارا", subject_type="Person", predicate="city", object="Tehran"))
    _ingest("2", dict(assertion_type="attribute", subject="سارا", subject_type="person", predicate="mood", object="happy"))
    _ingest("3", dict(assertion_type="attribute", subject="کافه", subject_type="Location", predicate="city", object="Urmia"))
    _ingest("4", dict(assertion_type="attribute", subject="کافه", subject_type="location", predicate="note", object="cozy"))

    snap = engine.get_reality_snapshot()
    candidates = projections.detect_fragmentation_candidates(snap)

    assert len(candidates) == 2
    by_type = {c.entity_type: c for c in candidates}
    assert set(by_type) == {"Person", "Location"}
    assert len(by_type["Person"].entity_ids) == 2
    assert len(by_type["Location"].entity_ids) == 2


def test_self_resolution_and_canonical_types_preserve_malformed_claims_for_firewall():
    raw = [
        {
            "assertion_type": "relationship",
            "subject_text": "من",
            "subject_type": "person",
            "predicate": "visited",
            "object_text": "کافه",
            "object_type": "location",
        },
        {
            "assertion_type": "relationship",
            "subject_text": "متین",
            "subject_type": "Person",
            "predicate": "friends_with",
            "object_text": "خودم",
            "object_type": "person",
        },
        "malformed_fragment_must_survive_for_firewall",
        {
            "assertion_type": "attribute",
            "subject_text": "I",
            "subject_type": "user",
            "predicate": "mood",
            "object_text": "focused",
        },
    ]

    out = resolve_self_and_types(raw, self_entity_name="مهرسان", canonicalize_types=True)

    assert out[0]["subject_text"] == "مهرسان"
    assert out[0]["subject_type"] == "Person"
    assert out[0]["object_type"] == "Location"
    assert out[1]["object_text"] == "مهرسان"
    assert out[1]["object_type"] == "Person"
    assert out[2] == "malformed_fragment_must_survive_for_firewall"
    assert out[3]["subject_text"] == "مهرسان"
    assert out[3]["subject_type"] == "Person"
    assert canonicalize_entity_type("event") == "Event"
    assert canonicalize_entity_type("   ") == "   "
    assert canonicalize_entity_type(123) == 123


def test_runtime_self_resolution_preserves_verbatim_observation_and_audits_drops():
    claims = [
        {
            "assertion_type": "relationship",
            "subject_text": "من",
            "subject_type": "person",
            "predicate": "attended",
            "object_text": "مسابقه برنامه‌نویسی",
            "object_type": "event",
        },
        "bad_fragment",
    ]
    rt = create_runtime(
        replay_steps=[claims],
        self_entity_name="مهرسان",
        canonicalize_types=True,
    )

    run = rt.ingest("امروز من در مسابقه برنامه‌نویسی شرکت کردم")

    assert run.status == "ok"
    assert run.observation is not None
    assert run.observation.raw_text == "امروز من در مسابقه برنامه‌نویسی شرکت کردم"
    assert run.normalization_drops == 1
    assert len(run.outcomes) == 1
    assert run.outcomes[0].subject_entity.name == "مهرسان"
    assert run.outcomes[0].subject_entity.entity_type == "Person"
    assert run.outcomes[0].object_entity.entity_type == "Event"


def test_manual_entity_merge_and_exact_undo_preserve_observations_and_assertions():
    _, res1 = _ingest(
        "Mehrsan studies at Urmia University",
        dict(
            assertion_type="relationship",
            subject="Mehrsan", subject_type="Person",
            predicate="studies_at",
            object="Urmia University", object_type="University",
        ),
    )
    _, res2 = _ingest(
        "mehrsan works at Zehn",
        dict(
            assertion_type="relationship",
            subject="mehrsan", subject_type="Person",
            predicate="works_at",
            object="Zehn", object_type="Project",
        ),
        dict(
            assertion_type="attribute",
            subject="mehrsan", subject_type="Person",
            predicate="city", object="Urmia",
        ),
    )

    target_id = res1[0].subject_entity.id
    source_id = res2[0].subject_entity.id

    before = engine.get_reality_snapshot()
    assert len(before.entities) == 4
    assert len(before.relationships) == 2

    # Merge lowercase duplicate (#source) into canonical (#target)
    merged = curation.merge_entities(source_id, target_id, reason="Same person")
    assert merged.source_entity_id == source_id
    assert merged.target_entity_id == target_id
    assert merged.undone_at is None
    assert len(merged.moved_relationship_ids) == 1

    after_merge = curation.get_curated_reality_snapshot()
    assert len(after_merge.entities) == 3
    assert len(after_merge.observations) == 2  # immutable
    assert len(after_merge.assertions) == 3    # immutable
    assert len(after_merge.relationships) == 2

    profile = projections.build_entity_profile(after_merge, target_id)
    assert profile is not None
    assert profile.entity.attributes["city"] == "Urmia"
    assert {r.relation_type for r in profile.outgoing} == {"studies_at", "works_at"}
    assert any(a.key == "city" and a.latest_observation_id == 2 for a in profile.attributes)

    # Full trace still reaches original immutable Observation!
    trace = engine.get_full_trace(res2[0].relationship.id)
    assert trace is not None
    assert trace[2].raw_text == "mehrsan works at Zehn"

    # Undo restores exact original entities, IDs, attributes, and relationship endpoints
    undone = curation.undo_merge(merged.id)
    assert undone.undone_at is not None

    after_undo = engine.get_reality_snapshot()
    assert [(e.id, e.name, e.entity_type, e.attributes) for e in after_undo.entities] == [
        (e.id, e.name, e.entity_type, e.attributes) for e in before.entities
    ]
    assert [(r.id, r.source_entity_id, r.target_entity_id) for r in after_undo.relationships] == [
        (r.id, r.source_entity_id, r.target_entity_id) for r in before.relationships
    ]

    with pytest.raises(curation.CurationError):
        curation.undo_merge(merged.id)  # double undo refused cleanly


def test_non_destructive_assertion_retraction_and_restore():
    _, res1 = _ingest(
        "Sara is happy",
        dict(assertion_type="attribute", subject="Sara", subject_type="Person", predicate="mood", object="happy"),
    )
    _, res2 = _ingest(
        "Sara is stressed",
        dict(assertion_type="attribute", subject="Sara", subject_type="Person", predicate="mood", object="stressed"),
    )
    _, res3 = _ingest(
        "Sara works at WrongCo",
        dict(
            assertion_type="relationship",
            subject="Sara", subject_type="Person",
            predicate="works_at",
            object="WrongCo", object_type="Company",
        ),
    )

    sara_id = res1[0].subject_entity.id

    # Retract the incorrect stressed mood & wrong company relationship
    ret_attr = curation.retract_assertion(res2[0].assertion.id, reason="Misextracted")
    ret_rel = curation.retract_assertion(res3[0].assertion.id, reason="Wrong relation")

    # Raw Reality storage stays 100% immutable!
    raw = engine.get_reality_snapshot()
    assert len(raw.assertions) == 3
    assert len(raw.relationships) == 1

    # Curated snapshot excludes retracted assertions & restores prior mood ("happy")!
    curated = curation.get_curated_reality_snapshot()
    assert len(curated.assertions) == 1
    assert len(curated.relationships) == 0
    sara_profile = projections.build_entity_profile(curated, sara_id)
    assert sara_profile is not None
    assert sara_profile.entity.attributes == {"mood": "happy"}
    assert sara_profile.outgoing == ()

    # Restoring brings both back cleanly
    curation.restore_assertion(ret_attr.id)
    curation.restore_assertion(ret_rel.id)
    restored = curation.get_curated_reality_snapshot()
    assert len(restored.assertions) == 3
    assert len(restored.relationships) == 1
    assert projections.build_entity_profile(restored, sara_id).entity.attributes == {"mood": "stressed"}
