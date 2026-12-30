"""
voice/local_whisper.py

Local offline STT provider built on ``faster-whisper`` (CTranslate2).

Hardware optimization for Zehn (RTX 4050 6 GB + 16 GB RAM):
  * Defaults to ``device="cpu"`` and ``compute_type="int8"`` so local STT
    runs comfortably in system RAM without competing with Ollama (gemma3:4b /
    qwen3:4b) for 6 GB VRAM.
  * Caches loaded WhisperModel instances in a thread-safe process cache so
    subsequent voice observations transcribe in ~1-3 seconds without reloading.
  * Enables ``vad_filter=True`` for Silero VAD noise suppression.
"""

import importlib.util
import threading
import time
from typing import Any

from voice.contracts import STTProviderUnavailable, TranscriptionResult
from voice.wav_utils import inspect_wav, wav_to_float32_16k

_MODEL_LOCK = threading.Lock()
_MODEL_CACHE: dict[tuple[str, str, str], Any] = {}

DEFAULT_WHISPER_MODEL = "small"
ALLOWED_WHISPER_MODELS = frozenset(
    {"tiny", "base", "small", "medium", "large-v3", "large-v3-turbo"}
)

_PERSIAN_SCRIPT_PROMPT = "سلام، متن فارسی روزمره با خط و املای فارسی استاندارد."

_ARABIC_TO_PERSIAN_TABLE = str.maketrans(
    {
        "\u064a": "\u06cc",  # ي -> ی
        "\u0643": "\u06a9",  # ك -> ک
        "\u0623": "\u0627",  # أ -> ا
        "\u0625": "\u0627",  # إ -> ا
        "\u0629": "\u0647",  # ة -> ه
    }
)


def normalize_persian_transcript(text: str) -> str:
    """Normalize stray Arabic glyphs emitted by multilingual Whisper into standard Persian."""
    return " ".join(text.translate(_ARABIC_TO_PERSIAN_TABLE).split()).strip()


def _load_whisper_model(model_size: str, device: str, compute_type: str) -> Any:
    key = (model_size, device, compute_type)
    with _MODEL_LOCK:
        cached = _MODEL_CACHE.get(key)
        if cached is not None:
            return cached
        try:
            from faster_whisper import WhisperModel
        except ImportError as exc:
            raise STTProviderUnavailable(
                "faster-whisper is not installed. Run: py -3.14 -m pip install faster-whisper"
            ) from exc
        try:
            model = WhisperModel(model_size, device=device, compute_type=compute_type)
        except Exception as exc:
            raise STTProviderUnavailable(
                f"Failed to load faster-whisper model '{model_size}': {type(exc).__name__}: {exc}"
            ) from exc
        _MODEL_CACHE[key] = model
        return model


class LocalWhisperProvider:
    """Offline local Whisper provider using faster-whisper + int8 CPU inference."""

    name = "faster-whisper"

    def __init__(
        self,
        *,
        model_size: str = DEFAULT_WHISPER_MODEL,
        device: str = "cpu",
        compute_type: str = "int8",
        beam_size: int = 5,
        vad_filter: bool = True,
    ) -> None:
        clean_size = (model_size or DEFAULT_WHISPER_MODEL).strip().lower()
        if clean_size not in ALLOWED_WHISPER_MODELS:
            clean_size = DEFAULT_WHISPER_MODEL
        self.model_size = clean_size
        self.device = device
        self.compute_type = compute_type
        self.beam_size = beam_size
        self.vad_filter = vad_filter

    def is_available(self) -> bool:
        return importlib.util.find_spec("faster_whisper") is not None

    def transcribe(
        self,
        wav_bytes: bytes,
        *,
        language: str | None = None,
        prompt: str | None = None,
    ) -> TranscriptionResult:
        info = inspect_wav(wav_bytes)
        t0 = time.perf_counter()
        model = _load_whisper_model(self.model_size, self.device, self.compute_type)
        audio = wav_to_float32_16k(wav_bytes)

        lang = language.strip().lower() if language and language.strip().lower() != "auto" else None
        effective_prompt = prompt if prompt is not None else (_PERSIAN_SCRIPT_PROMPT if lang == "fa" else None)
        try:
            segments, meta = model.transcribe(
                audio,
                language=lang,
                beam_size=self.beam_size,
                vad_filter=self.vad_filter,
                condition_on_previous_text=False,
                initial_prompt=effective_prompt,
            )
            parts = [seg.text.strip() for seg in segments if seg.text and seg.text.strip()]
            text = " ".join(parts).strip()
        except Exception as exc:
            raise STTProviderUnavailable(
                f"faster-whisper transcription failed: {type(exc).__name__}: {exc}"
            ) from exc

        elapsed_ms = round((time.perf_counter() - t0) * 1000.0, 1)
        detected_lang = getattr(meta, "language", lang)
        if lang == "fa" or detected_lang == "fa":
            text = normalize_persian_transcript(text)
        lang_prob = getattr(meta, "language_probability", None)
        return TranscriptionResult(
            text=text,
            language=detected_lang,
            language_probability=round(float(lang_prob), 3) if lang_prob is not None else None,
            provider_used=self.name,
            model=f"faster-whisper/{self.model_size}",
            stt_ms=elapsed_ms,
            audio_duration_s=info.duration_s,
        )
