package com.zehn.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zehn.app.data.ClassificationSideBranchDto
import com.zehn.app.data.ClientSettings
import com.zehn.app.data.EntityCategory
import com.zehn.app.data.EntityProfileDto
import com.zehn.app.data.HealthResponse
import com.zehn.app.data.IngestRequestDto
import com.zehn.app.data.IngestResponse
import com.zehn.app.data.PendingOutboxEntry
import com.zehn.app.data.PendingOutboxStore
import com.zehn.app.data.PreviewClassifyRequestDto
import com.zehn.app.data.SearchResponse
import com.zehn.app.data.SettingsStore
import com.zehn.app.data.SnapshotResponse
import com.zehn.app.data.TelemetryEntryDto
import com.zehn.app.data.TraceResponse
import com.zehn.app.data.ZehnApiClient
import com.zehn.app.data.ZehnApiException
import com.zehn.app.data.localSearchSnapshot
import com.zehn.app.data.normalizeServerUrl
import com.zehn.app.voice.AndroidSpeechFallback
import com.zehn.app.voice.WavAudioRecorder
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MainTab(val title: String) {
    HOME("Home"),
    REALITY("Reality"),
    TIMELINE("Timeline"),
    SEARCH("Search"),
}

enum class RealitySubTab { DIRECTORY, GRAPH }
enum class TimelineSubTab { OBSERVATIONS, AUDIT, FRAGMENTATION, LOGS }

enum class ConnectionState { CONNECTING, CONNECTED, OFFLINE }

enum class VoiceCaptureStage {
    IDLE,
    RECORDING,
    LISTENING_ON_DEVICE,
    TRANSCRIBING,
    PREVIEW,
    COMMITTING,
    ERROR,
}

data class ActiveProcessingJob(
    val clientRequestId: String,
    val serverJobId: String? = null,
    val title: String,
    val previewText: String,
    val stageLabel: String,
    val progressPercent: Int,
    val elapsedMs: Long = 0L,
    val isVoice: Boolean = false,
    val isReconnecting: Boolean = false,
)

data class CurationNotice(
    val message: String,
    val undoMergeIds: List<Int> = emptyList(),
    val restoreRetractionId: Int? = null,
)

data class VoiceCaptureState(
    val stage: VoiceCaptureStage = VoiceCaptureStage.IDLE,
    val isMinimized: Boolean = false,
    val amplitude: Float = 0f,
    val waveform: List<Float> = List(28) { 0.08f },
    val elapsedMs: Long = 0L,
    val hardwareNoiseSuppressor: Boolean = false,
    val partialOnDeviceText: String = "",
    val transcript: String = "",
    val providerUsed: String = "",
    val modelUsed: String = "",
    val detectedLanguage: String? = null,
    val sttMs: Double? = null,
    val audioDurationS: Double? = null,
    val noiseReduced: Boolean = false,
    val fallbackReason: String? = null,
    val previewClassifyLoading: Boolean = false,
    val previewClassification: ClassificationSideBranchDto? = null,
    val previewClassifyMs: Double? = null,
    val previewClassifyError: String? = null,
    val commitWithClassify: Boolean = false,
    val errorMessage: String? = null,
    val canFallbackToAndroidSpeech: Boolean = false,
)

data class DiagnosticLogEntry(
    val id: String,
    val timestampIso: String,
    val source: String, // "client+server" | "client" | "server"
    val event: String,
    val status: String, // "ok" | "failed"
    val model: String = "",
    val providerUrl: String = "",
    val observationId: Int? = null,
    val detail: String = "",
    val clientRttMs: Double? = null,
    val serverTotalMs: Double? = null,
    val sttMs: Double? = null,
    val extractionMs: Double? = null,
    val classificationMs: Double? = null,
    val acceptedCount: Int? = null,
    val dropsCount: Int? = null,
    val providerAttempts: Int? = null,
    val error: String? = null,
)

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
    val lastIngestClientRttMs: Double? = null,
    val bannerError: String? = null,
    val voiceStatusMessage: String? = null,
    val voice: VoiceCaptureState = VoiceCaptureState(),
    val activeJob: ActiveProcessingJob? = null,
    val pendingOutbox: List<PendingOutboxEntry> = emptyList(),
    val isRetryingOutbox: Boolean = false,
    val curationNotice: CurationNotice? = null,
    val isCurating: Boolean = false,

    val clientLogs: List<DiagnosticLogEntry> = emptyList(),
    val serverLogs: List<TelemetryEntryDto> = emptyList(),

    val activeTab: MainTab = MainTab.HOME,
    val realitySubTab: RealitySubTab = RealitySubTab.GRAPH,
    val selectedCategory: EntityCategory? = null,
    val timelineSubTab: TimelineSubTab = TimelineSubTab.OBSERVATIONS,

    val entityBackStack: List<Int> = emptyList(),
    val activeProfile: EntityProfileDto? = null,
    val isLoadingProfile: Boolean = false,

    val activeTrace: TraceResponse? = null,
    val isLoadingTrace: Boolean = false,

    val searchQuery: String = "",
    val searchResults: SearchResponse = SearchResponse(),
    val recentSearches: List<String> = emptyList(),
    val isSearching: Boolean = false,

    val showSettings: Boolean = false,
    val showOnboarding: Boolean = false,
) {
    val currentEntityId: Int? get() = entityBackStack.lastOrNull()
    val errorLogCount: Int get() = clientLogs.count { it.status == "failed" }
    val showVoiceSheet: Boolean
        get() = voice.stage != VoiceCaptureStage.IDLE && !voice.isMinimized
    val showPinnedProgressPill: Boolean
        get() = activeJob != null && (voice.isMinimized || !activeJob.isVoice || voice.stage == VoiceCaptureStage.IDLE)
}

class ZehnViewModel(application: Application) : AndroidViewModel(application) {
    private val settingsStore = SettingsStore(application)
    private val outboxStore = PendingOutboxStore(application)
    private val api = ZehnApiClient()
    private val recorder = WavAudioRecorder()
    private val androidSpeech = AndroidSpeechFallback(application)

    private val _ui = MutableStateFlow(
        settingsStore.load().let { loaded ->
            ZehnUiState(
                settings = loaded,
                pendingOutbox = outboxStore.loadAll(),
                recentSearches = settingsStore.loadRecentSearches(),
                showOnboarding = !loaded.onboardingCompleted,
            )
        },
    )
    val ui: StateFlow<ZehnUiState> = _ui.asStateFlow()

    private var searchJob: Job? = null
    private var recorderObserveJob: Job? = null
    private var speechTimerJob: Job? = null
    private var transcribingProgressJob: Job? = null
    private var localLogSeq = 0

    init {
        refreshAll()
    }

    override fun onCleared() {
        recorderObserveJob?.cancel()
        speechTimerJob?.cancel()
        transcribingProgressJob?.cancel()
        recorder.cancel()
        androidSpeech.stop()
        super.onCleared()
    }

    private fun appendClientLog(entry: DiagnosticLogEntry) {
        _ui.update { state ->
            state.copy(clientLogs = (listOf(entry) + state.clientLogs).take(150))
        }
    }

    fun refreshAll() {
        val url = _ui.value.settings.serverUrl
        viewModelScope.launch {
            val t0 = System.nanoTime()
            _ui.update { it.copy(isRefreshing = true, bannerError = null) }
            try {
                val health = api.getHealth(url)
                val snapshot = api.getSnapshot(url)
                val logsRes = runCatching { api.getLogs(url) }.getOrNull()
                val rttMs = (System.nanoTime() - t0) / 1_000_000.0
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
                        serverLogs = logsRes?.logs ?: state.serverLogs,
                        activeProfile = refreshedProfile ?: state.activeProfile,
                        isRefreshing = false,
                    )
                }
                appendClientLog(
                    DiagnosticLogEntry(
                        id = "c-${++localLogSeq}",
                        timestampIso = Instant.now().toString(),
                        source = "client",
                        event = "sync_snapshot",
                        status = "ok",
                        model = _ui.value.settings.model,
                        providerUrl = url,
                        detail = "obs=${snapshot.counts.observations}, entities=${snapshot.counts.entities}",
                        clientRttMs = rttMs,
                    ),
                )
                // Auto-recover any pending offline observations once server is back online
                if (_ui.value.pendingOutbox.isNotEmpty() && _ui.value.activeJob == null) {
                    retryOutbox()
                }
            } catch (e: Exception) {
                val rttMs = (System.nanoTime() - t0) / 1_000_000.0
                _ui.update {
                    it.copy(
                        connectionState = ConnectionState.OFFLINE,
                        connectionMessage = e.message ?: "Offline",
                        isRefreshing = false,
                    )
                }
                appendClientLog(
                    DiagnosticLogEntry(
                        id = "c-${++localLogSeq}",
                        timestampIso = Instant.now().toString(),
                        source = "client",
                        event = "sync_snapshot",
                        status = "failed",
                        model = _ui.value.settings.model,
                        providerUrl = url,
                        clientRttMs = rttMs,
                        error = e.message ?: "Offline",
                    ),
                )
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
        val entry = PendingOutboxEntry(
            clientRequestId = UUID.randomUUID().toString(),
            text = text,
            createdAtIso = Instant.now().toString(),
            classify = cfg.classifyEnabled,
        )
        val updatedOutbox = outboxStore.upsert(entry)
        _ui.update {
            it.copy(
                draftText = "",
                pendingOutbox = updatedOutbox,
                bannerError = null,
                voiceStatusMessage = null,
            )
        }
        viewModelScope.launch {
            executeResilientIngest(entry = entry, isVoice = false)
        }
    }

    fun retryOutbox() {
        if (_ui.value.isRetryingOutbox || _ui.value.activeJob != null) return
        val queue = outboxStore.loadAll()
        if (queue.isEmpty()) return
        viewModelScope.launch {
            _ui.update { it.copy(isRetryingOutbox = true, bannerError = null) }
            try {
                for (entry in queue) {
                    val ok = executeResilientIngest(entry = entry, isVoice = entry.voiceProvider != null)
                    if (!ok) break // Stop draining if connection dropped again
                }
            } finally {
                _ui.update { it.copy(isRetryingOutbox = false) }
            }
        }
    }

    fun removeOutboxEntry(clientRequestId: String) {
        val updated = outboxStore.remove(clientRequestId)
        _ui.update { it.copy(pendingOutbox = updated) }
    }

    /**
     * Submits or recovers a single [PendingOutboxEntry] using server-side async
     * jobs (`POST /api/ingest/async` + `GET /api/jobs/{id}`) with real percentage
     * progress tracking, automatic mid-flight reconnect recovery, and zero data loss.
     */
    private suspend fun executeResilientIngest(
        entry: PendingOutboxEntry,
        isVoice: Boolean,
    ): Boolean {
        val cfg = _ui.value.settings
        val t0 = System.nanoTime()
        var currentEntry = entry

        _ui.update {
            it.copy(
                isIngesting = true,
                activeJob = ActiveProcessingJob(
                    clientRequestId = entry.clientRequestId,
                    serverJobId = entry.serverJobId,
                    title = if (isVoice) "ثبت مشاهدهٔ صوتی" else "ثبت مشاهدهٔ متنی",
                    previewText = entry.text.take(64),
                    stageLabel = "ارسال به سرور ذهن…",
                    progressPercent = 12,
                    elapsedMs = 0L,
                    isVoice = isVoice,
                ),
            )
        }

        val request = IngestRequestDto(
            text = entry.text,
            mode = "llm",
            model = cfg.model,
            baseUrl = cfg.llmBaseUrl,
            apiKey = cfg.apiKey.trim().ifEmpty { null },
            classify = entry.classify,
            sttMs = entry.sttMs,
            voiceProvider = entry.voiceProvider,
            selfEntityName = cfg.selfEntityName.trim().ifEmpty { null },
            clientRequestId = entry.clientRequestId,
        )

        var response: IngestResponse? = null
        var failureMessage: String? = null
        var retryableNetworkDrop = false

        try {
            // 1. If we already have a serverJobId from an earlier interrupted attempt, poll it first!
            var jobId = currentEntry.serverJobId
            if (jobId != null) {
                val probe = runCatching { api.getJobStatus(cfg.serverUrl, jobId) }.getOrNull()
                if (probe == null) {
                    jobId = null
                } else if (probe.status == "completed" && probe.result != null) {
                    response = probe.result
                } else if (probe.status == "failed") {
                    jobId = null
                }
            }

            // 2. Start or resume idempotent async job on server (fallback to sync /api/ingest on 404).
            if (response == null && jobId == null) {
                try {
                    val started = api.startAsyncIngest(cfg.serverUrl, request)
                    jobId = started.jobId
                    currentEntry = currentEntry.copy(
                        serverJobId = jobId,
                        attempts = currentEntry.attempts + 1,
                        lastError = null,
                    )
                    _ui.update {
                        it.copy(
                            pendingOutbox = outboxStore.upsert(currentEntry),
                            activeJob = it.activeJob?.copy(
                                serverJobId = jobId,
                                stageLabel = started.stageLabel.ifBlank { "استخراج حقایق توسط مدل…" },
                                progressPercent = started.progressPercent.coerceIn(12, 99),
                                elapsedMs = started.elapsedMs.toLong(),
                            ),
                        )
                    }
                    if (started.status == "completed" && started.result != null) {
                        response = started.result
                    }
                } catch (e: ZehnApiException) {
                    if (e.statusCode == 404) {
                        // Older backend (< 0.7.0) without /api/ingest/async — graceful fallback.
                        _ui.update {
                            it.copy(
                                activeJob = it.activeJob?.copy(
                                    stageLabel = "در حال پردازش (حالت سازگاری سرور)…",
                                    progressPercent = 45,
                                ),
                            )
                        }
                        response = api.ingest(cfg.serverUrl, request)
                    } else {
                        throw e
                    }
                }
            }

            // 3. Poll real progress % until completed or failed, surviving transient Wi-Fi drops.
            var transientErrors = 0
            while (response == null && jobId != null) {
                delay(650)
                val pollResult = runCatching { api.getJobStatus(cfg.serverUrl, jobId) }
                if (pollResult.isFailure) {
                    val err = pollResult.exceptionOrNull()
                    if (err is ZehnApiException && err.statusCode == 404) {
                        failureMessage = "سرور ری‌استارت شد؛ مشاهده در صف آفلاین حفظ شده است."
                        retryableNetworkDrop = true
                        break
                    }
                    transientErrors++
                    val elapsedNow = (System.nanoTime() - t0) / 1_000_000L
                    _ui.update {
                        it.copy(
                            activeJob = it.activeJob?.copy(
                                stageLabel = "اتصال موقتاً قطع شد — تلاش مجدد خودکار (${transientErrors}/8)…",
                                elapsedMs = elapsedNow,
                                isReconnecting = true,
                            ),
                        )
                    }
                    if (transientErrors >= 8) {
                        failureMessage = "اتصال قطع ماند؛ مشاهده در صف آفلاین ذخیره شد تا پس از وصل شدن ادامه یابد."
                        retryableNetworkDrop = true
                        break
                    }
                    delay(1_200L * transientErrors.coerceAtMost(4))
                    continue
                }

                transientErrors = 0
                val status = pollResult.getOrThrow()
                _ui.update {
                    it.copy(
                        activeJob = it.activeJob?.copy(
                            stageLabel = status.stageLabel.ifBlank { "در حال پردازش…" },
                            progressPercent = status.progressPercent.coerceIn(10, 100),
                            elapsedMs = status.elapsedMs.toLong(),
                            isReconnecting = false,
                        ),
                    )
                }

                when (status.status) {
                    "completed" -> {
                        response = status.result
                        if (response == null) {
                            failureMessage = "پاسخ خالی از سرور دریافت شد."
                        }
                        break
                    }

                    "failed" -> {
                        failureMessage = status.error ?: "خطا در پردازش مشاهده در سرور"
                        break
                    }
                }
            }
        } catch (e: ZehnApiException) {
            failureMessage = e.message ?: "خطا در ارسال به سرور"
            retryableNetworkDrop = e.statusCode == null || e.statusCode >= 500
        } catch (e: Exception) {
            failureMessage = e.message ?: "خطا در ارتباط با سرور"
            retryableNetworkDrop = true
        }

        val rttMs = (System.nanoTime() - t0) / 1_000_000.0
        if (response != null) {
            val cleanedOutbox = outboxStore.remove(entry.clientRequestId)
            val tel = response.telemetry
            val logsRes = runCatching { api.getLogs(cfg.serverUrl) }.getOrNull()
            _ui.update { state ->
                val currentId = state.currentEntityId
                val refreshedProfile = currentId?.let { id ->
                    response.snapshot.profiles.firstOrNull { it.entity.id == id }
                }
                state.copy(
                    isIngesting = false,
                    activeJob = null,
                    pendingOutbox = cleanedOutbox,
                    voice = if (isVoice) VoiceCaptureState() else state.voice,
                    lastIngest = response,
                    lastIngestClientRttMs = rttMs,
                    snapshot = response.snapshot,
                    activeProfile = refreshedProfile ?: state.activeProfile,
                    serverLogs = logsRes?.logs ?: state.serverLogs,
                    connectionState = ConnectionState.CONNECTED,
                )
            }
            appendClientLog(
                DiagnosticLogEntry(
                    id = "c-${++localLogSeq}",
                    timestampIso = tel?.timestamp?.ifBlank { Instant.now().toString() }
                        ?: Instant.now().toString(),
                    source = "client+server",
                    event = tel?.event ?: if (isVoice) "ingest_voice_commit" else "ingest_text",
                    status = response.reality.status,
                    model = tel?.model?.ifBlank { cfg.model } ?: cfg.model,
                    providerUrl = tel?.providerUrl?.ifBlank { cfg.llmBaseUrl } ?: cfg.llmBaseUrl,
                    observationId = response.reality.observation?.id,
                    detail = entry.text.take(80),
                    clientRttMs = rttMs,
                    serverTotalMs = tel?.totalMs,
                    sttMs = tel?.sttMs ?: entry.sttMs,
                    extractionMs = tel?.extractionMs,
                    classificationMs = tel?.classificationMs,
                    acceptedCount = response.reality.outcomes.size,
                    dropsCount = response.reality.normalizationDrops + response.reality.validationDrops,
                    providerAttempts = response.reality.providerAttempts,
                    error = response.reality.error,
                ),
            )
            return true
        }

        // Preserve failed/interrupted entry inside Persistent Outbox so ZERO spoken/typed text is lost!
        val savedFailed = currentEntry.copy(
            lastError = failureMessage,
            attempts = currentEntry.attempts + 1,
        )
        val updatedOutbox = outboxStore.upsert(savedFailed)
        appendClientLog(
            DiagnosticLogEntry(
                id = "c-${++localLogSeq}",
                timestampIso = Instant.now().toString(),
                source = "client",
                event = if (isVoice) "ingest_voice_commit" else "ingest_text",
                status = "failed",
                model = cfg.model,
                providerUrl = cfg.serverUrl,
                detail = entry.text.take(80),
                clientRttMs = rttMs,
                sttMs = entry.sttMs,
                error = failureMessage,
            ),
        )
        _ui.update { state ->
            state.copy(
                isIngesting = false,
                activeJob = null,
                pendingOutbox = updatedOutbox,
                voice = if (isVoice) VoiceCaptureState() else state.voice,
                connectionState = if (retryableNetworkDrop) ConnectionState.OFFLINE else state.connectionState,
                bannerError = failureMessage ?: "ارسال ناموفق بود؛ مشاهده در صف آفلاین ذخیره شد.",
            )
        }
        return false
    }

    // --- Phase B & C.5: Voice Capture, Backgroundable Progress & Clean Preview ---

    fun minimizeVoiceProcessing() {
        _ui.update { state ->
            if (state.voice.stage == VoiceCaptureStage.TRANSCRIBING ||
                state.voice.stage == VoiceCaptureStage.COMMITTING
            ) {
                state.copy(voice = state.voice.copy(isMinimized = true))
            } else {
                state
            }
        }
    }

    fun expandActiveProcessing() {
        _ui.update { state ->
            if (state.voice.stage != VoiceCaptureStage.IDLE) {
                state.copy(voice = state.voice.copy(isMinimized = false))
            } else {
                state
            }
        }
    }

    fun onMicPermissionDenied() {
        _ui.update {
            it.copy(
                voiceStatusMessage = "برای ضبط صوتی، دسترسی میکروفون لازم است. می‌توانید از تنظیمات گوشی فعال کنید.",
            )
        }
    }

    fun startVoiceCapture() {
        val state = _ui.value
        val provider = state.settings.voiceProvider.lowercase()
        val routeToOnDevice = provider == ClientSettings.VOICE_PROVIDER_ANDROID ||
            (provider == ClientSettings.VOICE_PROVIDER_AUTO && state.connectionState == ConnectionState.OFFLINE)

        if (routeToOnDevice) {
            val fallbackNote = if (provider == ClientSettings.VOICE_PROVIDER_AUTO) {
                "سرور در دسترس نیست؛ مسیر خودکار به تشخیص گفتار بومی اندروید منتقل شد"
            } else {
                null
            }
            startOnDeviceAndroidSpeech(fallbackNote)
        } else {
            startWavRecording()
        }
    }

    fun switchToAndroidSpeechFallback() {
        startOnDeviceAndroidSpeech("پشتیبان آفلاین روی دستگاه (Android SpeechRecognizer)")
    }

    private fun startWavRecording() {
        recorderObserveJob?.cancel()
        speechTimerJob?.cancel()
        transcribingProgressJob?.cancel()
        androidSpeech.stop()

        val result = recorder.start(viewModelScope)
        if (result.isFailure) {
            val msg = result.exceptionOrNull()?.message ?: "امکان باز کردن میکروفون وجود ندارد."
            _ui.update {
                it.copy(
                    voice = VoiceCaptureState(
                        stage = VoiceCaptureStage.ERROR,
                        errorMessage = msg,
                        canFallbackToAndroidSpeech = androidSpeech.isAvailable(),
                    ),
                )
            }
            return
        }

        val hwNs = result.getOrDefault(false)
        _ui.update {
            it.copy(
                voiceStatusMessage = null,
                bannerError = null,
                voice = VoiceCaptureState(
                    stage = VoiceCaptureStage.RECORDING,
                    isMinimized = false,
                    hardwareNoiseSuppressor = hwNs,
                    commitWithClassify = it.settings.classifyEnabled && it.settings.developerMode,
                ),
            )
        }

        recorderObserveJob = viewModelScope.launch {
            combine(recorder.amplitude, recorder.waveform, recorder.elapsedMs) { amp, wave, ms ->
                Triple(amp, wave, ms)
            }.collect { (amp, wave, ms) ->
                _ui.update { s ->
                    if (s.voice.stage != VoiceCaptureStage.RECORDING) s
                    else s.copy(voice = s.voice.copy(amplitude = amp, waveform = wave, elapsedMs = ms))
                }
            }
        }
    }

    private fun startOnDeviceAndroidSpeech(fallbackReason: String?) {
        recorderObserveJob?.cancel()
        speechTimerJob?.cancel()
        transcribingProgressJob?.cancel()
        recorder.cancel()

        val cfg = _ui.value.settings
        val startedAt = System.currentTimeMillis()
        _ui.update {
            it.copy(
                voiceStatusMessage = null,
                bannerError = null,
                voice = VoiceCaptureState(
                    stage = VoiceCaptureStage.LISTENING_ON_DEVICE,
                    isMinimized = false,
                    fallbackReason = fallbackReason,
                    commitWithClassify = cfg.classifyEnabled && cfg.developerMode,
                ),
            )
        }

        speechTimerJob = viewModelScope.launch {
            while (_ui.value.voice.stage == VoiceCaptureStage.LISTENING_ON_DEVICE) {
                delay(150)
                _ui.update { s ->
                    if (s.voice.stage != VoiceCaptureStage.LISTENING_ON_DEVICE) s
                    else s.copy(voice = s.voice.copy(elapsedMs = System.currentTimeMillis() - startedAt))
                }
            }
        }

        viewModelScope.launch(Dispatchers.Main) {
            androidSpeech.start(
                language = cfg.voiceLanguage,
                onRmsChanged = { rms ->
                    _ui.update { s ->
                        if (s.voice.stage != VoiceCaptureStage.LISTENING_ON_DEVICE) s
                        else s.copy(
                            voice = s.voice.copy(
                                amplitude = rms,
                                waveform = s.voice.waveform.drop(1) + rms,
                            ),
                        )
                    }
                },
                onPartial = { partial ->
                    _ui.update { s ->
                        s.copy(voice = s.voice.copy(partialOnDeviceText = partial))
                    }
                },
                onFinal = { text, elapsedMs ->
                    speechTimerJob?.cancel()
                    appendClientLog(
                        DiagnosticLogEntry(
                            id = "c-${++localLogSeq}",
                            timestampIso = Instant.now().toString(),
                            source = "client",
                            event = "voice_transcribe",
                            status = "ok",
                            model = "android-speech",
                            providerUrl = "on-device",
                            detail = text.take(80),
                            sttMs = elapsedMs,
                        ),
                    )
                    _ui.update { s ->
                        s.copy(
                            voice = s.voice.copy(
                                stage = VoiceCaptureStage.PREVIEW,
                                isMinimized = false,
                                transcript = text,
                                providerUsed = ClientSettings.VOICE_PROVIDER_ANDROID,
                                modelUsed = "Android SpeechRecognizer",
                                sttMs = elapsedMs,
                                audioDurationS = (System.currentTimeMillis() - startedAt) / 1000.0,
                                noiseReduced = false,
                                fallbackReason = fallbackReason,
                            ),
                        )
                    }
                },
                onError = { err ->
                    speechTimerJob?.cancel()
                    appendClientLog(
                        DiagnosticLogEntry(
                            id = "c-${++localLogSeq}",
                            timestampIso = Instant.now().toString(),
                            source = "client",
                            event = "voice_transcribe",
                            status = "failed",
                            model = "android-speech",
                            providerUrl = "on-device",
                            error = err,
                        ),
                    )
                    _ui.update { s ->
                        s.copy(
                            voice = s.voice.copy(
                                stage = VoiceCaptureStage.ERROR,
                                isMinimized = false,
                                errorMessage = err,
                                canFallbackToAndroidSpeech = false,
                            ),
                        )
                    }
                },
            )
        }
    }

    private fun startTranscribingProgressTicker(title: String, subtitle: String) {
        transcribingProgressJob?.cancel()
        val started = System.nanoTime()
        _ui.update {
            it.copy(
                activeJob = ActiveProcessingJob(
                    clientRequestId = "stt-${System.currentTimeMillis()}",
                    title = title,
                    previewText = subtitle,
                    stageLabel = "ارسال صوت و تبدیل گفتار به متن…",
                    progressPercent = 18,
                    elapsedMs = 0L,
                    isVoice = true,
                ),
            )
        }
        transcribingProgressJob = viewModelScope.launch {
            while (true) {
                delay(400)
                val elapsedMs = (System.nanoTime() - started) / 1_000_000L
                val sec = elapsedMs / 1000.0
                val smoothPct = (18 + (68.0 * (1.0 - 1.0 / (1.0 + sec / 4.0)))).toInt().coerceIn(18, 88)
                _ui.update { s ->
                    if (s.voice.stage != VoiceCaptureStage.TRANSCRIBING) s
                    else s.copy(
                        activeJob = s.activeJob?.copy(
                            progressPercent = smoothPct,
                            elapsedMs = elapsedMs,
                        ),
                    )
                }
            }
        }
    }

    fun stopVoiceRecording() {
        val currentStage = _ui.value.voice.stage
        if (currentStage == VoiceCaptureStage.LISTENING_ON_DEVICE) {
            viewModelScope.launch(Dispatchers.Main) {
                androidSpeech.stopListeningOnly()
            }
            return
        }
        if (currentStage != VoiceCaptureStage.RECORDING) return

        recorderObserveJob?.cancel()
        val cfg = _ui.value.settings
        viewModelScope.launch {
            val recorded = recorder.stop()
            if (recorded == null || recorded.durationMs < 200L) {
                _ui.update {
                    it.copy(
                        voice = it.voice.copy(
                            stage = VoiceCaptureStage.ERROR,
                            isMinimized = false,
                            errorMessage = "ضبط خیلی کوتاه بود. لطفاً کمی بیشتر صحبت کنید.",
                            canFallbackToAndroidSpeech = androidSpeech.isAvailable(),
                        ),
                    )
                }
                return@launch
            }

            _ui.update { it.copy(voice = it.voice.copy(stage = VoiceCaptureStage.TRANSCRIBING)) }
            startTranscribingProgressTicker(
                title = "تبدیل گفتار به متن",
                subtitle = "پردازش صوت (${"%.1f".format(recorded.durationMs / 1000.0)} ثانیه)",
            )
            val t0 = System.nanoTime()

            // Always transcribe first; if previewBeforeCommit is OFF, chain straight into resilient async commit!
            try {
                val tr = api.transcribeVoice(
                    serverUrl = cfg.serverUrl,
                    wavBytes = recorded.wavBytes,
                    provider = cfg.voiceProvider,
                    language = cfg.voiceLanguage,
                    noiseReduction = cfg.noiseReductionEnabled,
                    whisperModel = cfg.whisperModel,
                    apiKey = cfg.apiKey.trim().ifEmpty { null },
                )
                transcribingProgressJob?.cancel()
                val rttMs = (System.nanoTime() - t0) / 1_000_000.0
                val logsRes = runCatching { api.getLogs(cfg.serverUrl) }.getOrNull()
                appendClientLog(
                    DiagnosticLogEntry(
                        id = "c-${++localLogSeq}",
                        timestampIso = tr.telemetry?.timestamp?.ifBlank { Instant.now().toString() }
                            ?: Instant.now().toString(),
                        source = "client+server",
                        event = "voice_transcribe",
                        status = if (tr.transcript.isNotBlank()) "ok" else "failed",
                        model = tr.model,
                        providerUrl = tr.providerUsed,
                        detail = tr.transcript.take(80),
                        clientRttMs = rttMs,
                        serverTotalMs = tr.telemetry?.totalMs,
                        sttMs = tr.sttMs,
                        error = if (tr.transcript.isBlank()) "Empty transcript" else null,
                    ),
                )
                if (tr.transcript.isBlank()) {
                    _ui.update {
                        it.copy(
                            activeJob = null,
                            serverLogs = logsRes?.logs ?: it.serverLogs,
                            voice = it.voice.copy(
                                stage = VoiceCaptureStage.ERROR,
                                isMinimized = false,
                                errorMessage = "گفتاری در صدا تشخیص داده نشد. دوباره و واضح‌تر صحبت کنید.",
                                canFallbackToAndroidSpeech = androidSpeech.isAvailable(),
                            ),
                        )
                    }
                    return@launch
                }

                if (!cfg.previewBeforeCommit) {
                    // Direct mode: enqueue into Persistent Outbox + run async resilient ingest!
                    val entry = PendingOutboxEntry(
                        clientRequestId = UUID.randomUUID().toString(),
                        text = tr.transcript.trim(),
                        createdAtIso = Instant.now().toString(),
                        sttMs = tr.sttMs,
                        voiceProvider = tr.providerUsed,
                        classify = cfg.classifyEnabled && cfg.developerMode,
                    )
                    val updatedOutbox = outboxStore.upsert(entry)
                    _ui.update {
                        it.copy(
                            pendingOutbox = updatedOutbox,
                            serverLogs = logsRes?.logs ?: it.serverLogs,
                            voice = it.voice.copy(
                                stage = VoiceCaptureStage.COMMITTING,
                                transcript = tr.transcript,
                                providerUsed = tr.providerUsed,
                                modelUsed = tr.model,
                                sttMs = tr.sttMs,
                            ),
                        )
                    }
                    executeResilientIngest(entry = entry, isVoice = true)
                } else {
                    _ui.update {
                        it.copy(
                            activeJob = null,
                            serverLogs = logsRes?.logs ?: it.serverLogs,
                            connectionState = ConnectionState.CONNECTED,
                            voice = it.voice.copy(
                                stage = VoiceCaptureStage.PREVIEW,
                                isMinimized = false,
                                transcript = tr.transcript,
                                providerUsed = tr.providerUsed,
                                modelUsed = tr.model,
                                detectedLanguage = tr.language,
                                sttMs = tr.sttMs,
                                audioDurationS = tr.audioDurationS,
                                noiseReduced = tr.noiseReduced || recorded.hardwareNoiseSuppressorActive,
                                fallbackReason = tr.fallbackReason,
                                previewClassification = null,
                                previewClassifyError = null,
                            ),
                        )
                    }
                }
            } catch (e: Exception) {
                transcribingProgressJob?.cancel()
                val rttMs = (System.nanoTime() - t0) / 1_000_000.0
                appendClientLog(
                    DiagnosticLogEntry(
                        id = "c-${++localLogSeq}",
                        timestampIso = Instant.now().toString(),
                        source = "client",
                        event = "voice_transcribe",
                        status = "failed",
                        model = cfg.whisperModel,
                        providerUrl = cfg.voiceProvider,
                        clientRttMs = rttMs,
                        error = e.message ?: "Transcription failed",
                    ),
                )
                _ui.update {
                    it.copy(
                        activeJob = null,
                        voice = it.voice.copy(
                            stage = VoiceCaptureStage.ERROR,
                            isMinimized = false,
                            errorMessage = e.message ?: "خطا در ارتباط با سرور برای تبدیل صوت به متن",
                            canFallbackToAndroidSpeech = androidSpeech.isAvailable(),
                        ),
                    )
                }
            }
        }
    }

    fun updateVoiceTranscript(text: String) {
        _ui.update {
            it.copy(
                voice = it.voice.copy(
                    transcript = text,
                    previewClassifyError = null,
                ),
            )
        }
    }

    fun toggleVoiceCommitClassify(enabled: Boolean) {
        _ui.update { it.copy(voice = it.voice.copy(commitWithClassify = enabled)) }
    }

    fun runSideBranchPreview() {
        val text = _ui.value.voice.transcript.trim()
        if (text.isEmpty() || _ui.value.voice.previewClassifyLoading) return
        val cfg = _ui.value.settings
        viewModelScope.launch {
            _ui.update {
                it.copy(
                    voice = it.voice.copy(
                        previewClassifyLoading = true,
                        previewClassifyError = null,
                    ),
                )
            }
            try {
                val res = api.previewClassify(
                    serverUrl = cfg.serverUrl,
                    request = PreviewClassifyRequestDto(
                        text = text,
                        mode = "llm",
                        model = cfg.model,
                        baseUrl = cfg.llmBaseUrl,
                        apiKey = cfg.apiKey.trim().ifEmpty { null },
                    ),
                )
                _ui.update {
                    it.copy(
                        voice = it.voice.copy(
                            previewClassifyLoading = false,
                            previewClassification = res.classificationSideBranch,
                            previewClassifyMs = res.classificationMs,
                        ),
                    )
                }
            } catch (e: Exception) {
                _ui.update {
                    it.copy(
                        voice = it.voice.copy(
                            previewClassifyLoading = false,
                            previewClassifyError = e.message ?: "خطا در پیش‌نمایش شاخهٔ فرعی",
                        ),
                    )
                }
            }
        }
    }

    fun commitVoiceTranscript() {
        val voiceState = _ui.value.voice
        val text = voiceState.transcript.trim()
        if (text.isEmpty() || voiceState.stage == VoiceCaptureStage.COMMITTING) return
        val cfg = _ui.value.settings

        val entry = PendingOutboxEntry(
            clientRequestId = UUID.randomUUID().toString(),
            text = text,
            createdAtIso = Instant.now().toString(),
            sttMs = voiceState.sttMs,
            voiceProvider = voiceState.providerUsed.ifBlank { cfg.voiceProvider },
            classify = voiceState.commitWithClassify && cfg.developerMode,
        )
        val updatedOutbox = outboxStore.upsert(entry)
        _ui.update {
            it.copy(
                pendingOutbox = updatedOutbox,
                voice = it.voice.copy(stage = VoiceCaptureStage.COMMITTING),
            )
        }
        viewModelScope.launch {
            executeResilientIngest(entry = entry, isVoice = true)
        }
    }

    fun cancelVoiceCapture() {
        recorderObserveJob?.cancel()
        speechTimerJob?.cancel()
        transcribingProgressJob?.cancel()
        recorder.cancel()
        viewModelScope.launch(Dispatchers.Main) {
            androidSpeech.stop()
        }
        _ui.update {
            it.copy(
                voice = VoiceCaptureState(),
                activeJob = if (it.activeJob?.isVoice == true) null else it.activeJob,
            )
        }
    }

    // --- Phase D: User-Approved Manual Entity Merge (w/ Undo) & Non-Destructive Retraction ---

    fun mergeEntitiesManual(sourceIds: List<Int>, targetId: Int, targetName: String) {
        val distinctSources = sourceIds.filter { it != targetId }.distinct()
        if (distinctSources.isEmpty() || _ui.value.isCurating) return
        val url = _ui.value.settings.serverUrl
        viewModelScope.launch {
            _ui.update { it.copy(isCurating = true, bannerError = null) }
            val createdMergeIds = mutableListOf<Int>()
            var latestSnapshot: SnapshotResponse? = null
            try {
                for (srcId in distinctSources) {
                    val res = api.mergeEntities(
                        serverUrl = url,
                        sourceEntityId = srcId,
                        targetEntityId = targetId,
                        reason = "User-approved manual merge via Android",
                    )
                    createdMergeIds.add(res.merge.id)
                    latestSnapshot = res.snapshot
                }
                latestSnapshot?.let { snap ->
                    _ui.update { state ->
                        val refreshedProfile = state.currentEntityId?.let { id ->
                            snap.profiles.firstOrNull { it.entity.id == id }
                        }
                        state.copy(
                            snapshot = snap,
                            activeProfile = refreshedProfile ?: state.activeProfile,
                            isCurating = false,
                            curationNotice = CurationNotice(
                                message = "${createdMergeIds.size} موجودیت با موفقیت در «$targetName» ادغام شد.",
                                undoMergeIds = createdMergeIds,
                            ),
                        )
                    }
                } ?: _ui.update { it.copy(isCurating = false) }
            } catch (e: Exception) {
                _ui.update {
                    it.copy(
                        isCurating = false,
                        bannerError = "خطا در ادغام دستی: ${e.message}",
                    )
                }
            }
        }
    }

    fun undoLastMerge() {
        val mergeIds = _ui.value.curationNotice?.undoMergeIds.orEmpty()
        if (mergeIds.isEmpty() || _ui.value.isCurating) return
        val url = _ui.value.settings.serverUrl
        viewModelScope.launch {
            _ui.update { it.copy(isCurating = true, bannerError = null) }
            try {
                var latestSnapshot: SnapshotResponse? = null
                for (mid in mergeIds.asReversed()) {
                    latestSnapshot = api.undoMerge(url, mid).snapshot
                }
                latestSnapshot?.let { snap ->
                    _ui.update { state ->
                        val refreshedProfile = state.currentEntityId?.let { id ->
                            snap.profiles.firstOrNull { it.entity.id == id }
                        }
                        state.copy(
                            snapshot = snap,
                            activeProfile = refreshedProfile ?: state.activeProfile,
                            isCurating = false,
                            curationNotice = CurationNotice(message = "ادغام با موفقیت بازگردانی شد (Undo)."),
                        )
                    }
                } ?: _ui.update { it.copy(isCurating = false) }
            } catch (e: Exception) {
                _ui.update {
                    it.copy(
                        isCurating = false,
                        bannerError = "خطا در بازگردانی ادغام: ${e.message}",
                    )
                }
            }
        }
    }

    fun retractAssertionManual(assertionId: Int, label: String) {
        if (_ui.value.isCurating) return
        val url = _ui.value.settings.serverUrl
        viewModelScope.launch {
            _ui.update { it.copy(isCurating = true, bannerError = null) }
            try {
                val res = api.retractAssertion(url, assertionId, reason = "User retracted via Android")
                _ui.update { state ->
                    val refreshedProfile = state.currentEntityId?.let { id ->
                        res.snapshot.profiles.firstOrNull { it.entity.id == id }
                    }
                    state.copy(
                        snapshot = res.snapshot,
                        activeProfile = refreshedProfile ?: state.activeProfile,
                        isCurating = false,
                        curationNotice = CurationNotice(
                            message = "ادعای «$label» به‌صورت غیرتخریبی پنهان شد (تاریخچهٔ خام حفظ است).",
                            restoreRetractionId = res.retraction.id,
                        ),
                    )
                }
            } catch (e: Exception) {
                _ui.update {
                    it.copy(
                        isCurating = false,
                        bannerError = "خطا در لغو ادعا: ${e.message}",
                    )
                }
            }
        }
    }

    fun restoreLastRetraction() {
        val retId = _ui.value.curationNotice?.restoreRetractionId ?: return
        if (_ui.value.isCurating) return
        val url = _ui.value.settings.serverUrl
        viewModelScope.launch {
            _ui.update { it.copy(isCurating = true, bannerError = null) }
            try {
                val res = api.restoreAssertion(url, retId)
                _ui.update { state ->
                    val refreshedProfile = state.currentEntityId?.let { id ->
                        res.snapshot.profiles.firstOrNull { it.entity.id == id }
                    }
                    state.copy(
                        snapshot = res.snapshot,
                        activeProfile = refreshedProfile ?: state.activeProfile,
                        isCurating = false,
                        curationNotice = CurationNotice(message = "ادعا با موفقیت بازیابی شد."),
                    )
                }
            } catch (e: Exception) {
                _ui.update {
                    it.copy(
                        isCurating = false,
                        bannerError = "خطا در بازیابی ادعا: ${e.message}",
                    )
                }
            }
        }
    }

    fun dismissCurationNotice() {
        _ui.update { it.copy(curationNotice = null) }
    }

    fun openLogs() {
        _ui.update {
            it.copy(
                activeTab = MainTab.TIMELINE,
                timelineSubTab = TimelineSubTab.LOGS,
                entityBackStack = emptyList(),
                activeProfile = null,
            )
        }
        val url = _ui.value.settings.serverUrl
        viewModelScope.launch {
            runCatching { api.getLogs(url) }.getOrNull()?.let { res ->
                _ui.update { it.copy(serverLogs = res.logs) }
            }
        }
    }

    fun clearLogs() {
        val url = _ui.value.settings.serverUrl
        _ui.update { it.copy(clientLogs = emptyList(), serverLogs = emptyList()) }
        viewModelScope.launch { api.clearLogs(url) }
    }

    fun formatLogsForClipboard(): String {
        val state = _ui.value
        val sb = StringBuilder()
        sb.appendLine("=== Zehn Diagnostic Logs ===")
        sb.appendLine("Server: ${state.settings.serverUrl}")
        sb.appendLine("Model: ${state.settings.model} @ ${state.settings.llmBaseUrl}")
        sb.appendLine("Voice: ${state.settings.voiceProvider} (lang=${state.settings.voiceLanguage}, whisper=${state.settings.whisperModel})")
        sb.appendLine()
        state.clientLogs.forEach { log ->
            sb.append("[${log.timestampIso}] ${log.event} (${log.status}) ")
            sb.append("model=${log.model} ")
            log.clientRttMs?.let { sb.append("rtt=${"%.0f".format(it)}ms ") }
            log.serverTotalMs?.let { sb.append("srv=${"%.0f".format(it)}ms ") }
            log.sttMs?.let { sb.append("stt=${"%.0f".format(it)}ms ") }
            log.extractionMs?.let { sb.append("ext=${"%.0f".format(it)}ms ") }
            log.classificationMs?.let { sb.append("cls=${"%.0f".format(it)}ms ") }
            log.observationId?.let { sb.append("obs=#$it ") }
            log.error?.let { sb.append("ERR=$it") }
            sb.appendLine()
        }
        return sb.toString()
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
            it.entity.name == name && (entityType == null || it.entity.entityType.equals(entityType, ignoreCase = true))
        } ?: profiles.firstOrNull { it.entity.name.equals(name, ignoreCase = true) }
        if (exact != null) {
            openEntity(exact.entity.id)
        }
    }

    fun navigateBack(): Boolean {
        val state = _ui.value
        if (state.showVoiceSheet) {
            if (state.voice.stage == VoiceCaptureStage.TRANSCRIBING ||
                state.voice.stage == VoiceCaptureStage.COMMITTING
            ) {
                minimizeVoiceProcessing()
            } else {
                cancelVoiceCapture()
            }
            return true
        }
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
            val result = try {
                api.search(currentUrl, query)
            } catch (_: Exception) {
                localSearchSnapshot(snap, query)
            }
            val trimmed = query.trim()
            val totalHits = result.entities.size + result.relationships.size + result.observations.size
            val updatedRecents = if (trimmed.length >= 2 && totalHits > 0) {
                (listOf(trimmed) + _ui.value.recentSearches.filterNot { it.equals(trimmed, ignoreCase = true) }).take(8)
                    .also { settingsStore.saveRecentSearches(it) }
            } else {
                _ui.value.recentSearches
            }
            _ui.update {
                it.copy(
                    searchResults = result,
                    recentSearches = updatedRecents,
                    isSearching = false,
                )
            }
        }
    }

    fun selectRecentSearch(query: String) {
        updateSearchQuery(query)
    }

    fun clearRecentSearches() {
        settingsStore.saveRecentSearches(emptyList())
        _ui.update { it.copy(recentSearches = emptyList()) }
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

    fun launchOnboarding() {
        _ui.update { it.copy(showSettings = false, showOnboarding = true) }
    }

    fun completeOnboarding(newSettings: ClientSettings) {
        val clean = newSettings.copy(
            serverUrl = normalizeServerUrl(newSettings.serverUrl),
            onboardingCompleted = true,
        )
        settingsStore.save(clean)
        _ui.update { it.copy(settings = clean, showOnboarding = false) }
        refreshAll()
    }

    fun skipOnboarding() {
        val updated = _ui.value.settings.copy(onboardingCompleted = true)
        settingsStore.save(updated)
        _ui.update { it.copy(settings = updated, showOnboarding = false) }
    }
}
