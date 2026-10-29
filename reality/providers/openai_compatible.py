"""
reality/providers/openai_compatible.py

Extraction provider for any server that speaks the OpenAI chat-completions
protocol (LM Studio, llama.cpp server, vLLM, ...): one POST to
``{base_url}/chat/completions`` per extract() call, over the standard library.

Contract (RFC-004 section 13, A10)
----------------------------------
* It returns ONE raw output value, however wrong, or raises a declared
  failure. It never validates, repairs or interprets claims: the firewall
  audits whatever comes back.
* Envelope handling only, never content repair:
    - an inline reasoning prefix ("...</think>") is dropped from `content`;
    - the answer is parsed as JSON when it parses, and a ``{"claims": [...]}``
      object, and only that exact shape, is unwrapped to its list;
    - anything else (prose, a fenced block, broken JSON) is returned as the
      text it is.
* `reasoning_content` is never read.
* No content at all (for example reasoning used up the token budget) is
  ProviderInvalidResponse, never an empty list.
* HTTP errors and unreachable servers are ProviderUnavailable; a server that
  does not answer in time is ProviderTimeout. Messages carry a status code or
  a finish reason only, never the prompt, the endpoint or the response body.
* Exactly one request per extract(): retry belongs to the orchestrator.
* No sampling or length parameters are sent, so the model's own preset governs
  (a thinking model should not be forced to greedy decoding, and a token cap
  can starve its answer). The timeout is the only bound.
"""

import http.client
import json
import urllib.error
import urllib.request
from typing import Any, Final

from reality.provider_errors import (
    ProviderInvalidResponse,
    ProviderTimeout,
    ProviderUnavailable,
)
from reality.schemas import Observation
from reality.vocabulary import SUPPORTED_ASSERTION_TYPES, TYPE_FIELD_RULES

__all__ = ["OpenAICompatibleProvider"]

_REASONING_END: Final = "</think>"

_SYSTEM_PROMPT: Final = (
    "You extract structured claims from one sentence supplied by the user.\n"
    'Answer with a single JSON object of the form {"claims": [ ... ]} and nothing else: '
    "no prose, no code fence. If the sentence states nothing, answer {\"claims\": []}.\n"
    "Each claim has these fields:\n"
    "- assertion_type: one of " + ", ".join(sorted(SUPPORTED_ASSERTION_TYPES)) + ".\n"
    "- subject_text: the subject, as written in the sentence.\n"
    "- subject_type: a short English noun for what the subject is, such as Person or Company.\n"
    "- predicate: a short snake_case verb or property name, such as works_at or mood.\n"
    "- object_text: for a relationship, the object as written in the sentence; "
    "for an attribute, the attribute's value.\n"
    "- object_type: for a relationship only, a short English noun for what the object is. "
    "Omit it for an attribute.\n"
    "Keep subject_text and object_text in the language of the sentence. "
    "Do not invent anything the sentence does not say."
)


# The answer schema is derived, never restated: one variant per assertion type,
# with the type fields each one requires or forbids taken from
# reality.vocabulary.TYPE_FIELD_RULES. A relationship therefore cannot omit
# object_type and an attribute cannot carry one, which is exactly what
# validation enforces later. The adapter only mirrors that vocabulary to guide
# the model; admission stays with the firewall.
def _claim_variant(assertion_type: str) -> dict[str, Any]:
    rule = TYPE_FIELD_RULES[assertion_type]
    text = {"type": "string"}
    properties: dict[str, Any] = {
        "assertion_type": {"type": "string", "enum": [assertion_type]},
        "subject_text": text,
        "predicate": text,
        "object_text": text,
    }
    for field in sorted(rule.required):
        properties[field] = text
    required = ["assertion_type", "subject_text", "predicate", "object_text", *sorted(rule.required)]
    return {"type": "object", "properties": properties, "required": required, "additionalProperties": False}


def _response_schema() -> dict[str, Any]:
    variants = [_claim_variant(kind) for kind in sorted(SUPPORTED_ASSERTION_TYPES)]
    return {
        "type": "object",
        "properties": {"claims": {"type": "array", "items": {"anyOf": variants}}},
        "required": ["claims"],
        "additionalProperties": False,
    }


class OpenAICompatibleProvider:
    def __init__(
        self,
        *,
        base_url: str,
        model: str,
        timeout: float = 600.0,
        structured_output: bool = True,
    ) -> None:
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

    def extract(self, observation: Observation) -> Any:
        payload = self._request_body(observation)
        raw = self._post(payload)
        content, finish_reason = self._read_message(raw)
        return self._to_output_value(content, finish_reason)

    # -- request ---------------------------------------------------------

    def _request_body(self, observation: Observation) -> bytes:
        body: dict[str, Any] = {
            "model": self._model,
            "stream": False,
            "messages": [
                {"role": "system", "content": _SYSTEM_PROMPT},
                {"role": "user", "content": observation.raw_text},
            ],
        }
        if self._structured_output:
            body["response_format"] = {
                "type": "json_schema",
                "json_schema": {"name": "claims", "strict": True, "schema": _response_schema()},
            }
        return json.dumps(body, ensure_ascii=False).encode("utf-8")

    def _post(self, payload: bytes) -> bytes:
        request = urllib.request.Request(
            self._url,
            data=payload,
            method="POST",
            headers={"Content-Type": "application/json; charset=utf-8"},
        )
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

    # -- response --------------------------------------------------------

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
        if isinstance(value, dict) and set(value) == {"claims"}:
            return value["claims"]
        return value
