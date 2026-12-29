package com.zehn.app.data

import android.content.Context

data class ClientSettings(
    val serverUrl: String = DEFAULT_SERVER_URL,
    val model: String = DEFAULT_MODEL,
    val llmBaseUrl: String = DEFAULT_LLM_BASE_URL,
    val classifyEnabled: Boolean = false,
) {
    companion object {
        const val DEFAULT_SERVER_URL = "http://127.0.0.1:8000"
        const val DEFAULT_MODEL = "gemma3:4b"
        const val DEFAULT_LLM_BASE_URL = "http://127.0.0.1:11434/v1"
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
        classifyEnabled = prefs.getBoolean("classify_enabled", false),
    )

    fun save(settings: ClientSettings) {
        prefs.edit()
            .putString("server_url", normalizeServerUrl(settings.serverUrl))
            .putString("model", settings.model.trim().ifEmpty { ClientSettings.DEFAULT_MODEL })
            .putString(
                "llm_base_url",
                settings.llmBaseUrl.trim().ifEmpty { ClientSettings.DEFAULT_LLM_BASE_URL },
            )
            .putBoolean("classify_enabled", settings.classifyEnabled)
            .apply()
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
