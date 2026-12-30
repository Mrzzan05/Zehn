package com.zehn.app.data

import android.content.Context

data class ClientSettings(
    val serverUrl: String = DEFAULT_SERVER_URL,
    val model: String = DEFAULT_MODEL,
    val llmBaseUrl: String = DEFAULT_LLM_BASE_URL,
    val apiKey: String = "",
    val classifyEnabled: Boolean = false,
    val voiceProvider: String = VOICE_PROVIDER_AUTO,
    val voiceLanguage: String = VOICE_LANGUAGE_FA,
    val whisperModel: String = DEFAULT_WHISPER_MODEL,
    val noiseReductionEnabled: Boolean = true,
    val previewBeforeCommit: Boolean = true,
    val developerMode: Boolean = false,
    val selfEntityName: String = "",
    val onboardingCompleted: Boolean = false,
) {
    companion object {
        const val DEFAULT_SERVER_URL = "http://127.0.0.1:8000"
        const val DEFAULT_MODEL = "gemma3:4b"
        const val DEFAULT_LLM_BASE_URL = "http://127.0.0.1:11434/v1"
        const val GEMINI_OPENAI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/openai"
        const val GEMINI_FLASH_MODEL = "gemini-2.5-flash"
        const val GEMINI_FLASH_LITE_MODEL = "gemini-2.5-flash-lite"

        const val VOICE_PROVIDER_AUTO = "auto"
        const val VOICE_PROVIDER_WHISPER = "faster-whisper"
        const val VOICE_PROVIDER_GEMINI = "gemini"
        const val VOICE_PROVIDER_ANDROID = "android-speech"
        const val VOICE_PROVIDER_TINYASR = "tinyasr"

        const val VOICE_LANGUAGE_AUTO = "auto"
        const val VOICE_LANGUAGE_FA = "fa"
        const val VOICE_LANGUAGE_EN = "en"

        const val DEFAULT_WHISPER_MODEL = "small"
        const val EXPECTED_MIN_API_VERSION = "0.7.0"
    }
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("zehn_client_settings", Context.MODE_PRIVATE)

    fun load(): ClientSettings = ClientSettings(
        serverUrl = prefs.getString("server_url", ClientSettings.DEFAULT_SERVER_URL)
            ?: ClientSettings.DEFAULT_SERVER_URL,
        model = prefs.getString("model", ClientSettings.DEFAULT_MODEL)
            ?: ClientSettings.DEFAULT_MODEL,
        llmBaseUrl = prefs.getString("llm_base_url", ClientSettings.DEFAULT_LLM_BASE_URL)
            ?: ClientSettings.DEFAULT_LLM_BASE_URL,
        apiKey = prefs.getString("api_key", "") ?: "",
        classifyEnabled = prefs.getBoolean("classify_enabled", false),
        voiceProvider = prefs.getString("voice_provider", ClientSettings.VOICE_PROVIDER_AUTO)
            ?: ClientSettings.VOICE_PROVIDER_AUTO,
        voiceLanguage = prefs.getString("voice_language", ClientSettings.VOICE_LANGUAGE_FA)
            ?: ClientSettings.VOICE_LANGUAGE_FA,
        whisperModel = prefs.getString("whisper_model", ClientSettings.DEFAULT_WHISPER_MODEL)
            ?: ClientSettings.DEFAULT_WHISPER_MODEL,
        noiseReductionEnabled = prefs.getBoolean("noise_reduction_enabled", true),
        previewBeforeCommit = prefs.getBoolean("preview_before_commit", true),
        developerMode = prefs.getBoolean("developer_mode", false),
        selfEntityName = prefs.getString("self_entity_name", "") ?: "",
        onboardingCompleted = prefs.getBoolean("onboarding_completed", false),
    )

    fun save(settings: ClientSettings) {
        prefs.edit()
            .putString("server_url", normalizeServerUrl(settings.serverUrl))
            .putString("model", settings.model.trim().ifEmpty { ClientSettings.DEFAULT_MODEL })
            .putString(
                "llm_base_url",
                settings.llmBaseUrl.trim().ifEmpty { ClientSettings.DEFAULT_LLM_BASE_URL },
            )
            .putString("api_key", settings.apiKey.trim())
            .putBoolean("classify_enabled", settings.classifyEnabled)
            .putString(
                "voice_provider",
                settings.voiceProvider.trim().ifEmpty { ClientSettings.VOICE_PROVIDER_AUTO },
            )
            .putString(
                "voice_language",
                settings.voiceLanguage.trim().ifEmpty { ClientSettings.VOICE_LANGUAGE_FA },
            )
            .putString(
                "whisper_model",
                settings.whisperModel.trim().ifEmpty { ClientSettings.DEFAULT_WHISPER_MODEL },
            )
            .putBoolean("noise_reduction_enabled", settings.noiseReductionEnabled)
            .putBoolean("preview_before_commit", settings.previewBeforeCommit)
            .putBoolean("developer_mode", settings.developerMode)
            .putString("self_entity_name", settings.selfEntityName.trim())
            .putBoolean("onboarding_completed", settings.onboardingCompleted)
            .apply()
    }

    fun loadRecentSearches(): List<String> {
        val raw = prefs.getString("recent_searches", "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split("\n").map { it.trim() }.filter { it.isNotEmpty() }.take(8)
    }

    fun saveRecentSearches(queries: List<String>) {
        val clean = queries.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(8)
        prefs.edit().putString("recent_searches", clean.joinToString("\n")).apply()
    }
}

fun normalizeServerUrl(raw: String): String {
    val trimmed = raw.trim().trimEnd('/')
    if (trimmed.isEmpty()) return ClientSettings.DEFAULT_SERVER_URL
    return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
        trimmed
    } else {
        "http://$trimmed"
    }
}
