"""
voice/gemini_audio.py

Cloud Speech-to-Text provider using the official Google Gemini REST API
(``generateContent`` with inline ``audio/wav``).

Security & Reliability:
  * Passes the API key strictly in the ``x-goog-api-key`` HTTP header (NEVER
    in query parameters) so credentials can never leak into URL logs or errors.
  * Instructs Gemini to output ONLY verbatim spoken text (no translation, no
    commentary, preserving mixed Persian/English code-switching).
  * Uses Python stdlib ``urllib.request`` so zero extra cloud SDKs are needed.
"""

import base64
import json
import os
import time
import urllib.error
import urllib.request

from voice.contracts import STTProviderUnavailable, TranscriptionResult
from voice.wav_utils import inspect_wav

DEFAULT_GEMINI_AUDIO_MODEL = "gemini-2.5-flash"
GEMINI_REST_BASE = "https://generativelanguage.googleapis.com/v1beta"

_TRANSCRIBE_INSTRUCTION = (
    "Transcribe the spoken audio verbatim in its original language "
    "(Persian/Farsi or English, preserving natural mixed code-switching). "
    "Do NOT translate, do NOT summarize, do NOT add explanations or quotes. "
    "Output ONLY the exact spoken transcript text. "
    "If the audio contains only silence or noise with no speech, return an empty string."
)


class GeminiAudioProvider:
    """Cloud STT provider backed by Gemini multimodal audio understanding."""

    name = "gemini"

    def __init__(
        self,
        *,
        api_key: str | None = None,
        model: str = DEFAULT_GEMINI_AUDIO_MODEL,
        timeout: float = 45.0,
        base_url: str = GEMINI_REST_BASE,
    ) -> None:
        resolved = (
            (api_key or "").strip()
            or (os.environ.get("GEMINI_API_KEY") or "").strip()
            or (os.environ.get("ZEHN_LLM_API_KEY") or "").strip()
        )
        self._api_key = resolved or None
        self.model = (model or DEFAULT_GEMINI_AUDIO_MODEL).strip()
        self.timeout = timeout
        self.base_url = base_url.rstrip("/")

    def is_available(self) -> bool:
        return bool(self._api_key)

    def transcribe(
        self,
        wav_bytes: bytes,
        *,
        language: str | None = None,
        prompt: str | None = None,
    ) -> TranscriptionResult:
        if not self._api_key:
            raise STTProviderUnavailable(
                "Gemini API key is not configured (set GEMINI_API_KEY or pass api_key)."
            )

        info = inspect_wav(wav_bytes)
        t0 = time.perf_counter()

        instruction = _TRANSCRIBE_INSTRUCTION
        lang = language.strip().lower() if language and language.strip().lower() != "auto" else None
        if lang == "fa":
            instruction += " Primary expected language: Persian (Farsi)."
        elif lang == "en":
            instruction += " Primary expected language: English."
        if prompt:
            instruction += f" Context hint: {prompt.strip()}"

        payload = {
            "contents": [
                {
                    "parts": [
                        {"text": instruction},
                        {
                            "inline_data": {
                                "mime_type": "audio/wav",
                                "data": base64.b64encode(wav_bytes).decode("ascii"),
                            }
                        },
                    ]
                }
            ],
            "generationConfig": {
                "temperature": 0.0,
            },
        }

        url = f"{self.base_url}/models/{self.model}:generateContent"
        req = urllib.request.Request(
            url=url,
            data=json.dumps(payload).encode("utf-8"),
            headers={
                "Content-Type": "application/json",
                "x-goog-api-key": self._api_key,
            },
            method="POST",
        )

        try:
            with urllib.request.urlopen(req, timeout=self.timeout) as resp:
                raw_body = resp.read().decode("utf-8", errors="replace")
        except urllib.error.HTTPError as exc:
            err_body = ""
            try:
                err_body = exc.read().decode("utf-8", errors="replace")[:200]
            except Exception:
                pass
            raise STTProviderUnavailable(
                f"Gemini Audio HTTP {exc.code}: {err_body or exc.reason}"
            ) from exc
        except (urllib.error.URLError, TimeoutError, OSError) as exc:
            raise STTProviderUnavailable(
                f"Gemini Audio unreachable: {type(exc).__name__}"
            ) from exc

        try:
            parsed = json.loads(raw_body)
            candidates = parsed.get("candidates") or []
            parts = candidates[0]["content"]["parts"] if candidates else []
            text = " ".join(
                str(p.get("text", "")).strip() for p in parts if isinstance(p, dict) and p.get("text")
            ).strip()
        except (ValueError, KeyError, IndexError, TypeError) as exc:
            raise STTProviderUnavailable(
                f"Gemini Audio returned unexpected JSON shape: {type(exc).__name__}"
            ) from exc

        elapsed_ms = round((time.perf_counter() - t0) * 1000.0, 1)
        return TranscriptionResult(
            text=text,
            language=lang,
            language_probability=None,
            provider_used=self.name,
            model=self.model,
            stt_ms=elapsed_ms,
            audio_duration_s=info.duration_s,
        )
