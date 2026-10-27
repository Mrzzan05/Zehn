"""
T1.1: read-only snapshot of Reality.

The repository gains four list functions and the Engine one read-only
passthrough, get_reality_snapshot(), in the same pattern as get_full_trace().
This is what a runner needs to print the resulting Reality Model without
holding any SQL itself.
"""

import dataclasses
import inspect

import pytest

from reality import db, engine
from reality import repository as repo
from reality.schemas import Assertion, Entity, Observation, Relationship


def _rel(obs_id, **overrides):
    fields = dict(
        observation_id=obs_id, assertion_type="relationship",
        subject="Sara", subject_type="Person", predicate="works_at",
        object="Acme", object_type="Company",
    )
    fields.update(overrides)
    return Assertion(**fields)


def _attr(obs_id, **overrides):
    fields = dict(
        observation_id=obs_id, assertion_type="attribute",
        subject="Sara", subject_type="Person", predicate="mood", object="happy",
    )
    fields.update(overrides)
    return Assertion(**fields)


def test_list_functions_return_every_row_in_creation_order(conn):
    o1 = repo.create_observation(conn, Observation(raw_text="Sara works at Acme"))
    o2 = repo.create_observation(conn, Observation(raw_text="Sara is happy"))
    a1 = repo.create_assertion(conn, _rel(o1.id))
    a2 = repo.create_assertion(conn, _attr(o2.id))
    sara = repo.create_entity(conn, Entity(name="Sara", entity_type="Person"))
    acme = repo.create_entity(conn, Entity(name="Acme", entity_type="Company"))
    rel = repo.create_relationship(conn, Relationship(
        source_entity_id=sara.id, target_entity_id=acme.id,
        relation_type="works_at", assertion_id=a1.id))

    assert repo.list_observations(conn) == [o1, o2]
    assert repo.list_assertions(conn) == [a1, a2]
    assert repo.list_entities(conn) == [sara, acme]
    assert repo.list_relationships(conn) == [rel]


def test_list_functions_return_empty_lists_on_an_empty_database(conn):
    assert repo.list_observations(conn) == []
    assert repo.list_assertions(conn) == []
    assert repo.list_entities(conn) == []
    assert repo.list_relationships(conn) == []


def test_order_is_by_id_and_not_by_timestamp(conn):
    # The newer id carries the OLDER timestamp: ordering must follow the id (I-39 spirit).
    conn.execute("INSERT INTO observations (raw_text, created_at) VALUES ('first', '2026-06-01T00:00:00+00:00')")
    conn.execute("INSERT INTO observations (raw_text, created_at) VALUES ('second', '2026-01-01T00:00:00+00:00')")

    assert [o.raw_text for o in repo.list_observations(conn)] == ["first", "second"]


def test_the_snapshot_of_an_empty_reality_is_four_empty_tuples():
    snap = engine.get_reality_snapshot()

    assert snap.observations == ()
    assert snap.assertions == ()
    assert snap.entities == ()
    assert snap.relationships == ()


def test_the_snapshot_reflects_what_the_engine_applied():
    o1 = engine.process_observation(Observation(raw_text="Sara works at Acme"))
    engine.process_assertion(_rel(o1.id))
    o2 = engine.process_observation(Observation(raw_text="Sara is happy"))
    engine.process_assertion(_attr(o2.id))
    o3 = engine.process_observation(Observation(raw_text="Sara is sad"))
    engine.process_assertion(_attr(o3.id, object="sad"))

    snap = engine.get_reality_snapshot()

    assert [o.raw_text for o in snap.observations] == [
        "Sara works at Acme", "Sara is happy", "Sara is sad"]
    assert [a.assertion_type for a in snap.assertions] == ["relationship", "attribute", "attribute"]
    assert [(e.name, e.entity_type) for e in snap.entities] == [("Sara", "Person"), ("Acme", "Company")]
    assert snap.entities[0].attributes == {"mood": "sad"}  # newest assertion wins
    assert [r.relation_type for r in snap.relationships] == ["works_at"]
    assert snap.relationships[0].assertion_id == snap.assertions[0].id


def test_the_snapshot_is_immutable_and_its_fields_are_tuples():
    engine.process_observation(Observation(raw_text="x"))

    snap = engine.get_reality_snapshot()

    for field in ("observations", "assertions", "entities", "relationships"):
        assert isinstance(getattr(snap, field), tuple)
    with pytest.raises(dataclasses.FrozenInstanceError):
        snap.observations = ()


def test_taking_a_snapshot_changes_nothing_in_the_database():
    o = engine.process_observation(Observation(raw_text="Sara works at Acme"))
    engine.process_assertion(_rel(o.id))
    before = db.DB_PATH.read_bytes()

    engine.get_reality_snapshot()
    engine.get_reality_snapshot()

    assert db.DB_PATH.read_bytes() == before


@pytest.mark.parametrize(
    "name", ["list_observations", "list_assertions", "list_entities", "list_relationships"]
)
def test_the_list_functions_contain_no_write_statement(name):
    source = inspect.getsource(getattr(repo, name)).upper()

    for keyword in ("INSERT", "UPDATE", "DELETE", "REPLACE", "DROP", "ALTER"):
        assert keyword not in source
