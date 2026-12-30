"""
tests/voice/test_voice_service.py

Unit, architectural boundary, DSP WAV preprocessing, provider-routing, and
security tests for Zehn's pluggable ``voice/`` STT subsystem.
"""

import ast
from http.server import BaseHTTPRequestHandler, HTTPServer
import json
from pathlib import Path
import threading

import pytest

from voice import (
    GeminiAudioProvider,
    STTInvalidAudio,
    STTProviderUnavailable,
    TinyASRProvider,
    TranscriptionResult,
    VoiceService,
    inspect_wav,
    make_sine_wav,
    preprocess_wav,
)

VOICE_DIR = Path(__file__).resolve().parents[2] / "voice"


def _imported_modules(path: Path) -> set[str]:
    tree = ast.parse(path.read_text(encoding="utf-8"))
    modules: set[str] = set()
    for node in ast.walk(tree):
        if isinstance(node, ast.Import):
            modules.update(alias.name for alias in node.names)
        elif isinstance(node, ast.ImportFrom) and node.module:
            modules.add(node.module)
    return modules


class _StubSTTProvider:
    def __init__(
        self,
        name: str,
        *,
        available: bool = True,
        text: str = "امروز با علی جلسه داشتم",
        fail_with: Exception | None = None,
    ) -> None:
        self.name = name
        self._available = available
        self._text = text
        self._fail_with = fail_with
        self.calls: list[dict] = []

    def is_available(self) -> bool:
        return self._available

    def transcribe(self, wav_bytes: bytes, *, language=None, prompt=None) -> TranscriptionResult:
        self.calls.append({"size": len(wav_bytes), "language": language, "prompt": prompt})
        if self._fail_with is not None:
            raise self._fail_with
        return TranscriptionResult(
            text=self._text,
            language=language or "fa",
            language_probability=0.97,
            provider_used=self.name,
            model=f"{self.name}/stub",
            stt_ms=42.5,
            audio_duration_s=0.6,
        )


def test_voice_package_is_strictly_isolated_from_reality_core():
    forbidden = ("sqlite3", "reality")
    offenders: list[str] = []
    for py_file in sorted(VOICE_DIR.glob("*.py")):
        for mod in _imported_modules(py_file):
            if any(mod == f or mod.startswith(f + ".") for f in forbidden):
                offenders.append(f"{py_file.name}:{mod}")
    assert offenders == []


def test_wav_validation_and_dsp_noise_cleanup():
    wav = make_sine_wav(duration_s=0.8, freq_hz=440.0, amplitude=0.2)
    info = inspect_wav(wav)
    assert info.sample_rate == 16_000
    assert info.channels == 1
    assert info.sample_width == 2
    assert 0.79 <= info.duration_s <= 0.81
    assert info.peak_amplitude > 0.15

    cleaned, orig_info, noise_reduced = preprocess_wav(wav, enable_noise_reduction=True)
    assert noise_reduced is True
    assert orig_info.duration_s == info.duration_s
    cleaned_info = inspect_wav(cleaned)
    assert cleaned_info.channels == 1
    assert cleaned_info.peak_amplitude >= info.peak_amplitude

    with pytest.raises(STTInvalidAudio):
        inspect_wav(b"")
    with pytest.raises(STTInvalidAudio):
        inspect_wav(b"not-a-valid-wav")
    with pytest.raises(STTInvalidAudio):
        inspect_wav(make_sine_wav(duration_s=0.05))


def test_auto_routing_prefers_gemini_when_available_and_falls_back_transparently():
    wav = make_sine_wav(duration_s=0.6)
    gemini_ok = _StubSTTProvider("gemini", available=True, text="متن از جمینای")
    whisper_ok = _StubSTTProvider("faster-whisper", available=True, text="متن از ویسپر")

    svc = VoiceService(providers={"gemini": gemini_ok, "faster-whisper": whisper_ok})
    res = svc.transcribe(wav, provider="auto", language="fa")
    assert res.provider_used == "gemini"
    assert res.text == "متن از جمینای"
    assert res.fallback_reason is None
    assert res.noise_reduced is True
    assert len(gemini_ok.calls) == 1
    assert len(whisper_ok.calls) == 0

    # When Gemini fails at runtime, Auto transparently falls back to LocalWhisperProvider.
    gemini_down = _StubSTTProvider(
        "gemini",
        available=True,
        fail_with=STTProviderUnavailable("Gemini Audio unreachable: URLError"),
    )
    whisper_fallback = _StubSTTProvider("faster-whisper", available=True, text="متن آفلاین ویسپر")
    svc_fb = VoiceService(providers={"gemini": gemini_down, "faster-whisper": whisper_fallback})
    res_fb = svc_fb.transcribe(wav, provider="auto", language="auto")
    assert res_fb.provider_used == "faster-whisper"
    assert res_fb.text == "متن آفلاین ویسپر"
    assert res_fb.fallback_reason is not None
    assert "gemini failed" in res_fb.fallback_reason
    assert len(res_fb.raw_attempts) == 2
    assert res_fb.raw_attempts[0]["status"] == "failed"
    assert res_fb.raw_attempts[1]["status"] == "ok"


def test_explicit_provider_pinning_does_not_silently_switch():
    wav = make_sine_wav(duration_s=0.6)
    gemini_down = _StubSTTProvider(
        "gemini",
        available=False,
        fail_with=STTProviderUnavailable("missing key"),
    )
    whisper_ok = _StubSTTProvider("faster-whisper", available=True, text="ok")
    svc = VoiceService(providers={"gemini": gemini_down, "faster-whisper": whisper_ok})

    with pytest.raises(STTProviderUnavailable):
        svc.transcribe(wav, provider="gemini")
    assert len(whisper_ok.calls) == 0

    with pytest.raises(STTProviderUnavailable):
        svc.transcribe(wav, provider="nonexistent-engine")


def test_tinyasr_experimental_provider_fails_cleanly_when_uninstalled():
    tiny = TinyASRProvider()
    if not tiny.is_available():
        with pytest.raises(STTProviderUnavailable, match="tinyasr"):
            tiny.transcribe(make_sine_wav(duration_s=0.5))


def test_gemini_audio_provider_sends_key_in_header_and_never_leaks_secret():
    captured: dict = {}
    secret = "TEST-GEMINI-AUDIO-SECRET-KEY"

    class _Handler(BaseHTTPRequestHandler):
        def do_POST(self):
            length = int(self.headers.get("Content-Length", "0"))
            captured["path"] = self.path
            captured["header_key"] = self.headers.get("x-goog-api-key")
            captured["body"] = json.loads(self.rfile.read(length).decode("utf-8"))
            resp = json.dumps(
                {"candidates": [{"content": {"parts": [{"text": "امروز با متین رفتیم کافه"}]}}]}
            ).encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(resp)))
            self.end_headers()
            self.wfile.write(resp)

        def log_message(self, format, *args):
            return

    server = HTTPServer(("127.0.0.1", 0), _Handler)
    port = server.server_address[1]
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    try:
        provider = GeminiAudioProvider(
            api_key=secret,
            model="gemini-2.5-flash",
            base_url=f"http://127.0.0.1:{port}/v1beta",
        )
        res = provider.transcribe(make_sine_wav(duration_s=0.5), language="fa")
    finally:
        server.shutdown()
        server.server_close()

    assert res.text == "امروز با متین رفتیم کافه"
    assert res.provider_used == "gemini"
    assert captured["header_key"] == secret
    assert secret not in captured["path"]
    assert captured["body"]["contents"][0]["parts"][1]["inline_data"]["mime_type"] == "audio/wav"


def test_persian_transcript_normalization_fixes_arabic_whisper_glyphs():
    from voice.local_whisper import normalize_persian_transcript

    raw = "سلام اسمي   أحمد أست و در شر\u0643ت آ\u0643مه كار می\u200cكند"
    cleaned = normalize_persian_transcript(raw)
    assert cleaned == "سلام اسمی احمد است و در شرکت آکمه کار می\u200cکند"
