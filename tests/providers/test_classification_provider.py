"""
T3.2: the OpenAI-compatible CLASSIFICATION provider.

It is a pure adapter, like the extraction provider, and it feeds the existing
classification pipeline (reality.classification): one ClassificationObservation
in, ONE untrusted output value out, or one declared failure from
reality.provider_errors. It never validates, repairs or interprets proposals;
the semantic firewall does that, and these tests run the real firewall on what
the provider hands over.

What is specific to classification and pinned here (the HTTP behaviour it
shares with the extraction provider is pinned for BOTH in
test_transport_contract.py):
  * the answer schema is derived from SemanticProposal and its Literals, never
    restated, and cannot drift from it;
  * every call pins source_observation_id to THIS observation and
    derivation_metadata.engine to the configured model (guidance only: the
    firewall still verifies provenance and drops a mismatch);
  * the answer envelope is {"proposals": [...]};
  * the classification branch is isolated from the Reality path in both
    directions (I-31).

No test needs a model and none touches Reality or the audit store.
"""

import ast
import inspect
import json
import typing
from datetime import datetime, timezone
from pathlib import Path

import pytest

from reality.classification.contracts import ClassificationResult
from reality.classification.pipeline import classify_observation
from reality.classification.schemas import (
    CandidateAttribute,
    CandidateSubjectDescriptor,
    ClassificationObservation,
    DerivationMetadata,
    SemanticProposal,
    SemanticType,
    TemporalLabel,
    TemporalMarker,
)
from reality.provider_errors import (
    ProviderInvalidResponse,
    ProviderTimeout,
    ProviderUnavailable,
)
from reality.providers.classification import OpenAICompatibleClassificationProvider
from tests.support.stub_llm_server import StubLLMServer, chat_completion

REALITY_DIR = Path(__file__).resolve().parents[2] / "reality"

PERSIAN = "سارا در شرکت آکمه کار می‌کند"  # contains a zero-width non-joiner
MODEL = "qwen-test"


def _cobs(text="Sara works at Acme", observation_id="7"):
    return ClassificationObservation(
        observation_id=observation_id,
        raw_content=text,
        timestamp=datetime(2026, 10, 30, 9, 0, tzinfo=timezone.utc),
    )


def _proposal(observation_id="7", **overrides):
    fields = {
        "source_observation_id": observation_id,
        "semantic_type": "Fact",
        "candidate_subject_descriptor": {"label": "Sara", "attributes": [{"key": "role", "value": "coworker"}]},
        "predicate": "works_at",
        "object_text": "Acme",
        "temporal_markers": [],
        "classification_confidence": 0.9,
        "derivation_metadata": {"derivation_type": "explicit", "engine": MODEL},
    }
    fields.update(overrides)
    return fields


def _provider(server, **overrides):
    options = {"base_url": server.base_url, "model": MODEL, "timeout": 5.0}
    options.update(overrides)
    return OpenAICompatibleClassificationProvider(**options)


def _answer(server, content, *, delay=0.0, **kwargs):
    server.add_json(chat_completion(content, **kwargs), delay=delay)
    return server


def _answer_proposals(server, proposals):
    return _answer(server, json.dumps({"proposals": proposals}, ensure_ascii=False))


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


def _item_schema(server, index=0):
    fmt = server.requests[index].json()["response_format"]
    assert fmt["type"] == "json_schema" and fmt["json_schema"]["strict"] is True
    root = fmt["json_schema"]["schema"]
    return root, root["properties"]["proposals"]["items"]


# --------------------------------------------------------------------------
# The contract it implements
# --------------------------------------------------------------------------

def test_the_provider_has_the_classification_provider_shape():
    provider = OpenAICompatibleClassificationProvider(base_url="http://127.0.0.1:1/v1", model="m")

    parameters = list(inspect.signature(provider.classify).parameters)

    assert parameters == ["observation"]  # reality.classification.contracts.ClassificationProvider
    assert not hasattr(provider, "extract")  # a different capability: it never poses as the extraction provider


# --------------------------------------------------------------------------
# What the model is sent
# --------------------------------------------------------------------------

def test_the_user_message_is_the_raw_content_alone_and_nothing_else_of_the_observation():
    with StubLLMServer() as server:
        _answer_proposals(server, [])
        observation = ClassificationObservation(
            observation_id="7", raw_content=PERSIAN,
            timestamp=datetime(2026, 10, 30, tzinfo=timezone.utc),
        )

        _provider(server).classify(observation)

        messages = server.requests[0].json()["messages"]
        assert [m["role"] for m in messages] == ["system", "user"]
        assert messages[1]["content"] == PERSIAN
        assert "2026" not in json.dumps(messages)  # the timestamp is not sent: minimum necessary


def test_the_system_prompt_names_the_vocabulary_the_observation_id_and_the_engine():
    with StubLLMServer() as server:
        _answer_proposals(server, [])

        _provider(server).classify(_cobs(observation_id="obs-42"))

        system = server.requests[0].json()["messages"][0]["content"]
        for semantic_type in typing.get_args(SemanticType):
            assert semantic_type in system
        for label in typing.get_args(TemporalLabel):
            assert label in system
        assert "proposals" in system and "JSON" in system
        # Without structured output the model can only comply with what the prompt says.
        assert "obs-42" in system
        assert MODEL in system


# --------------------------------------------------------------------------
# The answer schema: derived, pinned per call, and not drifting
# --------------------------------------------------------------------------

def test_structured_output_has_an_object_root_with_a_proposals_array():
    with StubLLMServer() as server:
        _answer_proposals(server, [])

        _provider(server).classify(_cobs())

        root, item = _item_schema(server)
        assert root["type"] == "object"
        assert root["required"] == ["proposals"]
        assert root["additionalProperties"] is False
        assert root["properties"]["proposals"]["type"] == "array"
        assert item["type"] == "object" and item["additionalProperties"] is False


def test_the_schema_pins_the_source_observation_id_and_the_engine_to_this_call():
    with StubLLMServer() as server:
        _answer_proposals(server, [])
        _answer_proposals(server, [])
        provider = _provider(server, model="qwen3-thinking")

        provider.classify(_cobs(observation_id="7"))
        provider.classify(_cobs(observation_id="8"))

        for index, expected in ((0, "7"), (1, "8")):  # rebuilt per call, never cached from the first
            _, item = _item_schema(server, index)
            assert item["properties"]["source_observation_id"]["enum"] == [expected]
            engine = item["properties"]["derivation_metadata"]["properties"]["engine"]
            assert engine["enum"] == ["qwen3-thinking"]


def test_the_vocabularies_in_the_schema_are_the_ones_the_proposal_model_declares():
    with StubLLMServer() as server:
        _answer_proposals(server, [])

        _provider(server).classify(_cobs())

        _, item = _item_schema(server)
        props = item["properties"]
        assert tuple(props["semantic_type"]["enum"]) == typing.get_args(SemanticType)
        marker = props["temporal_markers"]["items"]["properties"]
        assert tuple(marker["label"]["enum"]) == typing.get_args(TemporalLabel)
        derivation_type = DerivationMetadata.model_fields["derivation_type"].annotation
        derivation = props["derivation_metadata"]["properties"]["derivation_type"]
        assert tuple(derivation["enum"]) == typing.get_args(derivation_type)


def _nested_schemas(item):
    props = item["properties"]
    return [
        (item, SemanticProposal),
        (props["candidate_subject_descriptor"], CandidateSubjectDescriptor),
        (props["candidate_subject_descriptor"]["properties"]["attributes"]["items"], CandidateAttribute),
        (props["temporal_markers"]["items"], TemporalMarker),
        (props["derivation_metadata"], DerivationMetadata),
    ]


def test_no_level_of_the_schema_asks_for_a_field_the_model_would_reject_or_omits_a_required_one():
    with StubLLMServer() as server:
        _answer_proposals(server, [])

        _provider(server).classify(_cobs())

        _, item = _item_schema(server)
        for schema, model in _nested_schemas(item):
            declared = set(model.model_fields)
            properties, required = set(schema["properties"]), set(schema["required"])
            must_be_required = {n for n, f in model.model_fields.items() if f.is_required()}
            assert properties <= declared, model.__name__            # extra="forbid" would drop the proposal
            assert must_be_required <= required, model.__name__      # a required field cannot be omitted
            assert required <= properties, model.__name__
            assert schema["additionalProperties"] is False, model.__name__


def test_the_schema_stays_within_the_features_local_servers_enforce():
    # No pattern / length / range keywords: grammar-based servers differ on them, and the
    # firewall enforces every such constraint anyway. Only structure and enums are requested.
    with StubLLMServer() as server:
        _answer_proposals(server, [])

        _provider(server).classify(_cobs())

        wire = json.dumps(server.requests[0].json()["response_format"])
        for keyword in ("pattern", "minLength", "maxLength", "minimum", "maximum", "format", "oneOf", "$ref"):
            assert f'"{keyword}"' not in wire, keyword


def test_structured_output_can_be_switched_off_and_the_prompt_still_carries_the_rules():
    with StubLLMServer() as server:
        _answer_proposals(server, [])

        _provider(server, structured_output=False).classify(_cobs(observation_id="obs-9"))

        body = server.requests[0].json()
        assert "response_format" not in body
        assert "obs-9" in body["messages"][0]["content"]


def test_no_sampling_or_length_parameter_is_sent():
    with StubLLMServer() as server:
        _answer_proposals(server, [])

        _provider(server).classify(_cobs())

        body = server.requests[0].json()
        for name in ("temperature", "top_p", "top_k", "min_p", "max_tokens", "max_completion_tokens", "seed"):
            assert name not in body, name


# --------------------------------------------------------------------------
# The answer becomes ONE raw output value
# --------------------------------------------------------------------------

def test_the_proposals_envelope_is_unwrapped_to_the_list():
    with StubLLMServer() as server:
        _answer_proposals(server, [_proposal(), _proposal(semantic_type="Goal")])

        value = _provider(server).classify(_cobs())

    assert value == [_proposal(), _proposal(semantic_type="Goal")]


def test_a_bare_array_is_returned_as_it_is_and_an_empty_one_stays_empty():
    with StubLLMServer() as server:
        _answer(server, json.dumps([_proposal()]))
        _answer(server, json.dumps({"proposals": []}))
        provider = _provider(server)

        assert provider.classify(_cobs()) == [_proposal()]
        assert provider.classify(_cobs()) == []


@pytest.mark.parametrize(
    "content, expected",
    [
        ('{"claims": []}', {"claims": []}),                              # the EXTRACTION envelope is not unwrapped here
        ('{"proposals": [], "extra": 1}', {"proposals": [], "extra": 1}),  # not exactly an envelope
        ('{"a": 1}', {"a": 1}),
        ("null", None),
        ('{"proposals": "nope"}', "nope"),                               # unwrapped; the firewall audits the wrong root
    ],
    ids=["extraction-envelope", "envelope-plus-extra", "other-object", "null", "proposals-not-a-list"],
)
def test_wrong_but_parseable_json_is_returned_as_the_value_it_is(content, expected):
    with StubLLMServer() as server:
        _answer(server, content)

        value = _provider(server).classify(_cobs())

    assert value == expected


def test_persian_proposals_survive_the_round_trip_intact():
    proposal = _proposal(
        candidate_subject_descriptor={"label": "سارا", "attributes": []},
        object_text="شرکت آکمه",
    )
    with StubLLMServer() as server:
        _answer_proposals(server, [proposal])

        value = _provider(server).classify(_cobs(PERSIAN))

    assert value == [proposal]


# --------------------------------------------------------------------------
# What the REAL classification pipeline does with it (no repair anywhere)
# --------------------------------------------------------------------------

def _classify(server, observation=None, **provider_options):
    return classify_observation(observation or _cobs(), _provider(server, **provider_options))


def test_a_well_formed_answer_is_accepted_by_the_real_firewall_with_pinned_provenance():
    with StubLLMServer() as server:
        _answer_proposals(server, [_proposal("7")])

        result = _classify(server)

    assert isinstance(result, ClassificationResult)
    assert result.dropped == ()
    (proposal,) = result.accepted
    assert proposal.source_observation_id == "7"
    assert proposal.derivation_metadata.engine == MODEL
    assert proposal.semantic_type == "Fact"


def test_persian_is_accepted_by_the_real_firewall():
    proposal = _proposal(candidate_subject_descriptor={"label": "سارا", "attributes": []}, object_text="شرکت آکمه")
    with StubLLMServer() as server:
        _answer_proposals(server, [proposal])

        result = _classify(server, _cobs(PERSIAN))

    assert result.dropped == ()
    assert result.accepted[0].object_text == "شرکت آکمه"


def test_a_proposal_for_the_wrong_observation_is_dropped_not_repaired():
    # Possible when structured output is off or ignored. The provider hands it over untouched.
    with StubLLMServer() as server:
        _answer_proposals(server, [_proposal("999")])

        result = _classify(server, structured_output=False)

    assert result.accepted == ()
    assert [d.reason_code for d in result.dropped] == ["PROVENANCE_MISMATCH"]


def test_an_integer_confidence_is_dropped_not_coerced_to_a_float():
    # The strict model wants 1.0, not 1. A model that writes 1 is audited, never "fixed".
    with StubLLMServer() as server:
        _answer(server, '{"proposals": [{"source_observation_id": "7", "semantic_type": "Fact", '
                        '"predicate": "works_at", "classification_confidence": 1, '
                        '"derivation_metadata": {"derivation_type": "explicit", "engine": "qwen-test"}}]}')

        result = _classify(server)

    assert result.accepted == ()
    assert [d.reason_code for d in result.dropped] == ["SCHEMA_VIOLATION"]


def test_prose_instead_of_json_is_an_audited_drop_and_not_an_exception():
    with StubLLMServer() as server:
        _answer(server, "Sure! Sara works at Acme.")

        result = _classify(server)

    assert result.accepted == ()
    assert [d.reason_code for d in result.dropped] == ["INVALID_ROOT_TYPE"]


def test_a_mixed_batch_keeps_the_good_proposals_and_drops_the_bad_ones():
    with StubLLMServer() as server:
        _answer_proposals(server, [_proposal(), "junk", _proposal(semantic_type="Wish")])

        result = _classify(server)

    assert len(result.accepted) == 1
    assert [d.reason_code for d in result.dropped] == ["NOT_A_DICTIONARY", "SCHEMA_VIOLATION"]


@pytest.mark.parametrize(
    "script, expected",
    [
        (lambda s: s.add_raw("busy", status=503, content_type="text/plain"), ProviderUnavailable),
        (lambda s: s.add_json(chat_completion('{"proposals": []}'), delay=1.5), ProviderTimeout),
        (lambda s: s.add_json(chat_completion("", finish_reason="length")), ProviderInvalidResponse),
    ],
    ids=["unavailable", "timeout", "no-content"],
)
def test_declared_provider_failures_propagate_unchanged_through_the_classification_pipeline(script, expected):
    with StubLLMServer() as server:
        script(server)

        with pytest.raises(expected) as caught:
            _classify(server, timeout=0.2)

        assert type(caught.value) is expected  # not wrapped in ClassificationInternalError
        assert len(server.requests) == 1       # and never retried inside the provider


# --------------------------------------------------------------------------
# Isolation of the two branches (I-31), in both directions
# --------------------------------------------------------------------------

REALITY_PATH_MODULES = (
    "reality.engine", "reality.repository", "reality.db", "reality.orchestrator",
    "reality.extraction", "reality.audit_store", "reality.audit_diagnostics",
    "reality.main", "reality.cli", "reality.providers", "reality.vocabulary",
)


def test_only_the_classification_adapter_and_the_cli_import_the_classification_package():
    allowed_importers = {"providers/classification.py", "cli.py"}
    importers = set()
    for path in REALITY_DIR.rglob("*.py"):
        relative = path.relative_to(REALITY_DIR).as_posix()
        if relative.startswith("classification/"):
            continue
        if any(_matches(m, ("reality.classification",)) for m in _imported_modules(path)):
            importers.add(relative)

    assert importers <= allowed_importers


def test_the_classification_package_depends_on_nothing_of_the_reality_path():
    offenders = {}
    for path in (REALITY_DIR / "classification").glob("*.py"):
        bad = sorted(m for m in _imported_modules(path) if _matches(m, REALITY_PATH_MODULES))
        if bad:
            offenders[path.name] = bad

    assert offenders == {}


def test_the_classification_adapter_imports_nothing_of_the_reality_path():
    path = REALITY_DIR / "providers" / "classification.py"

    # The neutral HTTP transport is allowed; it imports only reality.provider_errors
    # (pinned in test_openai_compatible.py).
    bad = sorted(
        m for m in _imported_modules(path)
        if _matches(m, REALITY_PATH_MODULES) and m != "reality.providers._transport"
    )

    assert bad == []
