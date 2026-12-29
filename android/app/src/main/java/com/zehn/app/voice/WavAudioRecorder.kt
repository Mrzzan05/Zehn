package com.zehn.app.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class RecordedWav(
    val wavBytes: ByteArray,
    val durationMs: Long,
    val hardwareNoiseSuppressorActive: Boolean,
)

/**
 * Pure-JVM RIFF PCM-16 WAV encoder (16 kHz mono by default) so Android can
 * upload standards-compliant WAV directly to faster-whisper / Gemini Audio
 * without requiring ffmpeg on the server.
 */
fun encodePcm16AsWav(
    pcmBytes: ByteArray,
    sampleRate: Int = 16_000,
    channels: Int = 1,
    bitsPerSample: Int = 16,
): ByteArray {
    val byteRate = sampleRate * channels * (bitsPerSample / 8)
    val blockAlign = channels * (bitsPerSample / 8)
    val dataSize = pcmBytes.size
    val chunkSize = 36 + dataSize

    val out = ByteArray(44 + dataSize)
    val buf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
    buf.put("RIFF".toByteArray(Charsets.US_ASCII))
    buf.putInt(chunkSize)
    buf.put("WAVE".toByteArray(Charsets.US_ASCII))
    buf.put("fmt ".toByteArray(Charsets.US_ASCII))
    buf.putInt(16) // PCM subchunk size
    buf.putShort(1) // AudioFormat = 1 (PCM)
    buf.putShort(channels.toShort())
    buf.putInt(sampleRate)
    buf.putInt(byteRate)
    buf.putShort(blockAlign.toShort())
    buf.putShort(bitsPerSample.toShort())
    buf.put("data".toByteArray(Charsets.US_ASCII))
    buf.putInt(dataSize)
    buf.put(pcmBytes)
    return out
}

/**
 * Computes normalized perceptual speech amplitude in [0f, 1f] from signed
 * 16-bit little-endian PCM samples.
 */
fun computeNormalizedRms(samples: ShortArray, count: Int): Float {
    if (count <= 0) return 0f
    var sumSq = 0.0
    for (i in 0 until count) {
        val norm = samples[i] / 32768.0
        sumSq += norm * norm
    }
    val rms = sqrt(sumSq / count).toFloat()
    // Boost typical conversational speech RMS (~0.02..0.25) smoothly into [0, 1].
    return min(1f, rms * 4.2f)
}

/**
 * Native 16 kHz mono 16-bit PCM WAV recorder using Android AudioRecord with
 * VOICE_RECOGNITION source and hardware NoiseSuppressor / AcousticEchoCanceler
 * when available on the device.
 */
class WavAudioRecorder(
    private val sampleRate: Int = 16_000,
    private val waveformBarsCount: Int = 28,
) {
    private var audioRecord: AudioRecord? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var captureJob: Job? = null
    private var pcmStream: ByteArrayOutputStream? = null
    private var startedAtMs: Long = 0L
    private var hwNoiseSuppressorActive: Boolean = false

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    private val _waveform = MutableStateFlow(List(waveformBarsCount) { 0.08f })
    val waveform: StateFlow<List<Float>> = _waveform.asStateFlow()

    private val _elapsedMs = MutableStateFlow(0L)
    val elapsedMs: StateFlow<Long> = _elapsedMs.asStateFlow()

    @SuppressLint("MissingPermission")
    fun start(scope: CoroutineScope): Result<Boolean> {
        if (_isRecording.value) return Result.success(hwNoiseSuppressorActive)

        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) {
            return Result.failure(IllegalStateException("AudioRecord buffer initialization failed ($minBuf)"))
        }
        val bufferSize = maxOf(minBuf * 2, sampleRate / 5 * 2) // >= 200ms buffer

        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
            )
        } catch (e: Exception) {
            return Result.failure(e)
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return Result.failure(IllegalStateException("Microphone AudioRecord failed to initialize"))
        }

        hwNoiseSuppressorActive = false
        runCatching {
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(recorder.audioSessionId)?.apply {
                    enabled = true
                    hwNoiseSuppressorActive = enabled
                }
            }
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(recorder.audioSessionId)?.apply {
                    enabled = true
                }
            }
        }

        val stream = ByteArrayOutputStream(sampleRate * 2 * 10)
        pcmStream = stream
        audioRecord = recorder
        startedAtMs = System.currentTimeMillis()
        _elapsedMs.value = 0L
        _amplitude.value = 0f
        _waveform.value = List(waveformBarsCount) { 0.08f }
        _isRecording.value = true

        recorder.startRecording()
        captureJob = scope.launch(Dispatchers.IO) {
            val shortBuf = ShortArray(sampleRate / 25) // 40ms frames -> 25 Hz UI update
            val byteBuf = ByteArray(shortBuf.size * 2)
            var smoothed = 0f
            try {
                while (isActive && _isRecording.value) {
                    val read = recorder.read(shortBuf, 0, shortBuf.size)
                    if (read > 0) {
                        for (i in 0 until read) {
                            val s = shortBuf[i].toInt()
                            byteBuf[i * 2] = (s and 0xFF).toByte()
                            byteBuf[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
                        }
                        synchronized(stream) {
                            stream.write(byteBuf, 0, read * 2)
                        }
                        val rms = computeNormalizedRms(shortBuf, read)
                        smoothed = smoothed * 0.45f + rms * 0.55f
                        _amplitude.value = smoothed
                        val prev = _waveform.value
                        _waveform.value = prev.drop(1) + maxOf(0.08f, smoothed)
                        _elapsedMs.value = System.currentTimeMillis() - startedAtMs
                    }
                }
            } catch (_: Exception) {
                // Stop safely on recorder release.
            }
        }
        return Result.success(hwNoiseSuppressorActive)
    }

    suspend fun stop(): RecordedWav? {
        if (!_isRecording.value && audioRecord == null) return null
        _isRecording.value = false
        val duration = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
        val job = captureJob
        captureJob = null

        runCatching { audioRecord?.stop() }
        job?.join()
        releaseHardware()

        val pcmBytes = pcmStream?.let { stream ->
            synchronized(stream) { stream.toByteArray() }
        } ?: ByteArray(0)
        pcmStream = null
        _amplitude.value = 0f
        if (pcmBytes.isEmpty()) return null

        return RecordedWav(
            wavBytes = encodePcm16AsWav(pcmBytes, sampleRate = sampleRate),
            durationMs = duration,
            hardwareNoiseSuppressorActive = hwNoiseSuppressorActive,
        )
    }

    fun cancel() {
        _isRecording.value = false
        captureJob?.cancel()
        captureJob = null
        runCatching { audioRecord?.stop() }
        releaseHardware()
        pcmStream = null
        _amplitude.value = 0f
        _elapsedMs.value = 0L
        _waveform.value = List(waveformBarsCount) { 0.08f }
    }

    private fun releaseHardware() {
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
        runCatching { echoCanceler?.release() }
        echoCanceler = null
        runCatching { audioRecord?.release() }
        audioRecord = null
    }
}
