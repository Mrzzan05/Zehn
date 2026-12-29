"""
voice/service.py

Provider-agnostic VoiceService orchestrating WAV preprocessing, explicit
provider selection, and transparent Auto fallback routing:

  provider="auto":
    1. If Gemini API key is configured -> try GeminiAudioProvider (cloud)
       -> if unreachable / HTTP error, transparently fall back to
       LocalWhisperProvider and record ``fallback_reason``.
    2. Otherwise -> run LocalWhisperProvider (faster-whisper) directly.

  provider="faster-whisper" | "gemini" | "tinyasr":
    Runs strictly the requested provider (never silently switches behind
    the user's back when pinned explicitly).

Android handles the third tier of Auto (on-device Android SpeechRecognizer)
whenever the Zehn server itself is unreachable.
"""

from dataclasses import replace
import os
from typing import Any

from voice.contracts import (
    STTError,
    STTProvider,
    STTProviderUnavailable,
    TranscriptionResult,
)
from voice.gemini_audio import DEFAULT_GEMINI_AUDIO_MODEL, GeminiAudioProvider
from voice.local_whisper import DEFAULT_WHISPER_MODEL, LocalWhisperProvider
from voice.tinyasr_provider import TinyASRProvider
from voice.wav_utils import preprocess_wav

SUPPORTED_VOICE_PROVIDERS = ("auto", "faster-whisper", "gemini", "tinyasr")


def _has_gemini_key(api_key: str | None) -> bool:
    return bool(
        (api_key or "").strip()
        or (os.environ.get("GEMINI_API_KEY") or "").strip()
        or (os.environ.get("ZEHN_LLM_API_KEY") or "").strip()
    )


class VoiceService:
    """Facade over pluggable STTProvider implementations with transparent telemetry."""

    def __init__(
        self,
        *,
        providers: dict[str, STTProvider] | None = None,
    ) -> None:
        self._custom_providers = dict(providers) if providers is not None else None

    def _build_providers(
        self,
        *,
        api_key: str | None,
        whisper_model: str,
        gemini_model: str,
    ) -> dict[str, STTProvider]:
        if self._custom_providers is not None:
            return self._custom_providers
        return {
            "faster-whisper": LocalWhisperProvider(model_size=whisper_model),
            "gemini": GeminiAudioProvider(api_key=api_key, model=gemini_model),
            "tinyasr": TinyASRProvider(),
        }

    def available_providers(self, *, api_key: str | None = None) -> list[dict[str, Any]]:
        """Capability inventory exposed by /api/health (never reveals secrets)."""
        reg = self._build_providers(
            api_key=api_key,
            whisper_model=DEFAULT_WHISPER_MODEL,
            gemini_model=DEFAULT_GEMINI_AUDIO_MODEL,
        )
        items: list[dict[str, Any]] = [
            {
                "id": "auto",
                "label": "Auto (Gemini -> Local Whisper)",
                "kind": "router",
                "available": any(p.is_available() for p in reg.values()),
            }
        ]
        meta = {
            "faster-whisper": ("Local Whisper (Offline)", "local"),
            "gemini": ("Gemini Audio (Cloud)", "cloud"),
            "tinyasr": ("TinyASR (Experimental)", "experimental"),
        }
        for key, provider in reg.items():
            label, kind = meta.get(key, (key, "custom"))
            items.append(
                {
                    "id": key,
                    "label": label,
                    "kind": kind,
                    "available": provider.is_available(),
                }
            )
        return items

    def transcribe(
        self,
        wav_bytes: bytes,
        *,
        provider: str = "auto",
        language: str | None = None,
        noise_reduction: bool = True,
        api_key: str | None = None,
        whisper_model: str = DEFAULT_WHISPER_MODEL,
        gemini_model: str = DEFAULT_GEMINI_AUDIO_MODEL,
        prompt: str | None = None,
    ) -> TranscriptionResult:
        requested = (provider or "auto").strip().lower()
        cleaned_wav, info, noise_reduced = preprocess_wav(
            wav_bytes, enable_noise_reduction=noise_reduction
        )
        reg = self._build_providers(
            api_key=api_key,
            whisper_model=whisper_model,
            gemini_model=gemini_model,
        )

        lang = (
            language.strip().lower()
            if language and language.strip().lower() not in ("auto", "")
            else None
        )

        attempts: list[dict[str, Any]] = []

        if requested != "auto":
            target = reg.get(requested)
            if target is None:
                raise STTProviderUnavailable(
                    f"Unknown voice provider '{requested}'. "
                    f"Supported: {', '.join(SUPPORTED_VOICE_PROVIDERS)}."
                )
            try:
                res = target.transcribe(cleaned_wav, language=lang, prompt=prompt)
                attempts.append(
                    {"provider": target.name, "status": "ok", "stt_ms": res.stt_ms}
                )
                return replace(
                    res,
                    audio_duration_s=info.duration_s,
                    noise_reduced=noise_reduced,
                    raw_attempts=tuple(attempts),
                )
            except STTError as exc:
                attempts.append(
                    {
                        "provider": target.name,
                        "status": "failed",
                        "error": f"{type(exc).__name__}: {exc}",
                    }
                )
                raise

        # Auto routing policy: Gemini Cloud (if key ready) -> Local Whisper offline.
        fallback_reason: str | None = None
        gemini_provider = reg.get("gemini")
        whisper_provider = reg.get("faster-whisper")

        if gemini_provider is not None and gemini_provider.is_available():
            try:
                res = gemini_provider.transcribe(cleaned_wav, language=lang, prompt=prompt)
                attempts.append(
                    {"provider": gemini_provider.name, "status": "ok", "stt_ms": res.stt_ms}
                )
                return replace(
                    res,
                    audio_duration_s=info.duration_s,
                    noise_reduced=noise_reduced,
                    fallback_reason=None,
                    raw_attempts=tuple(attempts),
                )
            except STTProviderUnavailable as exc:
                fallback_reason = f"gemini failed ({exc}); fell back to faster-whisper"
                attempts.append(
                    {
                        "provider": gemini_provider.name,
                        "status": "failed",
                        "error": str(exc),
                    }
                )
        else:
            fallback_reason = (
                "gemini key not configured; routed to local faster-whisper"
                if not _has_gemini_key(api_key)
                else "gemini provider unavailable; routed to local faster-whisper"
            )

        if whisper_provider is not None and whisper_provider.is_available():
            try:
                res = whisper_provider.transcribe(cleaned_wav, language=lang, prompt=prompt)
                attempts.append(
                    {"provider": whisper_provider.name, "status": "ok", "stt_ms": res.stt_ms}
                )
                return replace(
                    res,
                    audio_duration_s=info.duration_s,
                    noise_reduced=noise_reduced,
                    fallback_reason=fallback_reason,
                    raw_attempts=tuple(attempts),
                )
            except STTError as exc:
                attempts.append(
                    {
                        "provider": whisper_provider.name,
                        "status": "failed",
                        "error": str(exc),
                    }
                )
                raise STTProviderUnavailable(
                    f"Auto STT exhausted all server providers ({fallback_reason}; "
                    f"faster-whisper error: {exc})."
                ) from exc

        raise STTProviderUnavailable(
            "No server STT provider is available (configure GEMINI_API_KEY or install faster-whisper)."
        )
