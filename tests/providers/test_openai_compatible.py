"""
T2.1: the OpenAI-compatible extraction provider (LM Studio, and anything that
speaks POST /v1/chat/completions).

The provider is a pure adapter. It turns one Observation into one HTTP request
and the HTTP answer into ONE raw output value, or into one declared failure
from reality.provider_errors. It never validates, repairs or interprets the
content of the model's answer (RFC-004 section 13): that is the firewall's job.

Every test talks to a real in-process HTTP server (tests/support/
stub_llm_server.py), so the request that goes over the wire is what is checked.
No test needs a model and none touches Reality or the audit store.

Decisions pinned here, each one revisitable after the real-model probe:
  * no sampling or length parameters are sent (the model's own preset governs),
  * reasoning is read ONLY from an inline "...</think>" prefix of `content`;
    `reasoning_content` is never read,
  * an answer with no content is a ProviderInvalidResponse, never an empty list.
"""

import ast
import json
import socket
from pathlib import Path

import pytest

from reality.extraction.contracts import NormalizedClaim
from reality.extraction.provider import Provider
from reality.provider_errors import (
    ProviderInvalidResponse,
    ProviderTimeout,
    ProviderUnavailable,
)
from reality.providers.openai_compatible import OpenAICompatibleProvider
from reality.schemas import Observation
from reality.vocabulary import SUPPORTED_ASSERTION_TYPES, TYPE_FIELD_RULES
from tests.support.stub_llm_server import StubLLMServer, chat_completion

REALITY_DIR = Path(__file__).resolve().parents[2] / "reality"
PROVIDERS_DIR = REALITY_DIR / "providers"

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


def _obs(text="Sara works at Acme"):
    return Observation(raw_text=text)


def _provider(server, **overrides):
    options = {"base_url": server.base_url, "model": "qwen-test", "timeout": 5.0}
    options.update(overrides)
    return OpenAICompatibleProvider(**options)


def _answer(server, content, *, delay=0.0, **kwargs):
    server.add_json(chat_completion(content, **kwargs), delay=delay)
    return server


def _closed_port_url() -> str:
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        port = s.getsockname()[1]
    return f"http://127.0.0.1:{port}/v1"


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
# The contract it implements
# --------------------------------------------------------------------------

def test_the_provider_satisfies_the_extraction_provider_protocol():
    provider = OpenAICompatibleProvider(base_url="http://127.0.0.1:1/v1", model="m")

    assert isinstance(provider, Provider)


@pytest.mark.parametrize(
    "overrides",
    [{"base_url": ""}, {"base_url": "   "}, {"model": ""}, {"model": " "}, {"timeout": 0}, {"timeout": -1}],
    ids=["empty-url", "blank-url", "empty-model", "blank-model", "zero-timeout", "negative-timeout"],
)
def test_a_misconfigured_provider_is_refused_at_construction(overrides):
    options = {"base_url": "http://127.0.0.1:1/v1", "model": "m", "timeout": 5.0}
    options.update(overrides)

    with pytest.raises(ValueError):
        OpenAICompatibleProvider(**options)


# --------------------------------------------------------------------------
# The request that goes over the wire
# --------------------------------------------------------------------------

def test_one_extract_sends_exactly_one_post_to_chat_completions():
    with StubLLMServer() as server:
        _answer(server, '{"claims": []}')

        _provider(server).extract(_obs())

        assert len(server.requests) == 1
        request = server.requests[0]
        assert request.method == "POST"
        assert request.path == "/v1/chat/completions"
        assert request.headers["content-type"].startswith("application/json")


def test_a_trailing_slash_on_the_base_url_changes_nothing():
    with StubLLMServer() as server:
        _answer(server, '{"claims": []}')

        _provider(server, base_url=server.base_url + "/").extract(_obs())

        assert server.requests[0].path == "/v1/chat/completions"


def test_the_body_names_the_model_and_asks_for_a_single_non_streamed_answer():
    with StubLLMServer() as server:
        _answer(server, '{"claims": []}')

        _provider(server, model="qwen3-30b-a3b-thinking-2507").extract(_obs())

        body = server.requests[0].json()
        assert body["model"] == "qwen3-30b-a3b-thinking-2507"
        assert body["stream"] is False


def test_the_observation_text_reaches_the_model_verbatim_as_the_only_user_message():
    with StubLLMServer() as server:
        _answer(server, '{"claims": []}')

        _provider(server).extract(_obs(PERSIAN))

        messages = server.requests[0].json()["messages"]
        assert [m["role"] for m in messages] == ["system", "user"]
        assert messages[1]["content"] == PERSIAN  # ZWNJ included, nothing added or trimmed


def test_the_system_prompt_states_the_closed_vocabulary_and_the_answer_shape():
    with StubLLMServer() as server:
        _answer(server, '{"claims": []}')

        _provider(server).extract(_obs())

        system = server.requests[0].json()["messages"][0]["content"]
        for assertion_type in SUPPORTED_ASSERTION_TYPES:
            assert assertion_type in system
        assert "claims" in system
        assert "JSON" in system


def test_no_sampling_or_length_parameter_is_sent():
    with StubLLMServer() as server:
        _answer(server, '{"claims": []}')

        _provider(server).extract(_obs())

        body = server.requests[0].json()
        for name in ("temperature", "top_p", "top_k", "min_p", "max_tokens", "max_completion_tokens", "seed"):
            assert name not in body, name


def test_a_second_extract_is_independent_of_the_first():
    with StubLLMServer() as server:
        _answer(server, '{"claims": []}')
        _answer(server, '{"claims": []}')
        provider = _provider(server)

        provider.extract(_obs("first sentence"))
        provider.extract(_obs("second sentence"))

        first, second = (r.json() for r in server.requests)
        assert [m["role"] for m in second["messages"]] == ["system", "user"]  # no history carried over
        assert second["messages"][1]["content"] == "second sentence"
        assert first["messages"][0] == second["messages"][0]


# --------------------------------------------------------------------------
# Structured output
# --------------------------------------------------------------------------

def _schema(server):
    fmt = server.requests[0].json()["response_format"]
    assert fmt["type"] == "json_schema"
    assert fmt["json_schema"]["strict"] is True
    return fmt["json_schema"]["schema"]


def test_structured_output_is_requested_by_default_with_an_object_root():
    with StubLLMServer() as server:
        _answer(server, '{"claims": []}')

        _provider(server).extract(_obs())

        schema = _schema(server)
        assert schema["type"] == "object"  # an object root is the portable one; the array lives inside
        assert schema["required"] == ["claims"]
        assert schema["additionalProperties"] is False
        assert schema["properties"]["claims"]["type"] == "array"


def _variants(server):
    """The per-assertion-type claim variants of the schema, keyed by assertion type."""
    item = _schema(server)["properties"]["claims"]["items"]
    assert set(item) == {"anyOf"}  # one variant per assertion type, nothing shared outside them
    by_type = {}
    for variant in item["anyOf"]:
        (kind,) = variant["properties"]["assertion_type"]["enum"]
        assert kind not in by_type, f"two variants for {kind}"
        by_type[kind] = variant
    return by_type


def test_the_schema_has_exactly_one_claim_variant_per_assertion_type_in_the_vocabulary():
    with StubLLMServer() as server:
        _answer(server, '{"claims": []}')

        _provider(server).extract(_obs())

        assert set(_variants(server)) == set(SUPPORTED_ASSERTION_TYPES)


def test_each_variant_requires_and_forbids_exactly_the_type_fields_the_vocabulary_says():
    with StubLLMServer() as server:
        _answer(server, '{"claims": []}')

        _provider(server).extract(_obs())

        for kind, variant in _variants(server).items():
            rule = TYPE_FIELD_RULES[kind]
            properties, required = set(variant["properties"]), set(variant["required"])
            assert rule.required <= required, kind          # required type fields cannot be omitted
            assert not (rule.forbidden & properties), kind  # forbidden ones cannot even be written
            assert {"assertion_type", "subject_text", "predicate", "object_text"} <= required, kind
            assert required <= properties, kind
            assert variant["type"] == "object" and variant["additionalProperties"] is False, kind


def test_a_relationship_must_name_its_object_type_and_an_attribute_cannot():
    # The failure seen with a real 7B model: a relationship without object_type is
    # dropped by validation. The schema now rules it out before the model can answer.
    with StubLLMServer() as server:
        _answer(server, '{"claims": []}')

        _provider(server).extract(_obs())

        variants = _variants(server)
        assert "object_type" in variants["relationship"]["required"]
        assert "subject_type" in variants["relationship"]["required"]
        assert "object_type" not in variants["attribute"]["properties"]
        assert "subject_type" in variants["attribute"]["required"]


def test_no_variant_asks_for_a_field_normalization_would_reject():
    with StubLLMServer() as server:
        _answer(server, '{"claims": []}')

        _provider(server).extract(_obs())

        for kind, variant in _variants(server).items():
            assert set(variant["properties"]) <= set(NormalizedClaim.model_fields), kind  # extra="forbid"


def test_structured_output_can_be_switched_off_and_the_prompt_still_asks_for_json():
    with StubLLMServer() as server:
        _answer(server, '{"claims": []}')

        _provider(server, structured_output=False).extract(_obs())

        body = server.requests[0].json()
        assert "response_format" not in body
        assert "JSON" in body["messages"][0]["content"]


# --------------------------------------------------------------------------
# The answer becomes ONE raw output value
# --------------------------------------------------------------------------

def test_the_claims_envelope_is_unwrapped_to_the_list_of_fragments():
    with StubLLMServer() as server:
        _answer(server, json.dumps({"claims": [REL, ATTR]}))

        value = _provider(server).extract(_obs())

    assert value == [REL, ATTR]


def test_a_bare_json_array_is_returned_as_it_is():
    with StubLLMServer() as server:
        _answer(server, json.dumps([REL]))

        value = _provider(server).extract(_obs())

    assert value == [REL]


def test_persian_claims_survive_the_round_trip_intact():
    claim = dict(REL, subject_text="سارا", object_text="آکمه")
    with StubLLMServer() as server:
        _answer(server, json.dumps({"claims": [claim]}, ensure_ascii=False))

        value = _provider(server).extract(_obs(PERSIAN))

    assert value == [claim]


@pytest.mark.parametrize(
    "content",
    [
        '<think>The sentence says {"a": 1} maybe.</think>{"claims": []}',
        'The sentence is short. I will answer.</think>\n\n{"claims": []}',   # Qwen3 thinking: no opening tag
        '<think>one</think>\n<think>two</think>\n{"claims": []}',
    ],
    ids=["with-opening-tag", "closing-tag-only", "two-blocks"],
)
def test_an_inline_reasoning_prefix_is_removed_and_only_the_answer_is_returned(content):
    with StubLLMServer() as server:
        _answer(server, content)

        value = _provider(server).extract(_obs())

    assert value == []


def test_reasoning_that_is_not_closed_is_not_guessed_at_and_comes_back_as_text():
    content = '<think>still thinking {"claims": []}'
    with StubLLMServer() as server:
        _answer(server, content)

        value = _provider(server).extract(_obs())

    assert value == content  # nothing to strip safely: the firewall will audit it as malformed


@pytest.mark.parametrize(
    "content",
    [
        "Sara works at Acme.",
        "{not json",
        '```json\n{"claims": []}\n```',      # a fenced answer is NOT repaired
        '{"claims": []} and then some prose',
        '{"claims": [}',
    ],
    ids=["prose", "broken-json", "code-fence", "trailing-prose", "truncated"],
)
def test_content_that_is_not_json_is_handed_over_unrepaired_as_text(content):
    with StubLLMServer() as server:
        _answer(server, content)

        value = _provider(server).extract(_obs())

    assert value == content


@pytest.mark.parametrize(
    "content, expected",
    [
        ('{"a": 1}', {"a": 1}),
        ('{"claims": [], "extra": 1}', {"claims": [], "extra": 1}),  # not exactly an envelope: untouched
        ("null", None),
        ("42", 42),
        ('"text"', "text"),
        ('{"claims": "nope"}', "nope"),  # unwrapped; the firewall audits the wrong root
    ],
    ids=["other-object", "envelope-plus-extra", "null", "number", "json-string", "claims-not-a-list"],
)
def test_wrong_but_parseable_json_is_returned_as_the_value_it_is(content, expected):
    with StubLLMServer() as server:
        _answer(server, content)

        value = _provider(server).extract(_obs())

    assert value == expected


def test_an_empty_claims_list_is_a_valid_answer_and_stays_an_empty_list():
    with StubLLMServer() as server:
        _answer(server, '{"claims": []}')

        value = _provider(server).extract(_obs())

    assert value == []


# --------------------------------------------------------------------------
# No output value can be produced: ProviderInvalidResponse
# --------------------------------------------------------------------------

@pytest.mark.parametrize(
    "content",
    ["", "   \n", None, "<think>I ran out of room</think>"],
    ids=["empty", "blank", "null", "reasoning-only"],
)
def test_an_answer_without_content_is_an_invalid_response_that_names_the_finish_reason(content):
    with StubLLMServer() as server:
        _answer(server, content, finish_reason="length")

        with pytest.raises(ProviderInvalidResponse, match="finish_reason=length"):
            _provider(server).extract(_obs())


def test_reasoning_content_is_never_read_even_when_it_holds_valid_json():
    secret = '{"claims": [{"predicate": "LEAK"}]}'
    with StubLLMServer() as server:
        _answer(server, "", finish_reason="length", reasoning_content=secret)

        with pytest.raises(ProviderInvalidResponse) as caught:
            _provider(server).extract(_obs())

    assert "LEAK" not in str(caught.value)


def test_reasoning_content_is_ignored_when_content_is_present():
    with StubLLMServer() as server:
        _answer(server, '{"claims": []}', reasoning_content='{"claims": [{"predicate": "LEAK"}]}')

        value = _provider(server).extract(_obs())

    assert value == []


@pytest.mark.parametrize(
    "body",
    [
        "not json at all",
        "[]",
        "{}",
        '{"choices": []}',
        '{"choices": [{}]}',
        '{"choices": [{"message": {}}]}',
        '{"choices": ["x"]}',
        '{"choices": [{"message": {"content": ["a", "list"]}}]}',
        '{"choices": [{"message": {"content": 7}}]}',
    ],
    ids=["not-json", "array", "empty-object", "no-choices", "no-message", "no-content-key",
         "choice-not-object", "content-parts", "content-number"],
)
def test_an_unreadable_envelope_is_an_invalid_response_that_never_echoes_the_body(body):
    with StubLLMServer() as server:
        server.add_raw(body)

        with pytest.raises(ProviderInvalidResponse) as caught:
            _provider(server).extract(_obs("my private sentence"))

    assert "my private sentence" not in str(caught.value)
    assert "choices" not in str(caught.value)  # no fragment of the body is echoed


# --------------------------------------------------------------------------
# Transport failures: ProviderUnavailable and ProviderTimeout
# --------------------------------------------------------------------------

@pytest.mark.parametrize("status", [400, 401, 404, 429, 500, 503])
def test_an_http_error_is_unavailable_names_the_status_and_hides_the_body(status):
    with StubLLMServer() as server:
        server.add_raw("SERVER-INTERNAL-DETAIL model path C:\\secret", status=status, content_type="text/plain")

        with pytest.raises(ProviderUnavailable, match=f"HTTP {status}") as caught:
            _provider(server).extract(_obs("my private sentence"))

        assert len(server.requests) == 1  # the provider never retries: that is the orchestrator's decision
    assert "SERVER-INTERNAL-DETAIL" not in str(caught.value)
    assert "my private sentence" not in str(caught.value)


def test_a_refused_connection_is_unavailable():
    provider = OpenAICompatibleProvider(base_url=_closed_port_url(), model="m", timeout=5.0)

    with pytest.raises(ProviderUnavailable) as caught:
        provider.extract(_obs("my private sentence"))

    assert "my private sentence" not in str(caught.value)


def test_a_server_that_answers_too_slowly_is_a_timeout():
    with StubLLMServer() as server:
        _answer(server, '{"claims": []}', delay=1.5)

        with pytest.raises(ProviderTimeout):
            _provider(server, timeout=0.2).extract(_obs())

        assert len(server.requests) == 1  # the request was sent; the answer was not awaited


def test_provider_errors_are_declared_failures_of_the_neutral_taxonomy():
    from reality.provider_errors import ProviderError

    with StubLLMServer() as server:
        server.add_raw("x", status=500)
        with pytest.raises(ProviderError):
            _provider(server).extract(_obs())


# --------------------------------------------------------------------------
# Boundaries (I-17/I-18 spirit: HTTP never leaks into the core)
# --------------------------------------------------------------------------

# Every module in reality/providers/ must be listed here, with the only Reality modules it
# may import. A new provider module therefore needs a deliberate decision, not a default.
ALLOWED_REALITY_IMPORTS = {
    "__init__.py": set(),
    "_transport.py": {"reality.provider_errors"},
    "openai_compatible.py": {"reality.provider_errors", "reality.schemas", "reality.vocabulary"},
    "classification.py": {"reality.provider_errors", "reality.classification.schemas"},
}


def test_the_providers_package_exists_and_is_only_an_adapter():
    files = sorted(p.name for p in PROVIDERS_DIR.glob("*.py"))

    assert "__init__.py" in files
    assert "_transport.py" in files
    assert "openai_compatible.py" in files
    assert "classification.py" in files


def test_every_provider_module_is_listed_and_imports_only_what_its_entry_allows():
    forbidden = ("requests", "httpx", "aiohttp", "urllib3", "sqlite3")

    paths = sorted(PROVIDERS_DIR.rglob("*.py"))
    assert {p.name for p in paths} <= set(ALLOWED_REALITY_IMPORTS), "unlisted provider module"
    for path in paths:
        imported = _imported_modules(path)
        reality_imports = {m for m in imported if m.startswith("reality.") and not m.startswith("reality.providers")}
        assert reality_imports <= ALLOWED_REALITY_IMPORTS[path.name], path.name
        assert {m for m in imported if _matches(m, forbidden)} == set(), path.name


def test_the_two_providers_do_not_import_each_other():
    # Both providers may depend on the neutral shared transport, but never on each other,
    # and _transport itself must never import any provider.
    allowed_peer_imports = {
        "__init__.py": set(),
        "_transport.py": set(),
        "openai_compatible.py": {"reality.providers._transport"},
        "classification.py": {"reality.providers._transport"},
    }
    for path in PROVIDERS_DIR.rglob("*.py"):
        provider_imports = {m for m in _imported_modules(path) if m.startswith("reality.providers")}
        assert provider_imports <= allowed_peer_imports[path.name], path.name


def test_nothing_in_the_core_knows_http_or_the_providers_package():
    http_modules = ("urllib", "http", "socket", "ssl", "requests", "httpx", "aiohttp", "urllib3")
    offenders = {}
    for path in REALITY_DIR.rglob("*.py"):
        relative = path.relative_to(REALITY_DIR)
        if relative.parts[0] == "providers" or relative.name == "cli.py":
            continue  # the adapter itself and the composition root may
        bad = sorted(
            m for m in _imported_modules(path)
            if _matches(m, http_modules) or _matches(m, ("reality.providers",))
        )
        if bad:
            offenders[str(relative)] = bad
    assert offenders == {}
