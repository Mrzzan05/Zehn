package com.zehn.app.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlin.math.max
import kotlin.math.min

/**
 * Native on-device Android SpeechRecognizer wrapper.
 * Acts as both an explicit voice provider ("android-speech") and the third
 * fallback tier of Zehn's Auto voice policy whenever the Zehn server is
 * unreachable from the phone.
 */
class AndroidSpeechFallback(private val context: Context) {
    private var recognizer: SpeechRecognizer? = null
    private var startedAtMs: Long = 0L

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun start(
        language: String = "auto",
        onRmsChanged: (Float) -> Unit,
        onPartial: (String) -> Unit,
        onFinal: (text: String, elapsedMs: Double) -> Unit,
        onError: (String) -> Unit,
    ) {
        stop()
        if (!isAvailable()) {
            onError("سرویس تشخیص گفتار اندروید روی این دستگاه در دسترس نیست.")
            return
        }

        val localeTag = when (language.lowercase()) {
            "en" -> "en-US"
            else -> "fa-IR"
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

        startedAtMs = System.currentTimeMillis()
        val sr = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = sr
        sr.setRecognitionListener(
            object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit

                override fun onRmsChanged(rmsdB: Float) {
                    // Android RMS dB typically ranges ~ -2f..10f.
                    val normalized = min(1f, max(0.08f, (rmsdB + 2f) / 12f))
                    onRmsChanged(normalized)
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                    if (!partial.isNullOrEmpty()) {
                        onPartial(partial)
                    }
                }

                override fun onResults(results: Bundle?) {
                    val text = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    val elapsed = (System.currentTimeMillis() - startedAtMs).toDouble()
                    stop()
                    if (text.isEmpty()) {
                        onError("گفتاری تشخیص داده نشد. دوباره تلاش کنید.")
                    } else {
                        onFinal(text, elapsed)
                    }
                }

                override fun onError(error: Int) {
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_AUDIO -> "خطای ضبط میکروفون اندروید"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "دسترسی میکروفون داده نشده است"
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "خطای شبکه در تشخیص گفتار اندروید"
                        SpeechRecognizer.ERROR_NO_MATCH -> "گفتاری تشخیص داده نشد"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "صدایی شنیده نشد"
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "موتور تشخیص گفتار مشغول است"
                        else -> "خطای تشخیص گفتار اندروید (کد $error)"
                    }
                    stop()
                    onError(msg)
                }
            },
        )
        sr.startListening(intent)
    }

    fun stopListeningOnly() {
        runCatching { recognizer?.stopListening() }
    }

    fun stop() {
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }
}
