"""
T2.2: the command line runs a real model provider.

The CLI stays a composition root: it reads flags, builds ONE provider, and
hands it to the same run_sentence / interactive loop as before. These tests
check the wiring (flags -> provider construction -> pipeline) against the stub
LLM server; the provider's own behaviour is covered in tests/providers/.

Rules pinned here:
  * a real model is chosen only by an explicit --model (no silent default model);
  * --claims (replay) and --model (real model) are mutually exclusive;
  * --llm-url, --timeout and --no-structured-output mean nothing without
    --model, so they are an error rather than silently ignored;
  * every configuration error exits 2 BEFORE any side effect (no database, no
    audit file, no network call);
  * the CLI holds no HTTP of its own.

Lives in tests/e2e/ for the isolated-database fixture.
"""

import ast
import io
import json
from pathlib import Path

import pytest

from reality import cli, db, engine
from tests.support.stub_llm_server import StubLLMServer, chat_completion

REALITY_DIR = Path(__file__).resolve().parents[2] / "reality"
CLI_SOURCE = REALITY_DIR / "cli.py"

PERSIAN = "سارا در شرکت آکمه کار می‌کند"  # contains a zero-width non-joiner

REL = {
    "assertion_type": "relationship",
    "subject_text": "Sara", "subject_type": "Person",
    "predicate": "works_at",
    "object_text": "Acme", "object_type": "Company",
}
ATTR = {
    "assertion_type": "attribute",
    "subject_text": "Sara", "subject_type": "Person",
    "predicate": "mood", "object_text": "happy",
}


def _audit_path() -> Path:
    return db.DB_PATH.with_name("audit.db")


def _main(argv, stdin=""):
    buf = io.StringIO()
    rc = cli.main(argv, stdin=io.StringIO(stdin), stdout=buf)
    return rc, buf.getvalue()


def _answer(server, claims):
    server.add_json(chat_completion(json.dumps({"claims": claims})))
    return server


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


class _RecordingProvider:
    """Stands in for OpenAICompatibleProvider to capture how the CLI builds it."""

    instances: list["_RecordingProvider"] = []

    def __init__(self, **kwargs):
        self.kwargs = kwargs
        type(self).instances.append(self)

    def extract(self, observation):
        return []


@pytest.fixture
def recording_provider(monkeypatch):
    _RecordingProvider.instances = []
    monkeypatch.setattr(cli, "OpenAICompatibleProvider", _RecordingProvider)
    return _RecordingProvider


# --------------------------------------------------------------------------
# Running a real model through the CLI
# --------------------------------------------------------------------------

def test_a_sentence_runs_through_the_real_provider_over_http():
    with StubLLMServer() as server:
        _answer(server, [REL])

        rc, out = _main(["Sara works at Acme", "--model", "qwen-test", "--llm-url", server.base_url])

        assert len(server.requests) == 1
        body = server.requests[0].json()
        assert body["model"] == "qwen-test"
        assert body["messages"][1]["content"] == "Sara works at Acme"
        assert "response_format" in body  # structured output is on by default
    assert rc == 0
    assert "provider: OpenAICompatibleProvider" in out
    assert "Sara -[works_at]-> Acme" in out
    assert len(engine.get_reality_snapshot().relationships) == 1


def test_no_structured_output_removes_response_format_from_the_request():
    with StubLLMServer() as server:
        _answer(server, [REL])

        rc, _ = _main(["Sara works at Acme", "--model", "m", "--llm-url", server.base_url,
                       "--no-structured-output"])

        assert "response_format" not in server.requests[0].json()
    assert rc == 0


def test_the_timeout_flag_reaches_the_provider_and_a_slow_server_exits_2():
    with StubLLMServer() as server:
        server.add_json(chat_completion('{"claims": []}'), delay=1.5)
        server.add_json(chat_completion('{"claims": []}'), delay=1.5)

        rc, out = _main(["Sara works at Acme", "--model", "m", "--llm-url", server.base_url,
                         "--timeout", "0.2"])

        assert len(server.requests) == 2  # the orchestrator's two attempts
    assert rc == 2
    assert "ProviderTimeout" in out
    assert len(engine.get_reality_snapshot().observations) == 1


def test_interactive_mode_uses_the_same_real_provider_for_every_line():
    with StubLLMServer() as server:
        _answer(server, [REL])
        _answer(server, [ATTR])

        rc, out = _main(["--interactive", "--model", "m", "--llm-url", server.base_url],
                        stdin="Sara works at Acme\nSara is happy\n:quit\n")

        assert len(server.requests) == 2
    assert rc == 0
    snapshot = engine.get_reality_snapshot()
    assert [(e.name, e.entity_type) for e in snapshot.entities] == [("Sara", "Person"), ("Acme", "Company")]
    assert snapshot.entities[0].attributes == {"mood": "happy"}


# --------------------------------------------------------------------------
# How the provider is built (composition root)
# --------------------------------------------------------------------------

def test_the_defaults_are_the_local_lm_studio_endpoint_structured_output_and_a_long_timeout(recording_provider):
    rc, _ = _main(["Sara works at Acme", "--model", "qwen3-30b-a3b-thinking-2507"])

    assert rc == 0
    assert [i.kwargs for i in recording_provider.instances] == [{
        "base_url": "http://127.0.0.1:1234/v1",
        "model": "qwen3-30b-a3b-thinking-2507",
        "timeout": 600.0,
        "structured_output": True,
    }]


def test_every_flag_is_passed_to_the_provider(recording_provider):
    _main(["Sara works at Acme", "--model", "m", "--llm-url", "http://example.invalid:9/v1",
           "--timeout", "12.5", "--no-structured-output"])

    assert [i.kwargs for i in recording_provider.instances] == [{
        "base_url": "http://example.invalid:9/v1",
        "model": "m",
        "timeout": 12.5,
        "structured_output": False,
    }]


def test_one_provider_is_built_per_session_not_per_sentence(recording_provider):
    _main(["--interactive", "--model", "m"], stdin="one\ntwo\nthree\n")

    assert len(recording_provider.instances) == 1


# --------------------------------------------------------------------------
# Configuration errors: exit 2 before any side effect
# --------------------------------------------------------------------------

def _assert_no_side_effects():
    assert engine.get_reality_snapshot().observations == ()
    assert not _audit_path().exists()


def test_claims_and_model_cannot_be_combined(tmp_path):
    claims = tmp_path / "claims.json"
    claims.write_text(json.dumps([[REL]]), encoding="utf-8")

    rc, out = _main(["Sara works at Acme", "--claims", str(claims), "--model", "m"])

    assert rc == 2
    assert "--claims" in out and "--model" in out
    _assert_no_side_effects()


@pytest.mark.parametrize(
    "extra",
    [["--llm-url", "http://127.0.0.1:1234/v1"], ["--timeout", "5"], ["--no-structured-output"]],
    ids=["llm-url", "timeout", "no-structured-output"],
)
def test_provider_options_without_a_model_are_an_error_and_never_silently_ignored(extra):
    rc, out = _main(["Sara works at Acme", *extra])

    assert rc == 2
    assert "--model" in out
    _assert_no_side_effects()


def test_without_a_provider_the_message_now_points_at_both_ways_to_get_one():
    rc, out = _main(["Sara works at Acme"])

    assert rc == 2
    assert "no provider" in out
    assert "--model" in out and "--claims" in out
    _assert_no_side_effects()


@pytest.mark.parametrize(
    "argv",
    [["--model", "  "], ["--model", "m", "--timeout", "0"], ["--model", "m", "--timeout", "-3"],
     ["--model", "m", "--llm-url", "  "]],
    ids=["blank-model", "zero-timeout", "negative-timeout", "blank-url"],
)
def test_an_invalid_provider_configuration_exits_2_cleanly_and_touches_nothing(argv):
    rc, out = _main(["Sara works at Acme", *argv])

    assert rc == 2
    assert out.startswith("FAILED:")
    _assert_no_side_effects()


def test_a_configuration_error_makes_no_network_call():
    with StubLLMServer() as server:
        rc, _ = _main(["Sara works at Acme", "--model", "m", "--llm-url", server.base_url,
                       "--timeout", "0"])

        assert server.requests == []
    assert rc == 2


# --------------------------------------------------------------------------
# The cosmetic bug from T1.2: repr() escaped the zero-width non-joiner
# --------------------------------------------------------------------------

def test_the_verbose_trace_line_prints_persian_text_with_its_zwnj_intact():
    from tests.support.fake_provider import ScriptedProvider

    claim = dict(REL, subject_text="سارا", object_text="آکمه")
    buf = io.StringIO()

    cli.run_sentence(PERSIAN, provider=ScriptedProvider([claim]), out=buf, verbose=True)

    trace = next(line for line in buf.getvalue().splitlines() if line.lstrip().startswith("trace:"))
    assert PERSIAN in trace
    assert "\\u200c" not in trace
    assert '"' + PERSIAN + '"' in trace  # still quoted, now without repr()


# --------------------------------------------------------------------------
# Boundaries
# --------------------------------------------------------------------------

def test_the_cli_is_the_composition_root_for_the_provider_and_holds_no_http():
    imported = _imported_modules(CLI_SOURCE)

    assert "reality.providers.openai_compatible" in imported
    http_modules = ("urllib", "http", "socket", "ssl", "requests", "httpx", "aiohttp")
    offenders = {m for m in imported if any(m == h or m.startswith(h + ".") for h in http_modules)}
    assert offenders == set()


def test_api_key_flag_requires_model_and_reaches_the_provider(recording_provider):
    rc_bad, out_bad = _main(["Sara works at Acme", "--api-key", "sk-123"])
    assert rc_bad == 2
    assert "--api-key" in out_bad and "--model" in out_bad

    rc_ok, _ = _main(["Sara works at Acme", "--model", "m", "--api-key", "sk-123"])
    assert rc_ok == 0
    assert recording_provider.instances[0].kwargs["api_key"] == "sk-123"
