"""
reality/providers/classification.py

Classification provider for any server that speaks the OpenAI chat-completions
protocol (LM Studio, Ollama, llama.cpp server, vLLM, ...): one POST to
``{base_url}/chat/completions`` per classify() call, over the standard library.

It is the adapter behind ``reality.classification.contracts.ClassificationProvider``
and feeds the existing classification pipeline. Classification is a sibling
branch of the Reality path (RFC-004 section 3, I-31): this module imports
nothing of the Engine, the repository, extraction or the orchestrator, and
nothing of the Reality path imports it.

Contract (RFC-004 section 13, A10), the same as the extraction provider's
-------------------------------------------------------------------------
* It returns ONE untrusted output value, however wrong, or raises a declared
  failure from reality.provider_errors. It never validates, repairs or
  interprets proposals: the semantic firewall audits whatever comes back.
* Envelope handling only, never content repair: an inline reasoning prefix
  ("...</think>") is dropped; the answer is parsed as JSON when it parses; a
  ``{"proposals": [...]}`` object, and only that exact shape, is unwrapped to
  its list; anything else is returned as the value or the text it is.
* `reasoning_content` is never read. No content at all is
  ProviderInvalidResponse, never an empty list.
* HTTP errors and unreachable servers are ProviderUnavailable; a server that
  does not answer in time is ProviderTimeout. Messages carry a status code or
  a finish reason only, never the prompt, the endpoint or the response body.
* Exactly one request per classify(): retry belongs to the caller.
* No sampling or length parameters are sent: the model's own preset governs.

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

The HTTP handling below deliberately duplicates the extraction provider's for
now. tests/providers/test_transport_contract.py runs the same cases against
both copies so they cannot drift; the shared part is extracted only if real
duplication is confirmed after T3.
"""

import http.client
import json
import typing
import urllib.error
import urllib.request
from typing import Any, Final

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
from reality.provider_errors import ProviderInvalidResponse, ProviderTimeout, ProviderUnavailable

_REASONING_END: Final = "</think>"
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
    def __init__(self, *, base_url: str, model: str, timeout: float = 600.0, structured_output: bool = True) -> None:
        if not base_url.strip():
            raise ValueError("base_url must not be blank")
        if not model.strip():
            raise ValueError("model must not be blank")
        if timeout <= 0:
            raise ValueError("timeout must be positive")
        self._url = base_url.strip().rstrip("/") + "/chat/completions"
        self._model = model
        self._timeout = timeout
        self._structured_output = structured_output

    def classify(self, observation: ClassificationObservation) -> object:
        payload = self._request_body(observation)
        raw = self._post(payload)
        content, finish_reason = self._read_message(raw)
        return self._to_output_value(content, finish_reason)

    def _request_body(self, observation: ClassificationObservation) -> bytes:
        body: dict[str, Any] = {
            "model": self._model,
            "stream": False,
            "messages": [
                {"role": "system", "content": _system_prompt(observation.observation_id, self._model)},
                {"role": "user", "content": observation.raw_content},
            ],
        }
        if self._structured_output:
            body["response_format"] = {
                "type": "json_schema",
                "json_schema": {"name": "proposals", "strict": True,
                                "schema": _response_schema(observation.observation_id, self._model)},
            }
        return json.dumps(body, ensure_ascii=False).encode("utf-8")

    def _post(self, payload: bytes) -> bytes:
        request = urllib.request.Request(self._url, data=payload, method="POST",
                                         headers={"Content-Type": "application/json; charset=utf-8"})
        try:
            with urllib.request.urlopen(request, timeout=self._timeout) as response:
                return response.read()
        except urllib.error.HTTPError as exc:
            exc.close()
            raise ProviderUnavailable(f"provider answered HTTP {exc.code}") from None
        except TimeoutError:
            raise ProviderTimeout("provider did not answer within the timeout") from None
        except urllib.error.URLError as exc:
            if isinstance(exc.reason, TimeoutError):
                raise ProviderTimeout("provider did not answer within the timeout") from None
            raise ProviderUnavailable("provider could not be reached") from None
        except (OSError, http.client.HTTPException):
            raise ProviderUnavailable("provider connection failed") from None

    @staticmethod
    def _read_message(raw: bytes) -> tuple[str, Any]:
        try:
            choice = json.loads(raw)["choices"][0]
            content = choice["message"]["content"]
            finish_reason = choice.get("finish_reason")
        except (ValueError, KeyError, IndexError, TypeError, AttributeError):
            raise ProviderInvalidResponse("provider response has no readable message") from None
        if content is None:
            content = ""
        if not isinstance(content, str):
            raise ProviderInvalidResponse("provider message content is not text")
        return content, finish_reason

    @staticmethod
    def _to_output_value(content: str, finish_reason: Any) -> Any:
        if _REASONING_END in content:
            content = content.rsplit(_REASONING_END, 1)[1]
        text = content.strip()
        if not text:
            raise ProviderInvalidResponse(f"model returned no content (finish_reason={finish_reason})")
        try:
            value = json.loads(text)
        except ValueError:
            return text
        if isinstance(value, dict) and set(value) == {"proposals"}:
            return value["proposals"]
        return value
