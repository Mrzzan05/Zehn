"""
voice/__init__.py

Pluggable Speech-to-Text (STT) subsystem for Zehn v2.
Strictly isolated from ``reality/`` — outputs raw text transcripts only.
"""

from voice.contracts import (
    STTError,
    STTInvalidAudio,
    STTProvider,
    STTProviderUnavailable,
    TranscriptionResult,
)
from voice.gemini_audio import DEFAULT_GEMINI_AUDIO_MODEL, GeminiAudioProvider
from voice.local_whisper import DEFAULT_WHISPER_MODEL, LocalWhisperProvider
from voice.service import SUPPORTED_VOICE_PROVIDERS, VoiceService
from voice.tinyasr_provider import TinyASRProvider
from voice.wav_utils import WavInfo, inspect_wav, make_sine_wav, preprocess_wav

__all__ = [
    "DEFAULT_GEMINI_AUDIO_MODEL",
    "DEFAULT_WHISPER_MODEL",
    "SUPPORTED_VOICE_PROVIDERS",
    "STTError",
    "STTInvalidAudio",
    "STTProvider",
    "STTProviderUnavailable",
    "TranscriptionResult",
    "VoiceService",
    "LocalWhisperProvider",
    "GeminiAudioProvider",
    "TinyASRProvider",
    "WavInfo",
    "inspect_wav",
    "make_sine_wav",
    "preprocess_wav",
]
