package com.zehn.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Extracts clean human-readable error message from FastAPI JSON error bodies
 * like `{"detail": "..."}` so UI banners never display raw JSON braces.
 */
fun extractServerErrorDetail(rawBody: String, fallback: String): String {
    val trimmed = rawBody.trim()
    if (trimmed.isEmpty()) return fallback
    return try {
        val parsed = Json.parseToJsonElement(trimmed)
        if (parsed is JsonObject) {
            val detail = (parsed["detail"] as? JsonPrimitive)?.contentOrNull?.trim()
            if (!detail.isNullOrEmpty()) return detail
        }
        trimmed.take(220)
    } catch (_: Exception) {
        trimmed.take(220)
    }
}

class ZehnApiException(
    message: String,
    val statusCode: Int? = null,
    cause: Throwable? = null,
) : Exception(message, cause)

class ZehnApiClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
) {
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val wavMediaType = "audio/wav".toMediaType()

    suspend fun getHealth(serverUrl: String): HealthResponse =
        get("${normalizeServerUrl(serverUrl)}/api/health")

    suspend fun getSnapshot(serverUrl: String): SnapshotResponse =
        get("${normalizeServerUrl(serverUrl)}/api/snapshot")

    suspend fun getEntityProfile(serverUrl: String, entityId: Int): EntityProfileDto =
        get("${normalizeServerUrl(serverUrl)}/api/entities/$entityId")

    suspend fun getTrace(serverUrl: String, relationshipId: Int): TraceResponse =
        get("${normalizeServerUrl(serverUrl)}/api/trace/$relationshipId")

    suspend fun search(serverUrl: String, query: String): SearchResponse {
        val base = normalizeServerUrl(serverUrl)
        val url = "$base/api/search".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("q", query)
            ?.build()
            ?: throw ZehnApiException("Invalid server URL: $serverUrl")
        return get(url.toString())
    }

    suspend fun ingest(serverUrl: String, request: IngestRequestDto): IngestResponse {
        val bodyStr = json.encodeToString(request)
        return postJson("${normalizeServerUrl(serverUrl)}/api/ingest", bodyStr)
    }

    suspend fun startAsyncIngest(serverUrl: String, request: IngestRequestDto): AsyncJobStatusDto {
        val bodyStr = json.encodeToString(request)
        return postJson("${normalizeServerUrl(serverUrl)}/api/ingest/async", bodyStr)
    }

    suspend fun getJobStatus(serverUrl: String, jobId: String): AsyncJobStatusDto =
        get("${normalizeServerUrl(serverUrl)}/api/jobs/$jobId")

    suspend fun mergeEntities(
        serverUrl: String,
        sourceEntityId: Int,
        targetEntityId: Int,
        reason: String = "",
    ): MergeResponse {
        val bodyStr = json.encodeToString(
            MergeEntitiesRequestDto(
                sourceEntityId = sourceEntityId,
                targetEntityId = targetEntityId,
                reason = reason,
            ),
        )
        return postJson("${normalizeServerUrl(serverUrl)}/api/entities/merge", bodyStr)
    }

    suspend fun undoMerge(serverUrl: String, mergeId: Int): MergeResponse =
        postJson("${normalizeServerUrl(serverUrl)}/api/entities/merge/$mergeId/undo", "{}")

    suspend fun retractAssertion(
        serverUrl: String,
        assertionId: Int,
        reason: String = "",
    ): RetractResponse {
        val bodyStr = json.encodeToString(RetractAssertionRequestDto(reason = reason))
        return postJson("${normalizeServerUrl(serverUrl)}/api/assertions/$assertionId/retract", bodyStr)
    }

    suspend fun restoreAssertion(serverUrl: String, retractionId: Int): RetractResponse =
        postJson("${normalizeServerUrl(serverUrl)}/api/assertions/retractions/$retractionId/restore", "{}")

    suspend fun previewClassify(
        serverUrl: String,
        request: PreviewClassifyRequestDto,
    ): PreviewClassifyResponse {
        val bodyStr = json.encodeToString(request)
        return postJson("${normalizeServerUrl(serverUrl)}/api/preview/classify", bodyStr)
    }

    suspend fun transcribeVoice(
        serverUrl: String,
        wavBytes: ByteArray,
        provider: String = ClientSettings.VOICE_PROVIDER_AUTO,
        language: String = ClientSettings.VOICE_LANGUAGE_AUTO,
        noiseReduction: Boolean = true,
        whisperModel: String = ClientSettings.DEFAULT_WHISPER_MODEL,
        geminiModel: String = ClientSettings.GEMINI_FLASH_MODEL,
        apiKey: String? = null,
    ): TranscribeResponse = withContext(Dispatchers.IO) {
        val bodyBuilder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                "zehn_observation.wav",
                wavBytes.toRequestBody(wavMediaType),
            )
            .addFormDataPart("provider", provider)
            .addFormDataPart("language", language)
            .addFormDataPart("noise_reduction", noiseReduction.toString())
            .addFormDataPart("whisper_model", whisperModel)
            .addFormDataPart("gemini_model", geminiModel)
        if (!apiKey.isNullOrBlank()) {
            bodyBuilder.addFormDataPart("api_key", apiKey.trim())
        }
        val url = "${normalizeServerUrl(serverUrl)}/api/voice/transcribe"
        val request = try {
            Request.Builder().url(url).post(bodyBuilder.build()).build()
        } catch (e: IllegalArgumentException) {
            throw ZehnApiException("Invalid URL: $url", cause = e)
        }
        executeAndDecode(request)
    }

    suspend fun ingestVoice(
        serverUrl: String,
        wavBytes: ByteArray,
        settings: ClientSettings,
    ): VoiceIngestResponse = withContext(Dispatchers.IO) {
        val bodyBuilder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                "zehn_observation.wav",
                wavBytes.toRequestBody(wavMediaType),
            )
            .addFormDataPart("voice_provider", settings.voiceProvider)
            .addFormDataPart("language", settings.voiceLanguage)
            .addFormDataPart("noise_reduction", settings.noiseReductionEnabled.toString())
            .addFormDataPart("whisper_model", settings.whisperModel)
            .addFormDataPart("mode", "llm")
            .addFormDataPart("model", settings.model)
            .addFormDataPart("base_url", settings.llmBaseUrl)
            .addFormDataPart("classify", settings.classifyEnabled.toString())
        if (settings.apiKey.isNotBlank()) {
            bodyBuilder.addFormDataPart("api_key", settings.apiKey.trim())
        }
        if (settings.selfEntityName.isNotBlank()) {
            bodyBuilder.addFormDataPart("self_entity_name", settings.selfEntityName.trim())
        }
        val url = "${normalizeServerUrl(serverUrl)}/api/ingest/voice"
        val request = try {
            Request.Builder().url(url).post(bodyBuilder.build()).build()
        } catch (e: IllegalArgumentException) {
            throw ZehnApiException("Invalid URL: $url", cause = e)
        }
        executeAndDecode(request)
    }

    suspend fun seedDemo(serverUrl: String, reset: Boolean = true): SnapshotResponse {
        return postJson("${normalizeServerUrl(serverUrl)}/api/demo/seed?reset=$reset", "{}")
    }

    suspend fun getLogs(serverUrl: String, limit: Int = 100): ServerLogsResponse =
        get("${normalizeServerUrl(serverUrl)}/api/logs?limit=$limit")

    suspend fun clearLogs(serverUrl: String) = withContext(Dispatchers.IO) {
        val url = "${normalizeServerUrl(serverUrl)}/api/logs"
        val request = Request.Builder().url(url).delete().build()
        try {
            httpClient.newCall(request).execute().use { /* ignore body */ }
        } catch (_: IOException) {
            // Best-effort clear when online.
        }
    }

    private suspend inline fun <reified T> get(url: String): T = withContext(Dispatchers.IO) {
        val request = try {
            Request.Builder().url(url).get().build()
        } catch (e: IllegalArgumentException) {
            throw ZehnApiException("Invalid URL: $url", cause = e)
        }
        executeAndDecode(request)
    }

    private suspend inline fun <reified T> postJson(url: String, payload: String): T =
        withContext(Dispatchers.IO) {
            val request = try {
                Request.Builder()
                    .url(url)
                    .post(payload.toRequestBody(jsonMediaType))
                    .build()
            } catch (e: IllegalArgumentException) {
                throw ZehnApiException("Invalid URL: $url", cause = e)
            }
            executeAndDecode(request)
        }

    private inline fun <reified T> executeAndDecode(request: Request): T {
        val response = try {
            httpClient.newCall(request).execute()
        } catch (e: IOException) {
            throw ZehnApiException(
                "Cannot reach Zehn server (${e.message ?: "network error"})",
                cause = e,
            )
        }
        response.use { res ->
            val raw = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                val detail = extractServerErrorDetail(raw, res.message.ifBlank { "خطای سرور" })
                throw ZehnApiException(
                    "HTTP ${res.code}: $detail",
                    statusCode = res.code,
                )
            }
            return try {
                json.decodeFromString<T>(raw)
            } catch (e: Exception) {
                throw ZehnApiException(
                    "Unexpected JSON response: ${e.message}",
                    statusCode = res.code,
                    cause = e,
                )
            }
        }
    }

    companion object {
        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(190, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
