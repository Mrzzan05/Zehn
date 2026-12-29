"""
T3.3: the classification SIDE BRANCH in the command line.

    Observation -> Extraction -> Reality Model          (unchanged)
               \\-> Classification -> Semantic Proposals  (new: isolated, displayed only)

RFC-004 section 3 and I-31/I-32: classification is a sibling of the Reality
path. It never influences Reality, never fails, delays or rolls it back, and
nothing it produces is stored. The CLI is the composition root: it builds the
classification provider next to the extraction provider and runs the existing
classification pipeline after the Reality path has finished and been printed.

Rules pinned here:
  * classification is opt-in (--classify, which needs --model) and reuses the
    server settings of --model; with it off, nothing about classification is
    called or printed;
  * the branch starts only after the Reality path is complete and printed, on
    the PERSISTED Observation, and writes nothing to the Reality database or
    the audit file;
  * Reality (database, audit rows, exit code) is identical whatever the
    classifier does: good, garbage, silent or failing;
  * a classification failure is shown as isolated and never changes the exit
    code; there is no retry inside the branch;
  * proposals and drops are displayed only, outside the REALITY MODEL summary;
  * the orchestrator is untouched, and the CLI reaches classification only
    through its public entry points.

Lives in tests/e2e/ for the isolated-database fixture.
"""

import ast
import inspect
import io
import json
import re
from pathlib import Path

import pytest

from reality import cli, db, engine, orchestrator
from reality.audit_diagnostics import count_drops, drops_for_observation
from reality.provider_errors import ProviderInvalidResponse, ProviderTimeout, ProviderUnavailable
from tests.support.fake_classifier import ScriptedClassifier
from tests.support.fake_provider import ScriptedProvider
from tests.support.stub_llm_server import StubLLMServer, chat_completion

REALITY_DIR = Path(__file__).resolve().parents[2] / "reality"
CLI_SOURCE = REALITY_DIR / "cli.py"

PERSIAN = "سارا در شرکت آکمه کار می‌کند"  # contains a zero-width non-joiner
SECTION = "[6] CLASSIFICATION (side branch: annotation only, not stored)"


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


def _proposal(observation_id="1", **overrides):
    fields = {
        "source_observation_id": observation_id,
        "semantic_type": "Fact",
        "candidate_subject_descriptor": {"label": "Sara", "attributes": []},
        "predicate": "works_at",
        "object_text": "Acme",
        "temporal_markers": [],
        "classification_confidence": 0.9,
        "derivation_metadata": {"derivation_type": "explicit", "engine": "qwen-test"},
    }
    fields.update(overrides)
    return {k: v for k, v in fields.items() if v is not _OMIT}


_OMIT = object()


def _audit_path() -> Path:
    return db.DB_PATH.with_name("audit.db")


def _reset() -> None:
    for path in (db.DB_PATH, _audit_path()):
        if path.exists():
            path.unlink()
    db.initialize_database()


def _run(text, provider, classifier=None, **kwargs):
    buf = io.StringIO()
    rc = cli.run_sentence(text, provider=provider, classifier=classifier, out=buf, **kwargs)
    return rc, buf.getvalue()


def _main(argv, stdin=""):
    buf = io.StringIO()
    rc = cli.main(argv, stdin=io.StringIO(stdin), stdout=buf)
    return rc, buf.getvalue()


def _reality_view():
    """Everything Reality holds, without timestamps: what must not depend on classification."""
    snap = engine.get_reality_snapshot()
    return (
        [(o.id, o.raw_text) for o in snap.observations],
        [(a.id, a.observation_id, a.assertion_type, a.subject, a.subject_type, a.predicate,
          a.object, a.object_type) for a in snap.assertions],
        [(e.id, e.name, e.entity_type, dict(e.attributes)) for e in snap.entities],
        [(r.id, r.source_entity_id, r.target_entity_id, r.relation_type, r.assertion_id)
         for r in snap.relationships],
    )


def _audit_view():
    if not _audit_path().exists():
        return None
    return [(r.stage, r.reason_preview, r.payload_hash) for r in drops_for_observation(_audit_path(), 1)]


def _section(out: str) -> str:
    return out[out.index("[6] CLASSIFICATION"):]


class _Spy:
    """A classifier that records what Reality looked like at the moment it was called."""

    def __init__(self, buf=None, output=None):
        self.buf = buf
        self.output = [] if output is None else output
        self.calls = []
        self.snapshot = None
        self.printed = None
        self.db_bytes = None
        self.audit_bytes = None

    def classify(self, observation):
        self.calls.append(observation)
        self.snapshot = engine.get_reality_snapshot()
        self.printed = self.buf.getvalue() if self.buf is not None else None
        self.db_bytes = db.DB_PATH.read_bytes()
        self.audit_bytes = _audit_path().read_bytes()
        return self.output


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


def _matches(module: str, prefixes) -> bool:
    return any(module == p or module.startswith(p + ".") for p in prefixes)


# --------------------------------------------------------------------------
# What is printed
# --------------------------------------------------------------------------

def test_without_a_classifier_nothing_about_classification_is_printed_or_called():
    rc, out = _run("Sara works at Acme", ScriptedProvider([_rel()]))

    assert rc == 0
    assert "CLASSIFICATION" not in out and "[6]" not in out


def test_the_side_branch_is_printed_once_after_the_reality_model_and_says_what_it_is():
    classifier = ScriptedClassifier([_proposal()])

    rc, out = _run("Sara works at Acme", ScriptedProvider([_rel()]), classifier)

    assert rc == 0
    assert out.count("[6] CLASSIFICATION") == 1
    assert SECTION in out
    assert out.index("REALITY MODEL") < out.index(SECTION)
    section = _section(out)
    assert "provider: ScriptedClassifier" in section
    assert "provider calls: 1" in section
    assert "proposals accepted: 1" in section
    assert "proposals dropped: 0" in section
    assert re.search(r"^\s*proposal 1: Fact \| Sara works_at Acme \| confidence 0\.90 \| explicit$", section, re.M)


def test_a_proposal_without_subject_or_object_is_still_shown_with_what_it_has():
    # Commitment, not Goal: the existing semantic rules require an object for Goal and Preference.
    proposal = _proposal(semantic_type="Commitment", predicate="finish", candidate_subject_descriptor=_OMIT,
                         object_text=_OMIT)

    _, out = _run("finish soon", ScriptedProvider([]), ScriptedClassifier([proposal]))

    assert re.search(r"^\s*proposal 1: Commitment \| \? finish \| confidence 0\.90 \| explicit$", out, re.M)


def test_proposals_never_appear_in_the_reality_model_summary():
    proposal = _proposal(semantic_type="Belief", predicate="believes", object_text="in luck")

    _, out = _run("Sara works at Acme", ScriptedProvider([_rel()]), ScriptedClassifier([proposal]))

    reality_part = out[out.index("REALITY MODEL"):out.index("[6] CLASSIFICATION")]
    assert "Belief" not in reality_part and "believes" not in reality_part
    assert "believes" in _section(out)


def test_good_proposals_and_audited_drops_are_both_displayed_with_their_reason_codes():
    script = [_proposal(), "junk", _proposal("999")]

    _, out = _run("Sara works at Acme", ScriptedProvider([_rel()]), ScriptedClassifier(script))

    section = _section(out)
    assert "proposals accepted: 1" in section and "proposals dropped: 2" in section
    assert re.search(r"^\s*drop NOT_A_DICTIONARY: ", section, re.M)
    assert re.search(r"^\s*drop PROVENANCE_MISMATCH: ", section, re.M)


def test_persian_text_is_displayed_intact_and_reaches_the_classifier_verbatim():
    proposal = _proposal(candidate_subject_descriptor={"label": "سارا", "attributes": []}, object_text="شرکت آکمه")
    classifier = ScriptedClassifier([proposal])

    rc, out = _run(PERSIAN, ScriptedProvider([_rel(subject_text="سارا", object_text="آکمه")]), classifier)

    assert rc == 0
    assert classifier.calls[0].raw_content == PERSIAN
    assert "سارا works_at شرکت آکمه" in _section(out)
    assert "\\u" not in _section(out).replace("raw classification output", "")


def test_verbose_adds_the_raw_classification_output_and_the_default_does_not():
    claims = [_rel()]

    _, quiet = _run("Sara works at Acme", ScriptedProvider(claims), ScriptedClassifier([_proposal()]))
    _, loud = _run("Sara works at Acme", ScriptedProvider(claims), ScriptedClassifier([_proposal()]), verbose=True)

    assert "raw classification output" not in quiet
    assert re.search(r"^\s*raw classification output: .*works_at", _section(loud), re.M)


def test_verbose_displays_classification_drop_details_and_quiet_omits_them():
    _, quiet = _run("win", ScriptedProvider([]), ScriptedClassifier([_proposal("1", semantic_type="Goal", object_text=_OMIT)]))
    _, loud = _run("win", ScriptedProvider([]), ScriptedClassifier([_proposal("2", semantic_type="Goal", object_text=_OMIT)]), verbose=True)

    assert "drop SEMANTIC_RULE_VIOLATION: SemanticRejection" in _section(quiet)
    assert "detail rule.object_required" not in _section(quiet)
    assert "detail rule.object_required @ object_text:" in _section(loud)


# --------------------------------------------------------------------------
# The classifier is called on the persisted Observation, after Reality
# --------------------------------------------------------------------------

def test_the_classifier_receives_the_persisted_observation_through_the_adapter():
    classifier = ScriptedClassifier([], [])

    _run("first sentence", ScriptedProvider([]), classifier)
    _run("second sentence", ScriptedProvider([]), classifier)

    first, second = classifier.calls
    assert (first.observation_id, first.raw_content) == ("1", "first sentence")
    assert (second.observation_id, second.raw_content) == ("2", "second sentence")


def test_the_classifier_is_called_only_after_the_reality_path_is_complete_and_printed():
    buf = io.StringIO()
    spy = _Spy(buf)

    cli.run_sentence("Sara works at Acme", provider=ScriptedProvider([_rel(), _attr()]), classifier=spy, out=buf)

    assert len(spy.calls) == 1
    assert "[5] AUDIT" in spy.printed and "REALITY MODEL" in spy.printed
    assert "[6]" not in spy.printed
    assert len(spy.snapshot.assertions) == 2 and len(spy.snapshot.relationships) == 1


def test_in_interactive_style_runs_without_a_summary_the_audit_stage_is_still_printed_first():
    buf = io.StringIO()
    spy = _Spy(buf)

    cli.run_sentence("Sara works at Acme", provider=ScriptedProvider([_rel()]), classifier=spy, out=buf,
                     summary=False)

    assert "[5] AUDIT" in spy.printed and "REALITY MODEL" not in spy.printed
    assert "[6] CLASSIFICATION" in buf.getvalue()


@pytest.mark.parametrize(
    "output",
    [[], [_proposal()], ["junk", 7, None], "prose", None],
    ids=["empty", "valid", "junk-fragments", "prose-root", "null"],
)
def test_the_classification_branch_writes_nothing_to_the_reality_database_or_the_audit_file(output):
    spy = _Spy(output=output)

    _run("Sara works at Acme", ScriptedProvider([_rel(), "junk"]), spy)

    assert db.DB_PATH.read_bytes() == spy.db_bytes
    assert _audit_path().read_bytes() == spy.audit_bytes
    assert count_drops(_audit_path()) == 1  # only the extraction drop: classification drops are not persisted


def test_a_sentence_that_never_became_an_observation_is_not_classified():
    classifier = ScriptedClassifier([])

    rc, out = _run("   ", ScriptedProvider([]), classifier)

    assert rc == 2
    assert classifier.calls == []
    assert "[6]" not in out


def test_a_failing_reality_path_does_not_stop_the_independent_classification_branch():
    classifier = ScriptedClassifier([_proposal()])
    provider = ScriptedProvider(ProviderTimeout("first"), ProviderTimeout("last"))

    rc, out = _run("Sara works at Acme", provider, classifier)

    assert rc == 2                                     # the Reality path decides the exit code
    assert len(classifier.calls) == 1
    assert "proposals accepted: 1" in _section(out)
    assert _reality_view()[0] == [(1, "Sara works at Acme")] and _reality_view()[1] == []


# --------------------------------------------------------------------------
# I-31: Reality is identical whatever the classifier does
# --------------------------------------------------------------------------

BEHAVIOURS = [
    pytest.param(lambda: ScriptedClassifier([_proposal()]), id="good-proposals"),
    pytest.param(lambda: ScriptedClassifier([]), id="no-proposals"),
    pytest.param(lambda: ScriptedClassifier("prose"), id="prose"),
    pytest.param(lambda: ScriptedClassifier(["junk", 7, {"x": 1}]), id="junk"),
    pytest.param(lambda: ScriptedClassifier(None), id="null-output"),
    pytest.param(lambda: ScriptedClassifier(ProviderTimeout("slow")), id="timeout"),
    pytest.param(lambda: ScriptedClassifier(ProviderUnavailable("down")), id="unavailable"),
    pytest.param(lambda: ScriptedClassifier(ProviderInvalidResponse("bad")), id="invalid-response"),
    pytest.param(lambda: ScriptedClassifier(RuntimeError("bug in the classifier")), id="unexpected-exception"),
]


@pytest.mark.parametrize("make_classifier", BEHAVIOURS)
def test_reality_audit_and_exit_code_are_identical_with_or_without_the_classification_branch(make_classifier):
    claims = [_rel(), _attr(), "junk", _rel(assertion_type="banana")]

    rc_without, _ = _run("Sara works at Acme and is happy", ScriptedProvider(claims))
    reality_without, audit_without = _reality_view(), _audit_view()
    _reset()

    rc_with, out = _run("Sara works at Acme and is happy", ScriptedProvider(claims), make_classifier())

    assert rc_with == rc_without == 0
    assert _reality_view() == reality_without
    assert _audit_view() == audit_without
    assert "[6] CLASSIFICATION" in out


@pytest.mark.parametrize(
    "failure, name",
    [
        (ProviderTimeout("slow"), "ProviderTimeout"),
        (ProviderUnavailable("down"), "ProviderUnavailable"),
        (ProviderInvalidResponse("bad"), "ProviderInvalidResponse"),
        (RuntimeError("bug in the classifier"), "ClassificationInternalError"),
    ],
    ids=["timeout", "unavailable", "invalid-response", "unexpected-exception"],
)
def test_a_classification_failure_is_shown_as_isolated_and_never_changes_the_exit_code(failure, name):
    classifier = ScriptedClassifier(failure, failure)

    rc, out = _run("Sara works at Acme", ScriptedProvider([_rel()]), classifier)

    assert rc == 0
    assert len(classifier.calls) == 1  # no retry inside the branch
    section = _section(out)
    assert f"FAILED (isolated): {name}" in section
    assert "proposals accepted" not in section
    assert out.index("REALITY MODEL") < out.index("[6] CLASSIFICATION")  # Reality was shown in full first
    assert "Sara -[works_at]-> Acme" in out


def test_a_failure_message_carries_no_provider_internals():
    classifier = ScriptedClassifier(RuntimeError("SECRET prompt text and C:\\private\\path"))

    _, out = _run("Sara works at Acme", ScriptedProvider([_rel()]), classifier)

    assert "SECRET" not in out and "C:\\private" not in out  # the pipeline reports the exception TYPE only


# --------------------------------------------------------------------------
# Wiring through main(): flags and real providers over the stub server
# --------------------------------------------------------------------------

def _good_extraction(server):
    server.add_json(chat_completion(json.dumps({"claims": [_rel()]})))


def _good_classification(server, observation_id="1", engine_name="m"):
    proposal = _proposal(observation_id, derivation_metadata={"derivation_type": "explicit", "engine": engine_name})
    server.add_json(chat_completion(json.dumps({"proposals": [proposal]})))


def test_classify_runs_the_real_classification_provider_after_the_real_extraction_provider():
    with StubLLMServer() as server:
        _good_extraction(server)
        _good_classification(server)

        rc, out = _main(["Sara works at Acme", "--model", "m", "--llm-url", server.base_url, "--classify"])

        assert len(server.requests) == 2
        extraction, classification = (r.json() for r in server.requests)
        assert extraction["response_format"]["json_schema"]["schema"]["required"] == ["claims"]
        schema = classification["response_format"]["json_schema"]["schema"]
        assert schema["required"] == ["proposals"]
        item = schema["properties"]["proposals"]["items"]
        assert item["properties"]["source_observation_id"]["enum"] == ["1"]   # the persisted Observation's id
        assert item["properties"]["derivation_metadata"]["properties"]["engine"]["enum"] == ["m"]
        assert classification["messages"][1]["content"] == "Sara works at Acme"
    assert rc == 0
    assert "Sara -[works_at]-> Acme" in out
    section = _section(out)
    assert "provider: OpenAICompatibleClassificationProvider" in section
    assert "proposals accepted: 1" in section
    assert len(engine.get_reality_snapshot().relationships) == 1


def test_without_classify_exactly_one_model_call_is_made_per_sentence():
    with StubLLMServer() as server:
        _good_extraction(server)

        rc, out = _main(["Sara works at Acme", "--model", "m", "--llm-url", server.base_url])

        assert len(server.requests) == 1
    assert rc == 0
    assert "CLASSIFICATION" not in out


def test_a_transient_classification_error_is_not_retried_and_does_not_fail_the_run():
    with StubLLMServer() as server:
        _good_extraction(server)
        server.add_raw("busy", status=503, content_type="text/plain")

        rc, out = _main(["Sara works at Acme", "--model", "m", "--llm-url", server.base_url, "--classify"])

        assert len(server.requests) == 2
    assert rc == 0
    assert "FAILED (isolated): ProviderUnavailable" in _section(out)
    assert len(engine.get_reality_snapshot().relationships) == 1


def test_a_wrong_provenance_answer_from_the_real_provider_is_dropped_by_the_real_firewall():
    with StubLLMServer() as server:
        _good_extraction(server)
        _good_classification(server, observation_id="999")

        rc, out = _main(["Sara works at Acme", "--model", "m", "--llm-url", server.base_url, "--classify",
                         "--no-structured-output"])

    assert rc == 0
    section = _section(out)
    assert "proposals accepted: 0" in section and "proposals dropped: 1" in section
    assert "drop PROVENANCE_MISMATCH" in section


@pytest.mark.parametrize(
    "argv",
    [["--classify"], ["--classify", "--claims", "claims.json"]],
    ids=["alone", "with-claims-replay"],
)
def test_classify_without_a_model_is_an_error_before_any_side_effect(tmp_path, argv):
    (tmp_path / "claims.json").write_text(json.dumps([[_rel()]]), encoding="utf-8")
    argv = [a if a != "claims.json" else str(tmp_path / "claims.json") for a in argv]

    rc, out = _main(["Sara works at Acme", *argv])

    assert rc == 2
    assert "--classify" in out and "--model" in out
    assert engine.get_reality_snapshot().observations == ()
    assert not _audit_path().exists()


class _RecordingExtraction:
    instances: list["_RecordingExtraction"] = []

    def __init__(self, **kwargs):
        self.kwargs = kwargs
        type(self).instances.append(self)

    def extract(self, observation):
        return []


class _RecordingClassification:
    instances: list["_RecordingClassification"] = []

    def __init__(self, **kwargs):
        self.kwargs = kwargs
        type(self).instances.append(self)

    def classify(self, observation):
        return []


@pytest.fixture
def recording_providers(monkeypatch):
    _RecordingExtraction.instances, _RecordingClassification.instances = [], []
    monkeypatch.setattr(cli, "OpenAICompatibleProvider", _RecordingExtraction)
    monkeypatch.setattr(cli, "OpenAICompatibleClassificationProvider", _RecordingClassification)
    return _RecordingExtraction, _RecordingClassification


def test_the_classifier_reuses_the_server_settings_of_the_extraction_provider(recording_providers):
    extraction, classification = recording_providers

    _main(["Sara works at Acme", "--model", "m", "--llm-url", "http://example.invalid:9/v1",
           "--timeout", "12.5", "--no-structured-output", "--classify"])

    assert [i.kwargs for i in classification.instances] == [i.kwargs for i in extraction.instances]
    assert classification.instances[0].kwargs == {
        "base_url": "http://example.invalid:9/v1", "model": "m", "timeout": 12.5, "structured_output": False,
    }


def test_the_defaults_apply_to_both_providers_and_one_of_each_is_built_per_session(recording_providers):
    extraction, classification = recording_providers

    _main(["--interactive", "--model", "m", "--classify"], stdin="one\ntwo\nthree\n")

    assert len(extraction.instances) == 1 and len(classification.instances) == 1
    assert classification.instances[0].kwargs == {
        "base_url": "http://127.0.0.1:1234/v1", "model": "m", "timeout": 600.0, "structured_output": True,
    }


def test_no_classification_provider_is_built_unless_classify_is_given(recording_providers):
    _, classification = recording_providers

    _main(["Sara works at Acme", "--model", "m"])

    assert classification.instances == []


def test_interactive_mode_runs_the_side_branch_after_every_sentence():
    with StubLLMServer() as server:
        _good_extraction(server)
        _good_classification(server, "1")
        _good_extraction(server)
        _good_classification(server, "2")

        rc, out = _main(["--interactive", "--model", "m", "--llm-url", server.base_url, "--classify"],
                        stdin="Sara works at Acme\nSara works at Acme again\n:quit\n")

        kinds = ["claims" if "claims" in r.json()["response_format"]["json_schema"]["schema"]["properties"]
                 else "proposals" for r in server.requests]
    assert rc == 0
    assert kinds == ["claims", "proposals", "claims", "proposals"]  # strictly alternating: Reality first, always
    assert out.count("[6] CLASSIFICATION") == 2
    assert out.count("REALITY MODEL") == 1  # the proposals never make the final summary any bigger


def test_interactive_mode_survives_a_classification_failure_and_keeps_going():
    with StubLLMServer() as server:
        _good_extraction(server)
        server.add_raw("busy", status=503, content_type="text/plain")
        _good_extraction(server)
        _good_classification(server, "2")

        rc, out = _main(["--interactive", "--model", "m", "--llm-url", server.base_url, "--classify"],
                        stdin="first\nsecond\n")

    assert rc == 0
    assert "FAILED (isolated): ProviderUnavailable" in out
    assert "proposals accepted: 1" in out
    assert len(engine.get_reality_snapshot().observations) == 2


# --------------------------------------------------------------------------
# Boundaries
# --------------------------------------------------------------------------

def test_the_cli_reaches_classification_only_through_its_public_entry_points():
    imported = _imported_modules(CLI_SOURCE)

    assert "reality.providers.classification" in imported
    allowed = {"reality.classification.adapters", "reality.classification.pipeline",
               "reality.classification.exceptions"}
    used = {m for m in imported if _matches(m, ("reality.classification",))}
    assert used and used <= allowed  # the firewall and its rules are never re-implemented here
    http_modules = ("urllib", "http", "socket", "ssl", "requests", "httpx", "aiohttp", "sqlite3")
    assert {m for m in imported if _matches(m, http_modules)} == set()
    assert not {m for m in imported if _matches(m, ("reality.repository",))}


def test_the_orchestrator_is_untouched_by_the_side_branch():
    parameters = list(inspect.signature(orchestrator.ingest_observation).parameters)

    assert parameters == ["observation", "provider", "audit_sink", "max_attempts"]
    assert not {m for m in _imported_modules(REALITY_DIR / "orchestrator.py")
                if _matches(m, ("reality.classification", "reality.providers"))}


def test_run_sentence_takes_the_classifier_as_an_optional_keyword_only_argument():
    parameter = inspect.signature(cli.run_sentence).parameters["classifier"]

    assert parameter.default is None
    assert parameter.kind is inspect.Parameter.KEYWORD_ONLY
