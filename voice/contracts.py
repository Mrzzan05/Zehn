"""
voice/contracts.py

Provider-agnostic contracts and exceptions for Zehn's Speech-to-Text (STT)
subsystem.

Architectural boundary:
  * Strictly isolated from ``reality/`` (NEVER imports sqlite3,
    reality.repository, reality.engine, reality.orchestrator, or audit_store).
  * STT produces candidate transcript text ONLY — never assertions, entities,
    or truth. Every committed transcript still enters Zehn as an Observation
    through the frozen Reality Engine & Semantic Firewall.
"""

from dataclasses import dataclass
from typing import Any, Protocol, runtime_checkable


class STTError(Exception):
    """Base error raised by any Zehn STT provider or audio preprocessor."""


class STTProviderUnavailable(STTError):
    """Raised when an STT provider is offline, unconfigured, missing deps, or timed out."""


class STTInvalidAudio(STTError):
    """Raised when uploaded audio is empty, corrupt, unsupported, or outside bounds."""


@dataclass(frozen=True)
class TranscriptionResult:
    """Structured result of transcribing one audio clip."""

    text: str
    language: str | None
    language_probability: float | None
    provider_used: str
    model: str
    stt_ms: float
    audio_duration_s: float
    noise_reduced: bool = False
    fallback_reason: str | None = None
    raw_attempts: tuple[dict[str, Any], ...] = ()


@runtime_checkable
class STTProvider(Protocol):
    """Uniform interface implemented by all Zehn STT providers."""

    name: str

    def is_available(self) -> bool:
        """Return True if the provider's local runtime or credentials are ready."""
        ...

    def transcribe(
        self,
        wav_bytes: bytes,
        *,
        language: str | None = None,
        prompt: str | None = None,
    ) -> TranscriptionResult:
        """Transcribe 16-bit PCM WAV bytes into a TranscriptionResult."""
        ...
