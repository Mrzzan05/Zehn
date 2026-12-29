"""
reality/providers/classification.py

Classification provider for any server that speaks the OpenAI chat-completions
protocol (LM Studio, Ollama, llama.cpp server, vLLM, or hosted OpenAI-
compatible APIs): one POST to ``{base_url}/chat/completions`` per classify()
call, delegated to ``reality.providers._transport.OpenAIChatTransport``.

It is the adapter behind ``reality.classification.contracts.ClassificationProvider``
and feeds the existing classification pipeline. Classification is a sibling
branch of the Reality path (RFC-004 section 3, I-31): this module imports
nothing of the Engine, the repository, extraction or the orchestrator, and
nothing of the Reality path imports it.

Specific to classification
--------------------------
* The answer schema is derived from SemanticProposal and its nested models
  (required fields from the models, vocabularies from their Literals), never
  restated, so it cannot drift from what the firewall accepts. Only structure
  and enums are requested; pattern, length and range keywords are left to the
  firewall because grammar-based servers differ on them.
* Every call pins source_observation_id to THIS observation and
  derivation_metadata.engine to the configured model, in the schema and in
  the prompt. That is guidance, not trust: the firewall still verifies
  provenance and drops a mismatch.
* Only the observation's raw content is sent as the user message.
"""

import typing
from typing import Any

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
from reality.providers._transport import OpenAIChatTransport

__all__ = ["OpenAICompatibleClassificationProvider"]

_DERIVATION_TYPES = typing.get_args(DerivationMetadata.model_fields["derivation_type"].annotation)


def _system_prompt(observation_id: str, engine: str) -> str:
    return (
        "You propose possible interpretations of one sentence supplied by the user.\n"
        'Answer with a single JSON object of the form {"proposals": [ ... ]} and nothing else.\n'
        "Each proposal has: source_observation_id, semantic_type, predicate, object_text, "
        "candidate_subject_descriptor, temporal_markers, classification_confidence, derivation_metadata.\n"
        "semantic_type is one of: " + ", ".join(typing.get_args(SemanticType)) + ".\n"
        "temporal marker labels are: " + ", ".join(typing.get_args(TemporalLabel)) + ".\n"
        "derivation_type is one of: " + ", ".join(_DERIVATION_TYPES) + ".\n"
        f'Use source_observation_id "{observation_id}" and engine "{engine}" exactly.\n'
        "classification_confidence is a decimal number between 0.0 and 1.0.\n"
        "Do not invent anything the sentence does not say."
    )


def _object(model, properties: dict[str, Any]) -> dict[str, Any]:
    required = [n for n, f in model.model_fields.items() if f.is_required()]
    return {"type": "object", "properties": properties, "required": required, "additionalProperties": False}


def _response_schema(observation_id: str, engine: str) -> dict[str, Any]:
    text = {"type": "string"}
    descriptor = _object(CandidateSubjectDescriptor, {
        "label": text,
        "attributes": {"type": "array", "items": _object(CandidateAttribute, {"key": text, "value": text})},
    })
    marker = _object(TemporalMarker, {"label": {"type": "string", "enum": list(typing.get_args(TemporalLabel))}, "value": text})
    derivation = _object(DerivationMetadata, {
        "derivation_type": {"type": "string", "enum": list(_DERIVATION_TYPES)},
        "engine": {"type": "string", "enum": [engine]},
    })
    item = _object(SemanticProposal, {
        "source_observation_id": {"type": "string", "enum": [observation_id]},
        "semantic_type": {"type": "string", "enum": list(typing.get_args(SemanticType))},
        "candidate_subject_descriptor": descriptor,
        "predicate": text,
        "object_text": text,
        "temporal_markers": {"type": "array", "items": marker},
        "classification_confidence": {"type": "number"},
        "derivation_metadata": derivation,
    })
    return {"type": "object", "properties": {"proposals": {"type": "array", "items": item}},
            "required": ["proposals"], "additionalProperties": False}


class OpenAICompatibleClassificationProvider:
    def __init__(
        self,
        *,
        base_url: str,
        model: str,
        timeout: float = 600.0,
        structured_output: bool = True,
        api_key: str | None = None,
    ) -> None:
        self._transport = OpenAIChatTransport(
            base_url=base_url,
            model=model,
            timeout=timeout,
            structured_output=structured_output,
            api_key=api_key,
        )
        # Preserve inspected attributes for contract tests.
        self._url = self._transport.url
        self._model = self._transport.model
        self._timeout = self._transport.timeout
        self._structured_output = self._transport.structured_output

    def classify(self, observation: ClassificationObservation) -> object:
        return self._transport.complete(
            system_prompt=_system_prompt(observation.observation_id, self._model),
            user_content=observation.raw_content,
            schema_name="proposals",
            schema=_response_schema(observation.observation_id, self._model),
            envelope_key="proposals",
        )
