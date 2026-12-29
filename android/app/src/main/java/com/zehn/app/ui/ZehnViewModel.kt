package com.zehn.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zehn.app.data.ClientSettings
import com.zehn.app.data.EntityCategory
import com.zehn.app.data.EntityProfileDto
import com.zehn.app.data.HealthResponse
import com.zehn.app.data.IngestRequestDto
import com.zehn.app.data.IngestResponse
import com.zehn.app.data.SearchResponse
import com.zehn.app.data.SettingsStore
import com.zehn.app.data.SnapshotResponse
import com.zehn.app.data.TraceResponse
import com.zehn.app.data.ZehnApiClient
import com.zehn.app.data.localSearchSnapshot
import com.zehn.app.data.normalizeServerUrl
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MainTab(val title: String) {
    HOME("Home"),
    REALITY("Reality"),
    TIMELINE("Timeline"),
    SEARCH("Search"),
}

enum class RealitySubTab { DIRECTORY, GRAPH }
enum class TimelineSubTab { OBSERVATIONS, AUDIT, FRAGMENTATION }

enum class ConnectionState { CONNECTING, CONNECTED, OFFLINE }

data class ZehnUiState(
    val settings: ClientSettings = ClientSettings(),
    val connectionState: ConnectionState = ConnectionState.CONNECTING,
    val health: HealthResponse? = null,
    val connectionMessage: String? = null,

    val snapshot: SnapshotResponse = SnapshotResponse(),
    val isRefreshing: Boolean = false,
    val isIngesting: Boolean = false,
    val draftText: String = "",
    val lastIngest: IngestResponse? = null,
    val bannerError: String? = null,
    val voiceStatusMessage: String? = null,

    val activeTab: MainTab = MainTab.HOME,
    val realitySubTab: RealitySubTab = RealitySubTab.DIRECTORY,
    val selectedCategory: EntityCategory? = null,
    val timelineSubTab: TimelineSubTab = TimelineSubTab.OBSERVATIONS,

    val entityBackStack: List<Int> = emptyList(),
    val activeProfile: EntityProfileDto? = null,
    val isLoadingProfile: Boolean = false,

    val activeTrace: TraceResponse? = null,
    val isLoadingTrace: Boolean = false,

    val searchQuery: String = "",
    val searchResults: SearchResponse = SearchResponse(),
    val isSearching: Boolean = false,

    val showSettings: Boolean = false,
) {
    val currentEntityId: Int? get() = entityBackStack.lastOrNull()
}

class ZehnViewModel(application: Application) : AndroidViewModel(application) {
    private val settingsStore = SettingsStore(application)
    private val api = ZehnApiClient()

    private val _ui = MutableStateFlow(ZehnUiState(settings = settingsStore.load()))
    val ui: StateFlow<ZehnUiState> = _ui.asStateFlow()

    private var searchJob: Job? = null

    init {
        refreshAll()
    }

    fun refreshAll() {
        val url = _ui.value.settings.serverUrl
        viewModelScope.launch {
            _ui.update { it.copy(isRefreshing = true, bannerError = null) }
            try {
                val health = api.getHealth(url)
                val snapshot = api.getSnapshot(url)
                _ui.update { state ->
                    val currentId = state.currentEntityId
                    val refreshedProfile = currentId?.let { id ->
                        snapshot.profiles.firstOrNull { it.entity.id == id }
                    }
                    state.copy(
                        connectionState = ConnectionState.CONNECTED,
                        health = health,
                        connectionMessage = "Connected · ${health.coreTag}",
                        snapshot = snapshot,
                        activeProfile = refreshedProfile ?: state.activeProfile,
                        isRefreshing = false,
                    )
                }
            } catch (e: Exception) {
                _ui.update {
                    it.copy(
                        connectionState = ConnectionState.OFFLINE,
                        connectionMessage = e.message ?: "Offline",
                        isRefreshing = false,
                    )
                }
            }
        }
    }

    fun updateDraftText(text: String) {
        _ui.update { it.copy(draftText = text, bannerError = null) }
    }

    fun ingestDraft() {
        val text = _ui.value.draftText.trim()
        if (text.isEmpty() || _ui.value.isIngesting) return
        val cfg = _ui.value.settings
        viewModelScope.launch {
            _ui.update { it.copy(isIngesting = true, bannerError = null, voiceStatusMessage = null) }
            try {
                val response = api.ingest(
                    serverUrl = cfg.serverUrl,
                    request = IngestRequestDto(
                        text = text,
                        mode = "llm",
                        model = cfg.model,
                        baseUrl = cfg.llmBaseUrl,
                        classify = cfg.classifyEnabled,
                    ),
                )
                _ui.update {
                    it.copy(
                        isIngesting = false,
                        draftText = "",
                        lastIngest = response,
                        snapshot = response.snapshot,
                        connectionState = ConnectionState.CONNECTED,
                    )
                }
            } catch (e: Exception) {
                _ui.update {
                    it.copy(
                        isIngesting = false,
                        bannerError = e.message ?: "Failed to submit observation",
                    )
                }
            }
        }
    }

    fun onRecordTapped() {
        val voiceEnabled = _ui.value.health?.voiceEnabled == true
        val message = if (voiceEnabled) {
            "Server supports Whisper voice. Android WAV recorder arrives next in Phase B."
        } else {
            "Voice capture (Android WAV -> Local Whisper -> Reality Engine) is wired for Phase B. Use fast text capture below for Phase A."
        }
        _ui.update { it.copy(voiceStatusMessage = message) }
    }

    fun dismissVoiceNotice() {
        _ui.update { it.copy(voiceStatusMessage = null) }
    }

    fun dismissLastIngest() {
        _ui.update { it.copy(lastIngest = null) }
    }

    fun selectTab(tab: MainTab) {
        _ui.update { it.copy(activeTab = tab, entityBackStack = emptyList(), activeProfile = null) }
    }

    fun openRealityCategory(category: EntityCategory?) {
        _ui.update {
            it.copy(
                activeTab = MainTab.REALITY,
                realitySubTab = RealitySubTab.DIRECTORY,
                selectedCategory = category,
                entityBackStack = emptyList(),
                activeProfile = null,
            )
        }
    }

    fun setRealitySubTab(subTab: RealitySubTab) {
        _ui.update { it.copy(realitySubTab = subTab) }
    }

    fun setCategoryFilter(category: EntityCategory?) {
        _ui.update { it.copy(selectedCategory = category) }
    }

    fun setTimelineSubTab(subTab: TimelineSubTab) {
        _ui.update { it.copy(timelineSubTab = subTab) }
    }

    fun openEntity(entityId: Int) {
        val cached = _ui.value.snapshot.profiles.firstOrNull { it.entity.id == entityId }
        _ui.update { state ->
            val stack = if (state.entityBackStack.lastOrNull() == entityId) {
                state.entityBackStack
            } else {
                state.entityBackStack + entityId
            }
            state.copy(
                entityBackStack = stack,
                activeProfile = cached,
                isLoadingProfile = cached == null,
            )
        }
        val url = _ui.value.settings.serverUrl
        viewModelScope.launch {
            try {
                val fresh = api.getEntityProfile(url, entityId)
                if (_ui.value.currentEntityId == entityId) {
                    _ui.update { it.copy(activeProfile = fresh, isLoadingProfile = false) }
                }
            } catch (_: Exception) {
                _ui.update { it.copy(isLoadingProfile = false) }
            }
        }
    }

    fun openEntityByName(name: String, entityType: String? = null) {
        val profiles = _ui.value.snapshot.profiles
        val exact = profiles.firstOrNull {
            it.entity.name == name && (entityType == null || it.entity.entityType == entityType)
        } ?: profiles.firstOrNull { it.entity.name.equals(name, ignoreCase = true) }
        if (exact != null) {
            openEntity(exact.entity.id)
        }
    }

    fun navigateBack(): Boolean {
        val state = _ui.value
        if (state.activeTrace != null) {
            closeTrace()
            return true
        }
        if (state.showSettings) {
            setSettingsVisible(false)
            return true
        }
        if (state.entityBackStack.isNotEmpty()) {
            val remaining = state.entityBackStack.dropLast(1)
            val prevId = remaining.lastOrNull()
            val prevProfile = prevId?.let { id ->
                state.snapshot.profiles.firstOrNull { it.entity.id == id }
            }
            _ui.update { it.copy(entityBackStack = remaining, activeProfile = prevProfile) }
            return true
        }
        if (state.activeTab != MainTab.HOME) {
            _ui.update { it.copy(activeTab = MainTab.HOME) }
            return true
        }
        return false
    }

    fun openTrace(relationshipId: Int) {
        val url = _ui.value.settings.serverUrl
        viewModelScope.launch {
            _ui.update { it.copy(isLoadingTrace = true, bannerError = null) }
            try {
                val trace = api.getTrace(url, relationshipId)
                _ui.update { it.copy(activeTrace = trace, isLoadingTrace = false) }
            } catch (e: Exception) {
                _ui.update {
                    it.copy(
                        isLoadingTrace = false,
                        bannerError = "Could not load provenance trace: ${e.message}",
                    )
                }
            }
        }
    }

    fun closeTrace() {
        _ui.update { it.copy(activeTrace = null) }
    }

    fun updateSearchQuery(query: String) {
        _ui.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _ui.update { it.copy(searchResults = SearchResponse(), isSearching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(180)
            _ui.update { it.copy(isSearching = true) }
            val currentUrl = _ui.value.settings.serverUrl
            val snap = _ui.value.snapshot
            try {
                val remote = api.search(currentUrl, query)
                _ui.update { it.copy(searchResults = remote, isSearching = false) }
            } catch (_: Exception) {
                val fallback = localSearchSnapshot(snap, query)
                _ui.update { it.copy(searchResults = fallback, isSearching = false) }
            }
        }
    }

    fun setSettingsVisible(visible: Boolean) {
        _ui.update { it.copy(showSettings = visible) }
    }

    fun saveSettings(newSettings: ClientSettings) {
        val clean = newSettings.copy(serverUrl = normalizeServerUrl(newSettings.serverUrl))
        settingsStore.save(clean)
        _ui.update { it.copy(settings = clean, showSettings = false) }
        refreshAll()
    }

    fun seedBilingualDemo() {
        val url = _ui.value.settings.serverUrl
        viewModelScope.launch {
            _ui.update { it.copy(isRefreshing = true, bannerError = null, showSettings = false) }
            try {
                val snap = api.seedDemo(url, reset = true)
                _ui.update {
                    it.copy(
                        snapshot = snap,
                        isRefreshing = false,
                        connectionState = ConnectionState.CONNECTED,
                        lastIngest = null,
                        entityBackStack = emptyList(),
                        activeProfile = null,
                    )
                }
            } catch (e: Exception) {
                _ui.update {
                    it.copy(
                        isRefreshing = false,
                        bannerError = "Seed demo failed: ${e.message}",
                    )
                }
            }
        }
    }
}
