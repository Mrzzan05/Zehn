"""
T1.2: the command-line runner.

The CLI drives the real pipeline (orchestrator, extraction, Engine, repository,
persistent audit) and prints every stage. It holds no SQL and no semantic
logic. Until a real model provider exists (T2), the only provider it can run
is the replay provider, which returns scripted provider output from a file.

Tests live in tests/e2e/ to get the isolated-database fixture. The audit file
sits next to the Reality database, so it is isolated too.
"""

import ast
import io
import json
import re
from pathlib import Path

import pytest

from reality import cli, db, engine
from reality.audit_diagnostics import count_drops, drops_for_observation
from reality.provider_errors import ProviderInvalidResponse, ProviderTimeout
from tests.support.fake_provider import ScriptedProvider

REALITY_DIR = Path(__file__).resolve().parents[2] / "reality"
CLI_SOURCE = REALITY_DIR / "cli.py"

STAGES = [
    "[1] OBSERVATION",
    "[2] EXTRACTION",
    "[3] ENGINE",
    "[4] REPOSITORY",
    "[5] AUDIT",
    "REALITY MODEL",
]


def _rel(**overrides):
    fields = {
        "assertion_type": "relationship",
        "subject_text": "Sara", "subject_type": "Person",
        "predicate": "works_at",
        "object_text": "Acme", "object_type": "Company",
    }
    fields.update(overrides)
    return fields


def _attr(**overrides):
    fields = {
        "assertion_type": "attribute",
        "subject_text": "Sara", "subject_type": "Person",
        "predicate": "mood", "object_text": "happy",
    }
    fields.update(overrides)
    return fields


def _audit_path() -> Path:
    return db.DB_PATH.with_name("audit.db")


def _run(text, provider, **kwargs):
    buf = io.StringIO()
    rc = cli.run_sentence(text, provider=provider, out=buf, **kwargs)
    return rc, buf.getvalue()


def _main(argv, stdin=""):
    buf = io.StringIO()
    rc = cli.main(argv, stdin=io.StringIO(stdin), stdout=buf)
    return rc, buf.getvalue()


def _claims_file(tmp_path, *steps) -> str:
    path = tmp_path / "claims.json"
    path.write_text(json.dumps(list(steps)), encoding="utf-8")
    return str(path)


def _imported_modules(path: Path) -> set[str]:
    tree = ast.parse(path.read_text(encoding="utf-8"))
    modules: set[str] = set()
    for node in ast.walk(tree):
        if isinstance(node, ast.Import):
            modules.update(alias.name for alias in node.names)
        elif isinstance(node, ast.ImportFrom) and node.module:
            modules.add(node.module)
            if node.module == "reality":
                modules.update(f"reality.{alias.name}" for alias in node.names)
    return modules


def test_every_stage_is_printed_once_and_in_pipeline_order():
    rc, out = _run("Sara works at Acme", ScriptedProvider([_rel()]))

    assert rc == 0
    positions = []
    for header in STAGES:
        assert out.count(header) == 1, header
        positions.append(out.index(header))
    assert positions == sorted(positions)
    assert re.search(r"^\s*id: 1$", out, re.M)
    assert "Sara works at Acme" in out
    assert "claims accepted: 1" in out


def test_a_mixed_batch_prints_each_drop_and_the_persisted_audit_rows():
    claims = [
        _rel(),                           # valid
        "junk",                           # normalization drop
        _attr(confidence=0.9),            # normalization drop
        _rel(assertion_type="banana"),    # validation drop
        _attr(),                          # valid
    ]

    rc, out = _run("mixed", ScriptedProvider(claims))

    assert rc == 0
    assert "claims accepted: 2" in out
    assert "normalization drops: 2" in out
    assert "validation drops: 1" in out
    assert "Fragment is not a dictionary." in out
    assert "persisted drops: 3" in out
    assert out.count("stage=normalization") == 2
    assert out.count("stage=validation") == 1
    # What was printed is what is stored.
    assert len(drops_for_observation(_audit_path(), 1)) == 3


def test_the_summary_describes_the_resulting_reality_model():
    _run("Sara works at Acme", ScriptedProvider([_rel()]))
    _run("Sara is happy", ScriptedProvider([_attr()]))

    rc, out = _run("Sara is sad", ScriptedProvider([_attr(object_text="sad")]))

    assert rc == 0
    summary = out[out.index("REALITY MODEL"):]
    for label, count in (("observations", 3), ("assertions", 3), ("entities", 2), ("relationships", 1)):
        assert re.search(rf"^\s*{label}: {count}$", summary, re.M), label
    assert "Sara (Person)" in summary
    assert "mood=sad" in summary          # the newest attribute wins
    assert "mood=happy" not in summary
    assert "Sara -[works_at]-> Acme" in summary
    assert "Sara works at Acme" in summary  # observations are listed too


def test_a_provider_failure_exits_with_2_and_still_shows_what_was_persisted():
    provider = ScriptedProvider(ProviderTimeout("first"), ProviderTimeout("last"))

    rc, out = _run("Sara works at Acme", provider)

    assert rc == 2
    assert "FAILED" in out and "ProviderTimeout" in out
    assert "provider calls: 2" in out
    assert re.search(r"\[3\] ENGINE\s+not reached", out)
    summary = out[out.index("REALITY MODEL"):]
    assert re.search(r"^\s*observations: 1$", summary, re.M)
    assert re.search(r"^\s*assertions: 0$", summary, re.M)


def test_a_malformed_root_exits_with_2_and_shows_its_audit_row():
    rc, out = _run("x", ScriptedProvider("not a list"))

    assert rc == 2
    assert "ExtractionMalformedOutput" in out
    assert "persisted drops: 1" in out
    assert "stage=normalization" in out
    assert count_drops(_audit_path()) == 1


def test_an_empty_sentence_is_rejected_before_any_side_effect():
    provider = ScriptedProvider([_rel()])

    rc, out = _run("   ", provider)

    assert rc == 2
    assert "empty" in out
    assert provider.calls == []
    assert engine.get_reality_snapshot().observations == ()
    assert not _audit_path().exists()


def test_verbose_adds_the_raw_provider_output_and_the_trace_and_default_does_not():
    claims = [_rel(), "junk"]

    _, quiet = _run("Sara works at Acme", ScriptedProvider(claims))
    _, loud = _run("Sara works at Acme", ScriptedProvider(claims), verbose=True)

    chain = r"Relationship #\d+ -> Assertion #\d+ -> Observation #\d+"
    for detail in ("raw provider output", chain, "hash="):
        assert not re.search(detail, quiet), detail
        assert re.search(detail, loud), detail
    assert "works_at" in loud         # the raw output itself is shown
    assert "traceable: 1/1" in quiet  # the concise default still proves the trace


def test_persian_text_is_persisted_and_printed_intact():
    text = "سارا در شرکت آکمه کار می‌کند"
    claims = [_rel(subject_text="سارا", object_text="آکمه")]

    rc, out = _run(text, ScriptedProvider(claims))

    assert rc == 0
    assert text in out
    assert "سارا (Person)" in out
    assert engine.get_reality_snapshot().observations[0].raw_text == text


def test_the_replay_provider_returns_its_entries_unchanged_and_in_order():
    first, second, third = [_rel()], "not a list", None
    provider = cli.ReplayProvider([first, second, third])

    assert provider.extract(object()) is first
    assert provider.extract(object()) is second
    assert provider.extract(object()) is third


def test_the_replay_provider_reports_an_exhausted_script_as_an_invalid_response():
    provider = cli.ReplayProvider([[_rel()]])
    provider.extract(object())

    with pytest.raises(ProviderInvalidResponse, match="no entry"):
        provider.extract(object())


def test_main_runs_a_sentence_from_a_claims_file(tmp_path):
    claims = _claims_file(tmp_path, [_rel()])

    rc, out = _main(["Sara works at Acme", "--claims", claims])

    assert rc == 0
    assert "Sara -[works_at]-> Acme" in out
    assert len(engine.get_reality_snapshot().relationships) == 1


def test_main_without_a_claims_file_explains_that_no_provider_is_configured():
    rc, out = _main(["Sara works at Acme"])

    assert rc == 2
    assert "no provider" in out
    assert engine.get_reality_snapshot().observations == ()
    assert not _audit_path().exists()


@pytest.mark.parametrize("content", [None, "{not json", '{"a": 1}'], ids=["missing", "invalid-json", "not-an-array"])
def test_a_bad_claims_file_fails_before_any_side_effect(tmp_path, content):
    path = tmp_path / "claims.json"
    if content is not None:
        path.write_text(content, encoding="utf-8")

    rc, out = _main(["Sara works at Acme", "--claims", str(path)])

    assert rc == 2
    assert "claims file" in out
    assert engine.get_reality_snapshot().observations == ()
    assert not _audit_path().exists()


def test_main_without_a_sentence_or_interactive_mode_exits_with_2(tmp_path):
    rc, out = _main(["--claims", _claims_file(tmp_path, [_rel()])])

    assert rc == 2
    assert "sentence" in out


def test_fresh_resets_both_databases_and_without_it_runs_accumulate(tmp_path):
    claims = _claims_file(tmp_path, [_rel(), "junk"])

    _main(["first", "--claims", claims])
    _main(["second", "--claims", claims])
    assert len(engine.get_reality_snapshot().observations) == 2
    assert count_drops(_audit_path()) == 2

    rc, out = _main(["third", "--claims", claims, "--fresh"])

    assert rc == 0
    snapshot = engine.get_reality_snapshot()
    assert [o.raw_text for o in snapshot.observations] == ["third"]
    assert snapshot.observations[0].id == 1
    assert count_drops(_audit_path()) == 1


def test_interactive_mode_handles_each_line_in_one_session_and_reuses_entities(tmp_path):
    claims = _claims_file(tmp_path, [_rel()], [_attr()])
    typed = "Sara works at Acme\n\nSara is happy\n:summary\n:quit\n"

    rc, out = _main(["--interactive", "--claims", claims], stdin=typed)

    assert rc == 0
    assert out.count("[1] OBSERVATION") == 2          # the blank line did nothing
    assert out.count("REALITY MODEL") == 2            # ":summary" and the final one
    assert "zehn> " in out
    snapshot = engine.get_reality_snapshot()
    assert [(e.name, e.entity_type) for e in snapshot.entities] == [("Sara", "Person"), ("Acme", "Company")]
    assert snapshot.entities[0].attributes == {"mood": "happy"}


def test_interactive_mode_survives_a_failed_sentence_and_ends_on_end_of_input(tmp_path):
    claims = _claims_file(tmp_path, [_rel()])  # one entry, two sentences

    rc, out = _main(["--interactive", "--claims", claims], stdin="first\nsecond\n")

    assert rc == 0
    assert "FAILED" in out and "no entry" in out
    assert out.count("REALITY MODEL") == 1            # only the final summary
    assert len(engine.get_reality_snapshot().observations) == 2  # intake comes first (R1)


def test_the_cli_holds_no_sql():
    # T3.3 lifted the T1 ban on classification: the CLI is the composition root of the
    # classification side branch. What it may import from there is pinned in test_cli_classify.py.
    forbidden = ("sqlite3", "reality.repository")

    imported = _imported_modules(CLI_SOURCE)

    offenders = {m for m in imported if any(m == f or m.startswith(f + ".") for f in forbidden)}
    assert offenders == set()


def test_nothing_else_in_reality_imports_the_cli():
    offenders = {}
    for path in REALITY_DIR.rglob("*.py"):
        if path.name == "cli.py":
            continue
        hits = sorted(m for m in _imported_modules(path) if m == "reality.cli")
        if hits:
            offenders[str(path.relative_to(REALITY_DIR))] = hits
    assert offenders == {}
