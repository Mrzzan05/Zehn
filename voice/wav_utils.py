"""
voice/wav_utils.py

Pure-stdlib PCM WAV validation, lightweight DSP noise cleanup, and float32
conversion. Requires zero external system binaries (no ffmpeg needed for
16-bit PCM WAV recorded by Android AudioRecord or desktop mics).
"""

import array
from dataclasses import dataclass
import io
import math
import sys
import wave

from voice.contracts import STTInvalidAudio

MAX_AUDIO_BYTES = 25 * 1024 * 1024  # 25 MB safety cap
MAX_DURATION_SECONDS = 300.0  # 5 minutes max per single observation
MIN_DURATION_SECONDS = 0.15  # ignore accidental 0ms taps
TARGET_SAMPLE_RATE = 16_000


@dataclass(frozen=True)
class WavInfo:
    """Basic acoustic metadata parsed from a PCM WAV buffer."""

    sample_rate: int
    channels: int
    sample_width: int
    frame_count: int
    duration_s: float
    peak_amplitude: float
    rms_amplitude: float


def _pcm16_samples(raw_frames: bytes, channels: int) -> array.array:
    """Decode little-endian signed 16-bit PCM frames into a mono array('h')."""
    samples = array.array("h")
    samples.frombytes(raw_frames)
    if sys.byteorder != "little":
        samples.byteswap()
    if channels == 1:
        return samples
    mono = array.array("h")
    total_frames = len(samples) // channels
    for i in range(total_frames):
        base = i * channels
        acc = 0
        for ch in range(channels):
            acc += samples[base + ch]
        mono.append(int(acc / channels))
    return mono


def _amplitude_stats(samples: array.array) -> tuple[float, float]:
    if not samples:
        return 0.0, 0.0
    peak = 0
    sq_sum = 0.0
    for s in samples:
        a = abs(s)
        if a > peak:
            peak = a
        norm = s / 32768.0
        sq_sum += norm * norm
    return peak / 32768.0, math.sqrt(sq_sum / len(samples))


def inspect_wav(wav_bytes: bytes) -> WavInfo:
    """Validate WAV header & size bounds and compute amplitude statistics."""
    if not wav_bytes:
        raise STTInvalidAudio("Audio payload is empty.")
    if len(wav_bytes) > MAX_AUDIO_BYTES:
        raise STTInvalidAudio(
            f"Audio payload exceeds {MAX_AUDIO_BYTES // (1024 * 1024)} MB limit."
        )

    try:
        with wave.open(io.BytesIO(wav_bytes), "rb") as wf:
            channels = wf.getnchannels()
            sample_width = wf.getsampwidth()
            sample_rate = wf.getframerate()
            frame_count = wf.getnframes()
            raw_frames = wf.readframes(frame_count)
    except (wave.Error, EOFError, ValueError) as exc:
        raise STTInvalidAudio(f"Invalid WAV file: {exc}") from exc

    if channels not in (1, 2):
        raise STTInvalidAudio(f"Unsupported channel count: {channels} (expected mono or stereo).")
    if sample_width != 2:
        raise STTInvalidAudio(
            f"Unsupported WAV bit depth: {sample_width * 8}-bit (expected 16-bit PCM)."
        )
    if sample_rate < 8000 or sample_rate > 96000:
        raise STTInvalidAudio(f"Unsupported WAV sample rate: {sample_rate} Hz.")
    if frame_count <= 0 or not raw_frames:
        raise STTInvalidAudio("WAV file contains zero audio frames.")

    duration_s = frame_count / float(sample_rate)
    if duration_s < MIN_DURATION_SECONDS:
        raise STTInvalidAudio(
            f"Audio clip is too short ({duration_s:.2f}s; minimum {MIN_DURATION_SECONDS:.2f}s)."
        )
    if duration_s > MAX_DURATION_SECONDS:
        raise STTInvalidAudio(
            f"Audio clip is too long ({duration_s:.1f}s; maximum {MAX_DURATION_SECONDS:.0f}s)."
        )

    mono = _pcm16_samples(raw_frames, channels)
    peak, rms = _amplitude_stats(mono)
    return WavInfo(
        sample_rate=sample_rate,
        channels=channels,
        sample_width=sample_width,
        frame_count=frame_count,
        duration_s=round(duration_s, 3),
        peak_amplitude=round(peak, 4),
        rms_amplitude=round(rms, 4),
    )


def _encode_pcm16_wav(samples: array.array, sample_rate: int) -> bytes:
    out_samples = array.array("h", samples)
    if sys.byteorder != "little":
        out_samples.byteswap()
    buf = io.BytesIO()
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sample_rate)
        wf.writeframes(out_samples.tobytes())
    return buf.getvalue()


def _highpass_and_clean(samples: array.array, sample_rate: int) -> array.array:
    """
    Gentle speech-safe DSP cleanup:
      1. Remove DC offset.
      2. First-order high-pass filter (~80 Hz) to suppress handling rumble & hum.
      3. Trim leading/trailing near-silence while keeping 200ms speech padding.
      4. Gentle peak normalization toward -1.5 dBFS (never amplifies pure silence).
    """
    n = len(samples)
    if n == 0:
        return samples

    mean = sum(samples) / float(n)
    # RC high-pass alpha for ~80 Hz cutoff
    rc = 1.0 / (2.0 * math.pi * 80.0)
    dt = 1.0 / float(sample_rate)
    alpha = rc / (rc + dt)

    filtered: list[float] = [0.0] * n
    prev_x = samples[0] - mean
    prev_y = 0.0
    peak = 0.0
    for i in range(n):
        x = samples[i] - mean
        y = alpha * (prev_y + x - prev_x)
        filtered[i] = y
        ay = abs(y)
        if ay > peak:
            peak = ay
        prev_x = x
        prev_y = y

    # If signal is virtually silent (< -48 dBFS), don't amplify noise floor.
    if peak < 130.0:
        return array.array("h", (max(-32768, min(32767, int(round(v)))) for v in filtered))

    # Trim leading/trailing silence using adaptive 20ms frame RMS threshold.
    frame_len = max(1, int(sample_rate * 0.02))
    gate_thresh = max(180.0, peak * 0.025)
    pad_samples = int(sample_rate * 0.20)

    first_active: int | None = None
    last_active: int | None = None
    for start in range(0, n, frame_len):
        end = min(n, start + frame_len)
        seg = filtered[start:end]
        frame_rms = math.sqrt(sum(v * v for v in seg) / len(seg))
        if frame_rms >= gate_thresh:
            if first_active is None:
                first_active = start
            last_active = end

    if first_active is not None and last_active is not None:
        trim_start = max(0, first_active - pad_samples)
        trim_end = min(n, last_active + pad_samples)
        if (trim_end - trim_start) >= int(sample_rate * MIN_DURATION_SECONDS):
            filtered = filtered[trim_start:trim_end]

    # Peak-normalize gently to ~0.84 full scale (-1.5 dBFS) if quiet.
    target_peak = 27500.0
    gain = min(4.0, target_peak / peak) if peak > 0.0 else 1.0
    if gain < 1.05 and peak <= 31000.0:
        gain = 1.0

    out = array.array("h")
    for v in filtered:
        scaled = int(round(v * gain))
        if scaled > 32767:
            scaled = 32767
        elif scaled < -32768:
            scaled = -32768
        out.append(scaled)
    return out


def preprocess_wav(
    wav_bytes: bytes,
    *,
    enable_noise_reduction: bool = True,
) -> tuple[bytes, WavInfo, bool]:
    """
    Validate WAV bytes and optionally apply mono conversion + speech-safe DSP
    noise cleanup. Returns ``(processed_wav_bytes, original_info, noise_reduced)``.
    """
    info = inspect_wav(wav_bytes)
    if not enable_noise_reduction and info.channels == 1:
        return wav_bytes, info, False

    with wave.open(io.BytesIO(wav_bytes), "rb") as wf:
        raw_frames = wf.readframes(wf.getnframes())
    mono = _pcm16_samples(raw_frames, info.channels)
    cleaned = _highpass_and_clean(mono, info.sample_rate) if enable_noise_reduction else mono
    cleaned_bytes = _encode_pcm16_wav(cleaned, info.sample_rate)
    return cleaned_bytes, info, enable_noise_reduction


def wav_to_float32_16k(wav_bytes: bytes) -> "object":
    """
    Decode mono 16-bit PCM WAV bytes into a 1D numpy float32 array in [-1, 1],
    linearly resampling to 16 kHz if needed. Used to feed faster-whisper
    directly from memory without writing temp files.
    """
    import numpy as np

    with wave.open(io.BytesIO(wav_bytes), "rb") as wf:
        sr = wf.getframerate()
        ch = wf.getnchannels()
        frames = wf.readframes(wf.getnframes())

    pcm = np.frombuffer(frames, dtype="<i2").astype(np.float32) / 32768.0
    if ch > 1:
        pcm = pcm.reshape(-1, ch).mean(axis=1)
    if sr == TARGET_SAMPLE_RATE or pcm.size == 0:
        return pcm

    target_len = max(1, int(round(pcm.size * (TARGET_SAMPLE_RATE / float(sr)))))
    x_old = np.linspace(0.0, 1.0, num=pcm.size, endpoint=False)
    x_new = np.linspace(0.0, 1.0, num=target_len, endpoint=False)
    return np.interp(x_new, x_old, pcm).astype(np.float32)


def make_sine_wav(
    duration_s: float = 0.6,
    freq_hz: float = 440.0,
    sample_rate: int = TARGET_SAMPLE_RATE,
    amplitude: float = 0.25,
) -> bytes:
    """Deterministic synthetic PCM WAV helper for unit tests and diagnostics."""
    count = int(sample_rate * duration_s)
    samples = array.array(
        "h",
        (
            int(32767 * amplitude * math.sin(2.0 * math.pi * freq_hz * i / sample_rate))
            for i in range(count)
        ),
    )
    return _encode_pcm16_wav(samples, sample_rate)
