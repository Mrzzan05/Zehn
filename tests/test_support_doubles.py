import ast
from pathlib import Path

import pytest

from reality.extraction.contracts import DroppedClaim
from reality.extraction.provider import Provider
from reality.provider_errors import ProviderTimeout
from reality.schemas import Observation
from tests.support.fake_provider import ScriptedProvider, ScriptExhausted
from tests.support.recording_sink import RecordingSink

FAKE_SOURCE = Path(__file__).resolve().parent / "support" / "fake_provider.py"
FORBIDDEN_IMPORTS = ("sqlite3", "random", "time", "datetime",
                     "reality.db", "reality.repository", "reality.engine")


def _imported_modules(path: Path) -> set[str]:
    tree = ast.parse(path.read_text(encoding="utf-8"))
    modules: set[str] = set()
    for node in ast.walk(tree):
        if isinstance(node, ast.Import):
            modules.update(alias.name for alias in node.names)
        elif isinstance(node, ast.ImportFrom) and node.module:
            modules.add(node.module)
    return modules


def test_scripted_provider_satisfies_the_provider_contract_and_touches_no_storage():
    assert isinstance(ScriptedProvider(), Provider)

    offenders = sorted(
        m for m in _imported_modules(FAKE_SOURCE)
        if any(m == f or m.startswith(f + ".") for f in FORBIDDEN_IMPORTS)
    )
    assert offenders == []


def test_scripted_values_are_returned_by_identity_and_never_repaired():
    malformed = [{"not": "validated"}, ["a"], "plain string", None, 42]
    provider = ScriptedProvider(*malformed)
    obs = Observation.model_construct(id=1)

    for expected in malformed:
        assert provider.extract(obs) is expected


def test_scripted_failures_raise_the_very_same_exception_object_in_sequence():
    exc = ProviderTimeout("slow")
    value = [{"predicate": "p"}]
    provider = ScriptedProvider(exc, value)
    obs = Observation.model_construct(id=1)

    with pytest.raises(ProviderTimeout) as caught:
        provider.extract(obs)
    assert caught.value is exc

    assert provider.extract(obs) is value


def test_every_observation_received_is_recorded_in_order():
    first, second = Observation.model_construct(id=1), Observation.model_construct(id=2)
    provider = ScriptedProvider([], [])

    provider.extract(first)
    provider.extract(second)

    assert len(provider.calls) == 2
    assert provider.calls[0] is first
    assert provider.calls[1] is second


def test_calling_beyond_the_script_fails_loudly():
    obs = Observation.model_construct(id=1)

    with pytest.raises(ScriptExhausted):
        ScriptedProvider().extract(obs)

    provider = ScriptedProvider([])
    provider.extract(obs)
    with pytest.raises(ScriptExhausted):
        provider.extract(obs)
    assert len(provider.calls) == 2


def test_recording_sink_keeps_the_same_drop_objects_in_order():
    first = DroppedClaim(stage="normalization", reason="one", payload_projection={})
    second = DroppedClaim(stage="validation", reason="two", payload_projection={})
    sink = RecordingSink()

    sink.record(first)
    sink.record(second)

    assert len(sink.drops) == 2
    assert sink.drops[0] is first
    assert sink.drops[1] is second

# --- StubLLMServer (T2.1) ---------------------------------------------------

import json as _json
import socket as _socket
import urllib.error as _urlerror
import urllib.request as _urlrequest

from tests.support.stub_llm_server import StubLLMServer, chat_completion

STUB_SOURCE = Path(__file__).resolve().parent / "support" / "stub_llm_server.py"


def _post(url, payload, *, timeout=5.0):
    request = _urlrequest.Request(
        url, data=_json.dumps(payload).encode("utf-8"),
        headers={"Content-Type": "application/json", "X-Probe": "1"}, method="POST",
    )
    try:
        with _urlrequest.urlopen(request, timeout=timeout) as response:
            return response.status, response.read()
    except _urlerror.HTTPError as exc:
        return exc.code, exc.read()


def test_stub_server_records_the_whole_request_and_answers_from_its_script_in_order():
    with StubLLMServer() as server:
        server.add_json(chat_completion("one")).add_raw("plain", status=418, content_type="text/plain")

        first = _post(server.base_url + "/chat/completions", {"n": 1})
        second = _post(server.base_url + "/chat/completions", {"n": 2})

        assert first[0] == 200
        assert _json.loads(first[1])["choices"][0]["message"]["content"] == "one"
        assert second == (418, b"plain")
        assert [r.json() for r in server.requests] == [{"n": 1}, {"n": 2}]
        recorded = server.requests[0]
        assert (recorded.method, recorded.path) == ("POST", "/v1/chat/completions")
        assert recorded.headers["x-probe"] == "1"
        assert recorded.headers["content-type"] == "application/json"


def test_stub_server_fails_loudly_when_called_beyond_its_script():
    with StubLLMServer() as server:
        server.add_json(chat_completion("only"))
        _post(server.base_url + "/chat/completions", {})

        status, body = _post(server.base_url + "/chat/completions", {})

        assert status == 500
        assert b"exhausted" in body
        assert len(server.requests) == 2  # the extra call is still recorded


def test_stub_server_records_a_request_even_when_the_client_gives_up_waiting():
    with StubLLMServer() as server:
        server.add_json(chat_completion("late"), delay=1.0)

        try:
            _post(server.base_url + "/chat/completions", {}, timeout=0.2)
        except OSError:
            pass  # socket.timeout / URLError: the expected client-side outcome

        assert len(server.requests) == 1


def test_stub_server_listens_on_loopback_only_and_stops_on_exit():
    with StubLLMServer() as server:
        url = server.base_url
        assert url.startswith("http://127.0.0.1:") and url.endswith("/v1")
        port = int(url.split(":")[2].split("/")[0])

    with _socket.socket() as probe:
        probe.settimeout(1.0)
        assert probe.connect_ex(("127.0.0.1", port)) != 0  # nothing listens any more


def test_stub_server_depends_on_nothing_in_reality():
    assert not any(m == "reality" or m.startswith("reality.") for m in _imported_modules(STUB_SOURCE))


# --- ScriptedClassifier (T3.3) ------------------------------------------------

from datetime import datetime, timezone

from reality.classification.schemas import ClassificationObservation
from tests.support.fake_classifier import ScriptedClassifier

CLASSIFIER_SOURCE = Path(__file__).resolve().parent / "support" / "fake_classifier.py"


def _cobs(observation_id="1", text="Sara works at Acme"):
    return ClassificationObservation(
        observation_id=observation_id, raw_content=text,
        timestamp=datetime(2026, 10, 30, tzinfo=timezone.utc),
    )


def test_scripted_classifier_returns_values_by_identity_and_never_repairs_them():
    junk, nothing = ["not", "proposals"], None
    classifier = ScriptedClassifier(junk, nothing, "text")

    assert classifier.classify(_cobs()) is junk
    assert classifier.classify(_cobs()) is nothing
    assert classifier.classify(_cobs()) == "text"


def test_scripted_classifier_raises_the_very_same_exception_object_in_sequence():
    first, second = ProviderTimeout("first"), RuntimeError("second")
    classifier = ScriptedClassifier(first, [], second)

    with pytest.raises(ProviderTimeout) as caught:
        classifier.classify(_cobs())
    assert caught.value is first
    assert classifier.classify(_cobs()) == []
    with pytest.raises(RuntimeError) as caught:
        classifier.classify(_cobs())
    assert caught.value is second


def test_scripted_classifier_records_every_observation_received_in_order():
    one, two = _cobs("1", "a"), _cobs("2", "b")
    classifier = ScriptedClassifier([], [])

    classifier.classify(one)
    classifier.classify(two)

    assert classifier.calls[0] is one and classifier.calls[1] is two


def test_scripted_classifier_fails_loudly_when_called_beyond_its_script():
    classifier = ScriptedClassifier([])
    classifier.classify(_cobs())

    with pytest.raises(ScriptExhausted):
        classifier.classify(_cobs())
    assert len(classifier.calls) == 2


def test_scripted_classifier_has_the_classification_provider_shape_and_touches_no_storage():
    import inspect

    assert list(inspect.signature(ScriptedClassifier.classify).parameters) == ["self", "observation"]
    assert not hasattr(ScriptedClassifier(), "extract")
    imported = _imported_modules(CLASSIFIER_SOURCE)
    assert not {m for m in imported if m in FORBIDDEN_IMPORTS or m.startswith("reality.db")}
