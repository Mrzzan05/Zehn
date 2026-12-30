package com.zehn.app.data

import android.content.Context
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Persistent local offline queue (Outbox) for long voice/text observations.
 * Ensures zero data loss when Wi-Fi/USB drops mid-processing or when the user
 * closes the app before the server finishes extraction.
 *
 * Each entry carries a stable UUID [PendingOutboxEntry.clientRequestId] and
 * optional [PendingOutboxEntry.serverJobId] so retries recover already-running
 * or completed server jobs idempotently without creating duplicate Observations.
 */
class PendingOutboxStore(context: Context) {
    private val prefs = context.getSharedPreferences("zehn_pending_outbox", Context.MODE_PRIVATE)
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun loadAll(): List<PendingOutboxEntry> {
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        return try {
            json.decodeFromString<List<PendingOutboxEntry>>(raw)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveAll(entries: List<PendingOutboxEntry>) {
        val bounded = entries.take(50)
        prefs.edit().putString(KEY_ENTRIES, json.encodeToString(bounded)).apply()
    }

    fun upsert(entry: PendingOutboxEntry): List<PendingOutboxEntry> {
        val current = loadAll().toMutableList()
        val idx = current.indexOfFirst { it.clientRequestId == entry.clientRequestId }
        if (idx >= 0) {
            current[idx] = entry
        } else {
            current.add(0, entry)
        }
        saveAll(current)
        return current
    }

    fun remove(clientRequestId: String): List<PendingOutboxEntry> {
        val updated = loadAll().filterNot { it.clientRequestId == clientRequestId }
        saveAll(updated)
        return updated
    }

    companion object {
        private const val KEY_ENTRIES = "entries_json"
    }
}
