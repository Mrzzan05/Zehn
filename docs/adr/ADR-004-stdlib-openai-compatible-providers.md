# ADR-004: Standard-Library OpenAI-Compatible Provider Transport

## Status

Accepted (Implemented — T2.1–T2.3, T3.2, Refactored shared `_transport.py`)

## Context

Zehn must evaluate and operate across local LLM runtimes (Ollama, LM Studio, llama.cpp, vLLM) as well as hosted OpenAI-compatible APIs without dragging heavy SDK dependencies into the core or hiding HTTP retries inside adapters.

## Decision

1. Both `OpenAICompatibleProvider` and `OpenAICompatibleClassificationProvider` delegate wire communication to `reality/providers/_transport.py::OpenAIChatTransport`, built exclusively on Python's standard library (`urllib.request`, `http.client`, `json`).
2. Structured-output JSON schemas are derived programmatically from `reality.vocabulary.TYPE_FIELD_RULES` (extraction) and `SemanticProposal` (classification) so wire schemas never drift from firewall contracts.
3. Adapters perform envelope handling only (`</think>` prefix stripping, ignoring `reasoning_content`, unwrapping exact `{"claims": ...}` or `{"proposals": ...}` envelopes), send no sampling/token-cap overrides, perform zero internal retries, and map transport failures cleanly into `reality.provider_errors`.

## Consequences

### Positive
- Zero third-party HTTP dependencies in `reality/`.
- Identical wire contract across extraction and classification, pinned by `tests/providers/test_transport_contract.py` over an in-process loopback HTTP stub server.
- Supports optional `Authorization: Bearer <api_key>` for hosted APIs without leaking credentials in exceptions.

### Negative
- Streaming responses are not supported (intentionally out of scope for atomic batch extraction).

## Related RFC
- [RFC-003](../rfc/RFC-003-extraction-pipeline.md)
