"""
reality/providers/openai_compatible.py

Extraction provider for any server that speaks the OpenAI chat-completions
protocol (LM Studio, Ollama, llama.cpp server, vLLM, or hosted OpenAI-
compatible APIs): one POST to ``{base_url}/chat/completions`` per extract()
call, delegated to ``reality.providers._transport.OpenAIChatTransport``.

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
  a finish reason only, never the prompt, the endpoint, the API key or the
  response body.
* Exactly one request per extract(): retry belongs to the orchestrator.
* No sampling or length parameters are sent, so the model's own preset governs
  (a thinking model should not be forced to greedy decoding, and a token cap
  can starve its answer). The timeout is the only bound.
"""

from typing import Any, Final

from reality.providers._transport import OpenAIChatTransport
from reality.schemas import Observation
from reality.vocabulary import SUPPORTED_ASSERTION_TYPES, TYPE_FIELD_RULES

__all__ = ["OpenAICompatibleProvider"]

_SYSTEM_PROMPT: Final = (
    "You extract structured claims from one sentence or short observation supplied by the user.\n"
    'Answer with a single JSON object of the form {"claims": [ ... ]} and nothing else: '
    "no prose, no code fence. If the sentence states nothing, answer {\"claims\": []}.\n"
    "Each claim has these fields:\n"
    "- assertion_type: one of " + ", ".join(sorted(SUPPORTED_ASSERTION_TYPES)) + ".\n"
    "- subject_text: the clean entity name as written in the sentence (do NOT glue roles or titles into the name).\n"
    "- subject_type: a short Title-Case English noun such as Person, Company, University, Place, Event, Project, Course, or Topic.\n"
    "- predicate: a short English snake_case verb or property name such as works_at, studies_at, friends_with, attended, visited, mood, or interest.\n"
    "- object_text: for a relationship, the clean object entity name as written in the sentence; "
    "for an attribute, the attribute's value.\n"
    "- object_type: for a relationship only, a short Title-Case English noun for what the object is. "
    "Omit it for an attribute.\n"
    "Strict multilingual rules:\n"
    "1. Keep subject_text and object_text in the exact language of the sentence (never translate Persian names into English).\n"
    "2. Always use Title-Case English nouns for subject_type/object_type and English snake_case for predicate.\n"
    "3. When multiple named people appear together (e.g. 'من و متین و احمد در مسابقه شرکت کردیم'), "
    "emit separate claims for each explicitly named participant instead of collapsing them into 'ما' or 'we'.\n"
    "4. Respect explicit negation (e.g. 'X دوست A هست نه B'): NEVER emit a positive claim for the negated part.\n"
    "5. Do not invent anything the sentence does not explicitly state."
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

    def extract(self, observation: Observation) -> Any:
        return self._transport.complete(
            system_prompt=_SYSTEM_PROMPT,
            user_content=observation.raw_text,
            schema_name="claims",
            schema=_response_schema(),
            envelope_key="claims",
        )
