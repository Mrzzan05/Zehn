"""
voice/tinyasr_provider.py

Experimental STTProvider adapter for ``tinyasr``.

Kept behind the same uniform ``STTProvider`` contract so Zehn can run controlled
WER / latency / memory benchmarks comparing ``faster-whisper`` (default offline)
against ``tinyasr`` (experimental) without touching ``VoiceService`` or ``web/``.
"""

import importlib.util
import time

from voice.contracts import STTProviderUnavailable, TranscriptionResult
from voice.wav_utils import inspect_wav


class TinyASRProvider:
    """Experimental adapter for tinyasr; fails transparently when not installed."""

    name = "tinyasr"

    def __init__(self, *, model: str = "tinyasr-default") -> None:
        self.model = model

    def is_available(self) -> bool:
        return importlib.util.find_spec("tinyasr") is not None

    def transcribe(
        self,
        wav_bytes: bytes,
        *,
        language: str | None = None,
        prompt: str | None = None,
    ) -> TranscriptionResult:
        info = inspect_wav(wav_bytes)
        if not self.is_available():
            raise STTProviderUnavailable(
                "Experimental provider 'tinyasr' is not installed in this environment. "
                "Use 'faster-whisper', 'gemini', or 'auto'."
            )
        t0 = time.perf_counter()
        try:
            import tinyasr  # type: ignore[import-not-found]

            transcribe_fn = getattr(tinyasr, "transcribe", None)
            if transcribe_fn is None:
                raise STTProviderUnavailable(
                    "Installed tinyasr package does not expose a top-level transcribe() function."
                )
            text = str(transcribe_fn(wav_bytes)).strip()
        except STTProviderUnavailable:
            raise
        except Exception as exc:
            raise STTProviderUnavailable(
                f"tinyasr transcription failed: {type(exc).__name__}: {exc}"
            ) from exc

        elapsed_ms = round((time.perf_counter() - t0) * 1000.0, 1)
        return TranscriptionResult(
            text=text,
            language=language if language and language != "auto" else None,
            language_probability=None,
            provider_used=self.name,
            model=self.model,
            stt_ms=elapsed_ms,
            audio_duration_s=info.duration_s,
        )
