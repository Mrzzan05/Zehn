"""
T3.2: the transport contract shared by BOTH OpenAI-compatible providers.

The extraction provider and the classification provider each carry their own
copy of the HTTP handling (a deliberate, temporary duplication: the shared part
is extracted only once real duplication is confirmed after T3). Until then this
suite is what keeps the two copies identical in behaviour. Every case runs
against both providers through a small Contract adapter, so a fix made in one
copy and forgotten in the other fails here.

Provider-specific behaviour (schemas, prompts, pinning, envelopes' contents)
is NOT tested here: see test_openai_compatible.py and
test_classification_provider.py.
"""

import json
import socket
from dataclasses import dataclass
from datetime import datetime, timezone
from typing import Any, Callable

import pytest

from reality.classification.schemas import ClassificationObservation
from reality.provider_errors import (
    ProviderError,
    ProviderInvalidResponse,
    ProviderTimeout,
    ProviderUnavailable,
)
from reality.providers.classification import OpenAICompatibleClassificationProvider
from reality.providers.openai_compatible import OpenAICompatibleProvider
from reality.schemas import Observation
from tests.support.stub_llm_server import StubLLMServer, chat_completion

PERSIAN = "سارا در شرکت آکمه کار می‌کند"  # contains a zero-width non-joiner


@dataclass(frozen=True)
class Contract:
    name: str
    build: Callable[..., Any]            # (**options) -> provider
    call: Callable[[Any, str], Any]      # (provider, text) -> output value
    envelope_key: str                    # the key whose list the provider unwraps


def _extraction_contract() -> Contract:
    return Contract(
        name="extraction",
        build=lambda **options: OpenAICompatibleProvider(**options),
        call=lambda provider, text: provider.extract(Observation(raw_text=text)),
        envelope_key="claims",
    )


def _classification_contract() -> Contract:
    def call(provider, text):
        return provider.classify(
            ClassificationObservation(
                observation_id="7", raw_content=text,
                timestamp=datetime(2026, 10, 30, tzinfo=timezone.utc),
            )
        )

    return Contract(
        name="classification",
        build=lambda **options: OpenAICompatibleClassificationProvider(**options),
        call=call,
        envelope_key="proposals",
    )


@pytest.fixture(params=[_extraction_contract(), _classification_contract()], ids=lambda c: c.name)
def contract(request) -> Contract:
    return request.param


def _provider(contract, server, **overrides):
    options = {"base_url": server.base_url, "model": "qwen-test", "timeout": 5.0}
    options.update(overrides)
    return contract.build(**options)


def _answer(server, content, *, delay=0.0, **kwargs):
    server.add_json(chat_completion(content, **kwargs), delay=delay)
    return server


def _empty_envelope(contract) -> str:
    return json.dumps({contract.envelope_key: []})


def _closed_port_url() -> str:
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        port = s.getsockname()[1]
    return f"http://127.0.0.1:{port}/v1"


# --------------------------------------------------------------------------
# Construction
# --------------------------------------------------------------------------

@pytest.mark.parametrize(
    "overrides",
    [{"base_url": ""}, {"base_url": "   "}, {"model": ""}, {"model": " "}, {"timeout": 0}, {"timeout": -1}],
    ids=["empty-url", "blank-url", "empty-model", "blank-model", "zero-timeout", "negative-timeout"],
)
def test_a_misconfigured_provider_is_refused_at_construction(contract, overrides):
    options = {"base_url": "http://127.0.0.1:1/v1", "model": "m", "timeout": 5.0}
    options.update(overrides)

    with pytest.raises(ValueError):
        contract.build(**options)


def test_the_defaults_are_the_same_for_both_providers(contract):
    provider = contract.build(base_url="http://127.0.0.1:1/v1", model="m")

    assert provider._timeout == 600.0       # a thinking model can take minutes
    assert provider._structured_output is True


# --------------------------------------------------------------------------
# The request
# --------------------------------------------------------------------------

def test_one_call_sends_exactly_one_post_to_chat_completions(contract):
    with StubLLMServer() as server:
        _answer(server, _empty_envelope(contract))

        contract.call(_provider(contract, server), "Sara works at Acme")

        assert len(server.requests) == 1
        request = server.requests[0]
        assert (request.method, request.path) == ("POST", "/v1/chat/completions")
        assert request.headers["content-type"].startswith("application/json")
        body = request.json()
        assert body["model"] == "qwen-test"
        assert body["stream"] is False


def test_a_trailing_slash_on_the_base_url_changes_nothing(contract):
    with StubLLMServer() as server:
        _answer(server, _empty_envelope(contract))

        contract.call(_provider(contract, server, base_url=server.base_url + "/"), "x")

        assert server.requests[0].path == "/v1/chat/completions"


def test_the_text_reaches_the_model_verbatim_as_the_only_user_message(contract):
    with StubLLMServer() as server:
        _answer(server, _empty_envelope(contract))

        contract.call(_provider(contract, server), PERSIAN)

        messages = server.requests[0].json()["messages"]
        assert [m["role"] for m in messages] == ["system", "user"]
        assert messages[1]["content"] == PERSIAN  # ZWNJ included, nothing added or trimmed


def test_no_sampling_or_length_parameter_is_sent(contract):
    with StubLLMServer() as server:
        _answer(server, _empty_envelope(contract))

        contract.call(_provider(contract, server), "x")

        body = server.requests[0].json()
        for name in ("temperature", "top_p", "top_k", "min_p", "max_tokens", "max_completion_tokens", "seed"):
            assert name not in body, name


def test_structured_output_is_a_strict_json_schema_with_an_object_root_unless_switched_off(contract):
    with StubLLMServer() as server:
        _answer(server, _empty_envelope(contract))
        _answer(server, _empty_envelope(contract))

        contract.call(_provider(contract, server), "x")
        contract.call(_provider(contract, server, structured_output=False), "x")

        on, off = (r.json() for r in server.requests)
        fmt = on["response_format"]
        assert fmt["type"] == "json_schema" and fmt["json_schema"]["strict"] is True
        schema = fmt["json_schema"]["schema"]
        assert schema["type"] == "object" and schema["required"] == [contract.envelope_key]
        assert schema["additionalProperties"] is False
        assert "response_format" not in off
        assert "JSON" in off["messages"][0]["content"]


def test_a_second_call_is_independent_of_the_first(contract):
    with StubLLMServer() as server:
        _answer(server, _empty_envelope(contract))
        _answer(server, _empty_envelope(contract))
        provider = _provider(contract, server)

        contract.call(provider, "first sentence")
        contract.call(provider, "second sentence")

        second = server.requests[1].json()
        assert [m["role"] for m in second["messages"]] == ["system", "user"]  # no history carried over
        assert second["messages"][1]["content"] == "second sentence"


# --------------------------------------------------------------------------
# The answer becomes ONE raw output value
# --------------------------------------------------------------------------

def test_the_envelope_of_its_own_kind_is_unwrapped_and_an_empty_list_stays_empty(contract):
    with StubLLMServer() as server:
        _answer(server, _empty_envelope(contract))

        value = contract.call(_provider(contract, server), "x")

    assert value == []


@pytest.mark.parametrize(
    "content",
    [
        '<think>The sentence says {"a": 1} maybe.</think>{ENVELOPE}',
        'The sentence is short. I will answer.</think>\n\n{ENVELOPE}',   # Qwen3 thinking: no opening tag
        '<think>one</think>\n<think>two</think>\n{ENVELOPE}',
    ],
    ids=["with-opening-tag", "closing-tag-only", "two-blocks"],
)
def test_an_inline_reasoning_prefix_is_removed_and_only_the_answer_is_returned(contract, content):
    with StubLLMServer() as server:
        _answer(server, content.replace("{ENVELOPE}", _empty_envelope(contract)))

        value = contract.call(_provider(contract, server), "x")

    assert value == []


def test_reasoning_that_is_not_closed_comes_back_as_text(contract):
    content = '<think>still thinking ' + _empty_envelope(contract)
    with StubLLMServer() as server:
        _answer(server, content)

        value = contract.call(_provider(contract, server), "x")

    assert value == content


@pytest.mark.parametrize(
    "content",
    ["Sara works at Acme.", "{not json", '```json\n{"x": []}\n```', '[] and then some prose', '{"x": [}'],
    ids=["prose", "broken-json", "code-fence", "trailing-prose", "truncated"],
)
def test_content_that_is_not_json_is_handed_over_unrepaired_as_text(contract, content):
    with StubLLMServer() as server:
        _answer(server, content)

        value = contract.call(_provider(contract, server), "x")

    assert value == content


@pytest.mark.parametrize(
    "content, expected",
    [("null", None), ("42", 42), ('"text"', "text"), ('{"a": 1}', {"a": 1})],
    ids=["null", "number", "json-string", "other-object"],
)
def test_wrong_but_parseable_json_is_returned_as_the_value_it_is(contract, content, expected):
    with StubLLMServer() as server:
        _answer(server, content)

        value = contract.call(_provider(contract, server), "x")

    assert value == expected


# --------------------------------------------------------------------------
# No output value can be produced: ProviderInvalidResponse
# --------------------------------------------------------------------------

@pytest.mark.parametrize(
    "content", ["", "   \n", None, "<think>I ran out of room</think>"],
    ids=["empty", "blank", "null", "reasoning-only"],
)
def test_an_answer_without_content_is_an_invalid_response_that_names_the_finish_reason(contract, content):
    with StubLLMServer() as server:
        _answer(server, content, finish_reason="length")

        with pytest.raises(ProviderInvalidResponse, match="finish_reason=length"):
            contract.call(_provider(contract, server), "x")


def test_reasoning_content_is_never_read_even_when_it_holds_valid_json(contract):
    leak = '{"' + contract.envelope_key + '": [{"predicate": "LEAK"}]}'
    with StubLLMServer() as server:
        _answer(server, "", finish_reason="length", reasoning_content=leak)
        _answer(server, _empty_envelope(contract), reasoning_content=leak)
        provider = _provider(contract, server)

        with pytest.raises(ProviderInvalidResponse) as caught:
            contract.call(provider, "x")
        value = contract.call(provider, "x")

    assert "LEAK" not in str(caught.value)
    assert value == []  # and it is ignored when content is present


@pytest.mark.parametrize(
    "body",
    [
        "not json at all", "[]", "{}", '{"choices": []}', '{"choices": [{}]}',
        '{"choices": [{"message": {}}]}', '{"choices": ["x"]}',
        '{"choices": [{"message": {"content": ["a", "list"]}}]}',
        '{"choices": [{"message": {"content": 7}}]}',
    ],
    ids=["not-json", "array", "empty-object", "no-choices", "no-message", "no-content-key",
         "choice-not-object", "content-parts", "content-number"],
)
def test_an_unreadable_envelope_is_an_invalid_response_that_never_echoes_the_body(contract, body):
    with StubLLMServer() as server:
        server.add_raw(body)

        with pytest.raises(ProviderInvalidResponse) as caught:
            contract.call(_provider(contract, server), "my private sentence")

    assert "my private sentence" not in str(caught.value)
    assert "choices" not in str(caught.value)


# --------------------------------------------------------------------------
# Transport failures: ProviderUnavailable and ProviderTimeout
# --------------------------------------------------------------------------

@pytest.mark.parametrize("status", [400, 401, 404, 429, 500, 503])
def test_an_http_error_is_unavailable_names_the_status_and_hides_the_body(contract, status):
    with StubLLMServer() as server:
        server.add_raw("SERVER-INTERNAL-DETAIL model path C:\\secret", status=status, content_type="text/plain")

        with pytest.raises(ProviderUnavailable, match=f"HTTP {status}") as caught:
            contract.call(_provider(contract, server), "my private sentence")

        assert len(server.requests) == 1  # retry is the caller's decision, never the provider's
    assert "SERVER-INTERNAL-DETAIL" not in str(caught.value)
    assert "my private sentence" not in str(caught.value)


def test_a_refused_connection_is_unavailable_and_leaks_nothing(contract):
    provider = contract.build(base_url=_closed_port_url(), model="m", timeout=5.0)

    with pytest.raises(ProviderUnavailable) as caught:
        contract.call(provider, "my private sentence")

    assert "my private sentence" not in str(caught.value)
    assert "127.0.0.1" not in str(caught.value)  # the endpoint is not echoed either


def test_a_server_that_answers_too_slowly_is_a_timeout(contract):
    with StubLLMServer() as server:
        _answer(server, _empty_envelope(contract), delay=1.5)

        with pytest.raises(ProviderTimeout):
            contract.call(_provider(contract, server, timeout=0.2), "x")

        assert len(server.requests) == 1


def test_every_failure_is_a_declared_provider_error(contract):
    with StubLLMServer() as server:
        server.add_raw("x", status=500)

        with pytest.raises(ProviderError):
            contract.call(_provider(contract, server), "x")


def test_optional_api_key_sends_bearer_header_and_never_leaks_on_error(contract):
    with StubLLMServer() as server:
        _answer(server, _empty_envelope(contract))
        server.add_raw("unauthorized", status=401, content_type="text/plain")
        provider = _provider(contract, server, api_key="sk-secret-token-999")

        contract.call(provider, "x")
        assert server.requests[0].headers["authorization"] == "Bearer sk-secret-token-999"

        with pytest.raises(ProviderUnavailable) as caught:
            contract.call(provider, "x")
        assert "sk-secret-token-999" not in str(caught.value)


def test_without_api_key_no_authorization_header_is_sent_and_blank_key_is_rejected(contract):
    with pytest.raises(ValueError, match="api_key"):
        contract.build(base_url="http://127.0.0.1:1/v1", model="m", api_key="   ")

    with StubLLMServer() as server:
        _answer(server, _empty_envelope(contract))
        contract.call(_provider(contract, server), "x")
        assert "authorization" not in server.requests[0].headers
