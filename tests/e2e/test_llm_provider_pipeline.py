"""
T2.1: the OpenAI-compatible provider inside the REAL pipeline.

cli.run_sentence already accepts any Provider, so the composition can be proven
before the CLI gains its flags (T2.2): real provider over real HTTP (a stub
server), real orchestrator, real extraction firewall, real Engine, real
SQLite, real persistent audit. Only the model is replaced.

Lives in tests/e2e/ for the isolated-database fixture.
"""

import io
import json
import re
import socket
from pathlib import Path

from reality import cli, db, engine
from reality.audit_diagnostics import count_drops
from reality.providers.openai_compatible import OpenAICompatibleProvider
from tests.support.stub_llm_server import StubLLMServer, chat_completion

PERSIAN = "سارا در شرکت آکمه کار می‌کند"

REL = {
    "assertion_type": "relationship",
    "subject_text": "Sara", "subject_type": "Person",
    "predicate": "works_at",
    "object_text": "Acme", "object_type": "Company",
}


def _audit_path() -> Path:
    return db.DB_PATH.with_name("audit.db")


def _run(server, text="Sara works at Acme", **provider_options):
    options = {"base_url": server.base_url, "model": "qwen-test", "timeout": 5.0}
    options.update(provider_options)
    buf = io.StringIO()
    rc = cli.run_sentence(text, provider=OpenAICompatibleProvider(**options), out=buf)
    return rc, buf.getvalue()


def _answer(server, content, **kwargs):
    server.add_json(chat_completion(content, **kwargs))
    return server


def test_a_model_answer_flows_through_every_stage_into_reality():
    with StubLLMServer() as server:
        _answer(server, json.dumps({"claims": [REL]}))

        rc, out = _run(server)

        assert len(server.requests) == 1
    assert rc == 0
    assert "provider: OpenAICompatibleProvider" in out
    assert "claims accepted: 1" in out
    assert "Sara -[works_at]-> Acme" in out
    snapshot = engine.get_reality_snapshot()
    assert [(e.name, e.entity_type) for e in snapshot.entities] == [("Sara", "Person"), ("Acme", "Company")]
    assert snapshot.assertions[0].observation_id == snapshot.observations[0].id


def test_a_thinking_model_answer_with_an_inline_reasoning_prefix_is_accepted():
    content = 'The user says Sara works at Acme. Both are named.</think>\n' + json.dumps({"claims": [REL]})
    with StubLLMServer() as server:
        _answer(server, content)

        rc, out = _run(server)

    assert rc == 0
    assert "Sara -[works_at]-> Acme" in out


def test_persian_text_goes_out_and_comes_back_intact_through_the_whole_pipeline():
    claim = dict(REL, subject_text="سارا", object_text="آکمه")
    with StubLLMServer() as server:
        _answer(server, json.dumps({"claims": [claim]}, ensure_ascii=False))

        rc, out = _run(server, PERSIAN)

        assert server.requests[0].json()["messages"][1]["content"] == PERSIAN
    assert rc == 0
    assert "سارا (Person)" in out
    assert engine.get_reality_snapshot().observations[0].raw_text == PERSIAN


def test_prose_instead_of_json_is_audited_as_malformed_and_exits_2():
    with StubLLMServer() as server:
        _answer(server, "Sure! Sara works at Acme.")

        rc, out = _run(server)

    assert rc == 2
    assert "ExtractionMalformedOutput" in out
    assert "persisted drops: 1" in out
    assert count_drops(_audit_path()) == 1
    assert len(engine.get_reality_snapshot().observations) == 1  # intake came first


def test_a_claim_the_model_got_wrong_is_dropped_by_validation_and_never_reaches_the_engine():
    bad = dict(REL, assertion_type="friendship")
    with StubLLMServer() as server:
        _answer(server, json.dumps({"claims": [bad]}))

        rc, out = _run(server)

    assert rc == 0
    assert "claims accepted: 0" in out
    assert "validation drops: 1" in out
    assert engine.get_reality_snapshot().entities == ()


def test_a_transient_server_error_is_retried_by_the_orchestrator_not_by_the_provider():
    with StubLLMServer() as server:
        server.add_raw("busy", status=503, content_type="text/plain")
        _answer(server, json.dumps({"claims": [REL]}))

        rc, out = _run(server)

        assert len(server.requests) == 2
    assert rc == 0
    assert "provider calls: 2" in out
    assert len(engine.get_reality_snapshot().observations) == 1  # one intake, two attempts


def test_a_server_that_keeps_failing_ends_with_a_declared_failure_after_two_attempts():
    with StubLLMServer() as server:
        server.add_raw("busy", status=503, content_type="text/plain")
        server.add_raw("busy", status=503, content_type="text/plain")

        rc, out = _run(server)

        assert len(server.requests) == 2
    assert rc == 2
    assert "ProviderUnavailable" in out and "HTTP 503" in out
    assert re.search(r"\[3\] ENGINE\s+not reached", out)
    assert len(engine.get_reality_snapshot().observations) == 1


def test_an_answer_with_no_content_is_terminal_and_not_retried():
    with StubLLMServer() as server:
        _answer(server, "", finish_reason="length", reasoning_content="long reasoning")

        rc, out = _run(server)

        assert len(server.requests) == 1  # ProviderInvalidResponse is not retryable
    assert rc == 2
    assert "ProviderInvalidResponse" in out
    assert "finish_reason=length" in out


def test_an_unreachable_server_is_reported_not_crashed_on():
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        port = s.getsockname()[1]
    buf = io.StringIO()
    provider = OpenAICompatibleProvider(base_url=f"http://127.0.0.1:{port}/v1", model="m", timeout=5.0)

    rc = cli.run_sentence("Sara works at Acme", provider=provider, out=buf)

    out = buf.getvalue()
    assert rc == 2
    assert "ProviderUnavailable" in out
    assert "provider calls: 2" in out


def test_verbose_shows_the_raw_value_the_provider_returned_and_never_the_request():
    with StubLLMServer() as server:
        _answer(server, 'thinking...</think>{"claims": []}')
        buf = io.StringIO()
        provider = OpenAICompatibleProvider(base_url=server.base_url, model="qwen-test", timeout=5.0)

        cli.run_sentence("Sara works at Acme", provider=provider, out=buf, verbose=True)

    out = buf.getvalue()
    assert "raw provider output" in out
    assert "thinking..." not in out  # reasoning is not part of the provider's output value
    assert "qwen-test" not in out    # nothing about the request or the endpoint is printed
