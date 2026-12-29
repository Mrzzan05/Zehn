"""
reality/providers/_transport.py

Shared standard-library HTTP/envelope transport for OpenAI-compatible
chat-completions servers (LM Studio, Ollama, llama.cpp server, vLLM, and
hosted OpenAI-compatible endpoints).

Responsibility boundary
-----------------------
This module owns ONLY the wire protocol and response-envelope handling:
  * validating endpoint configuration (base_url, model, timeout, api_key);
  * sending one POST to ``{base_url}/chat/completions`` with no sampling or
    token-cap overrides (the model's own preset governs);
  * mapping transport and HTTP failures to ``reality.provider_errors`` without
    leaking prompts, endpoints, response bodies or API keys;
  * dropping an inline reasoning prefix (``...</think>``) from ``content``,
    ignoring ``reasoning_content`` completely, parsing JSON when it parses,
    and unwrapping an exact single-key envelope (``{"claims": ...}`` or
    ``{"proposals": ...}``).

It imports NOTHING from the Reality Engine, repository, extraction,
classification or vocabulary. Neither provider depends on the other.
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

__all__ = ["OpenAIChatTransport"]

_REASONING_END: Final = "</think>"


class OpenAIChatTransport:
    """Single-request OpenAI chat-completions client over urllib.request."""

    def __init__(
        self,
        *,
        base_url: str,
        model: str,
        timeout: float = 600.0,
        structured_output: bool = True,
        api_key: str | None = None,
    ) -> None:
        if not base_url.strip():
            raise ValueError("base_url must not be blank")
        if not model.strip():
            raise ValueError("model must not be blank")
        if timeout <= 0:
            raise ValueError("timeout must be positive")
        if api_key is not None and not api_key.strip():
            raise ValueError("api_key must not be blank when provided")

        self.url = base_url.strip().rstrip("/") + "/chat/completions"
        self.model = model
        self.timeout = timeout
        self.structured_output = structured_output
        self._api_key = api_key.strip() if api_key is not None else None

    def complete(
        self,
        *,
        system_prompt: str,
        user_content: str,
        schema_name: str,
        schema: dict[str, Any],
        envelope_key: str,
    ) -> Any:
        """Send one chat-completions request and return ONE raw output value."""
        payload = self._request_body(
            system_prompt=system_prompt,
            user_content=user_content,
            schema_name=schema_name,
            schema=schema,
        )
        raw = self._post(payload)
        content, finish_reason = self._read_message(raw)
        return self._to_output_value(content, finish_reason, envelope_key=envelope_key)

    def _request_body(
        self,
        *,
        system_prompt: str,
        user_content: str,
        schema_name: str,
        schema: dict[str, Any],
    ) -> bytes:
        body: dict[str, Any] = {
            "model": self.model,
            "stream": False,
            "messages": [
                {"role": "system", "content": system_prompt},
                {"role": "user", "content": user_content},
            ],
        }
        if self.structured_output:
            body["response_format"] = {
                "type": "json_schema",
                "json_schema": {
                    "name": schema_name,
                    "strict": True,
                    "schema": schema,
                },
            }
        return json.dumps(body, ensure_ascii=False).encode("utf-8")

    def _post(self, payload: bytes) -> bytes:
        headers = {"Content-Type": "application/json; charset=utf-8"}
        if self._api_key is not None:
            headers["Authorization"] = f"Bearer {self._api_key}"

        request = urllib.request.Request(
            self.url,
            data=payload,
            method="POST",
            headers=headers,
        )
        try:
            with urllib.request.urlopen(request, timeout=self.timeout) as response:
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
    def _to_output_value(content: str, finish_reason: Any, *, envelope_key: str) -> Any:
        if _REASONING_END in content:
            content = content.rsplit(_REASONING_END, 1)[1]
        text = content.strip()
        if not text:
            raise ProviderInvalidResponse(
                f"model returned no content (finish_reason={finish_reason})"
            )
        try:
            value = json.loads(text)
        except ValueError:
            return text
        if isinstance(value, dict) and set(value) == {envelope_key}:
            return value[envelope_key]
        return value
