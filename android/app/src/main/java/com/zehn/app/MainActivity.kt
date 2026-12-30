package com.zehn.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zehn.app.ui.ConnectionState
import com.zehn.app.ui.MainTab
import com.zehn.app.ui.TimelineSubTab
import com.zehn.app.ui.ZehnViewModel
import com.zehn.app.ui.components.CurationUndoBanner
import com.zehn.app.ui.components.LiveProcessingPill
import com.zehn.app.ui.components.ProvenanceSheet
import com.zehn.app.ui.components.SettingsDialog
import com.zehn.app.ui.components.VoiceCaptureSheet
import com.zehn.app.ui.screens.EntityProfileScreen
import com.zehn.app.ui.screens.HomeScreen
import com.zehn.app.ui.screens.OnboardingScreen
import com.zehn.app.ui.screens.RealityScreen
import com.zehn.app.ui.screens.SearchScreen
import com.zehn.app.ui.screens.TimelineAuditScreen
import com.zehn.app.ui.theme.ZehnTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                ZehnTheme {
                    ZehnApp()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZehnApp(vm: ZehnViewModel = viewModel()) {
    val ui by vm.ui.collectAsState()
    val context = LocalContext.current

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            vm.startVoiceCapture()
        } else {
            vm.onMicPermissionDenied()
        }
    }

    val requestVoiceCapture: () -> Unit = {
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (hasMic) {
            vm.startVoiceCapture()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    if (ui.showOnboarding) {
        OnboardingScreen(
            initial = ui.settings,
            onFinish = { completedSettings, launchVoice ->
                vm.completeOnboarding(completedSettings)
                if (launchVoice) {
                    requestVoiceCapture()
                }
            },
            onSkip = vm::skipOnboarding,
        )
        return
    }

    BackHandler(
        enabled = ui.showVoiceSheet ||
            ui.currentEntityId != null ||
            ui.activeTab != MainTab.HOME ||
            ui.activeTrace != null ||
            ui.showSettings,
    ) {
        vm.navigateBack()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
                title = {
                    Column(modifier = Modifier.clickable { vm.setSettingsVisible(true) }) {
                        val brandTitle = if (ui.settings.selfEntityName.isNotBlank()) {
                            "ذهن · ${ui.settings.selfEntityName}"
                        } else {
                            "ذهن · Zehn"
                        }
                        Text(brandTitle, style = MaterialTheme.typography.titleMedium)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val semantic = ZehnTheme.semantic
                            val dotColor = when (ui.connectionState) {
                                ConnectionState.CONNECTED -> semantic.truthAccent
                                ConnectionState.CONNECTING -> semantic.warningAccent
                                ConnectionState.OFFLINE -> semantic.errorAccent
                            }
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(dotColor),
                            )
                            Text(
                                text = when (ui.connectionState) {
                                    ConnectionState.CONNECTED -> "${ui.settings.model} · متصل"
                                    ConnectionState.CONNECTING -> "در حال اتصال…"
                                    ConnectionState.OFFLINE -> "آفلاین · تنظیمات"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { vm.openLogs() }) {
                        Icon(
                            Icons.Rounded.Terminal,
                            contentDescription = "لاگ‌ها",
                            tint = if (ui.errorLogCount > 0) {
                                ZehnTheme.semantic.errorAccent
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    IconButton(onClick = { vm.refreshAll() }) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = "به‌روزرسانی",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { vm.setSettingsVisible(true) }) {
                        Icon(
                            Icons.Rounded.Settings,
                            contentDescription = "تنظیمات",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                NavigationBarItem(
                    selected = ui.activeTab == MainTab.HOME && ui.currentEntityId == null,
                    onClick = { vm.selectTab(MainTab.HOME) },
                    icon = { Icon(Icons.Rounded.Home, contentDescription = "خانه") },
                    label = { Text("خانه") },
                )
                NavigationBarItem(
                    selected = ui.activeTab == MainTab.REALITY && ui.currentEntityId == null,
                    onClick = { vm.selectTab(MainTab.REALITY) },
                    icon = { Icon(Icons.Rounded.AccountTree, contentDescription = "واقعیت") },
                    label = { Text("واقعیت") },
                )
                NavigationBarItem(
                    selected = ui.activeTab == MainTab.TIMELINE && ui.currentEntityId == null,
                    onClick = { vm.selectTab(MainTab.TIMELINE) },
                    icon = { Icon(Icons.Rounded.History, contentDescription = "زمان‌بندی") },
                    label = { Text("زمان‌بندی") },
                )
                NavigationBarItem(
                    selected = ui.activeTab == MainTab.SEARCH && ui.currentEntityId == null,
                    onClick = { vm.selectTab(MainTab.SEARCH) },
                    icon = { Icon(Icons.Rounded.Search, contentDescription = "جستجو") },
                    label = { Text("جستجو") },
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            AnimatedVisibility(
                visible = ui.showPinnedProgressPill,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                ui.activeJob?.let { job ->
                    LiveProcessingPill(
                        job = job,
                        onExpand = vm::expandActiveProcessing,
                    )
                }
            }

            AnimatedVisibility(
                visible = ui.curationNotice != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                ui.curationNotice?.let { notice ->
                    CurationUndoBanner(
                        notice = notice,
                        busy = ui.isCurating,
                        onUndoMerge = vm::undoLastMerge,
                        onRestoreRetraction = vm::restoreLastRetraction,
                        onDismiss = vm::dismissCurationNotice,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f),
            ) {
                if (ui.currentEntityId != null) {
                    EntityProfileScreen(
                        profile = ui.activeProfile,
                        isLoading = ui.isLoadingProfile,
                        snapshot = ui.snapshot,
                        onBack = { vm.navigateBack() },
                        onOpenEntity = { vm.openEntity(it) },
                        onOpenTrace = { vm.openTrace(it) },
                        onRetractAssertion = vm::retractAssertionManual,
                    )
                } else {
                    when (ui.activeTab) {
                        MainTab.HOME -> HomeScreen(
                            ui = ui,
                            onDraftChanged = vm::updateDraftText,
                            onSendDraft = vm::ingestDraft,
                            onRecordTapped = requestVoiceCapture,
                            onDismissVoiceNotice = vm::dismissVoiceNotice,
                            onDismissLastIngest = vm::dismissLastIngest,
                            onRetryOutbox = vm::retryOutbox,
                            onRemoveOutboxEntry = vm::removeOutboxEntry,
                            onOpenCategory = vm::openRealityCategory,
                            onOpenEntityById = vm::openEntity,
                            onOpenEntityByName = vm::openEntityByName,
                            onOpenSearch = { vm.selectTab(MainTab.SEARCH) },
                            onOpenLogs = vm::openLogs,
                        )

                        MainTab.REALITY -> RealityScreen(
                            ui = ui,
                            onSubTabSelected = vm::setRealitySubTab,
                            onCategorySelected = vm::setCategoryFilter,
                            onOpenEntity = vm::openEntity,
                            onOpenTrace = vm::openTrace,
                            onOpenFragmentationTab = {
                                vm.setTimelineSubTab(TimelineSubTab.FRAGMENTATION)
                                vm.selectTab(MainTab.TIMELINE)
                            },
                        )

                        MainTab.TIMELINE -> TimelineAuditScreen(
                            ui = ui,
                            onSubTabSelected = vm::setTimelineSubTab,
                            onOpenEntityById = vm::openEntity,
                            onOpenEntityByName = vm::openEntityByName,
                            onMergeEntities = vm::mergeEntitiesManual,
                            onClearLogs = vm::clearLogs,
                            onFormatLogsForClipboard = vm::formatLogsForClipboard,
                        )

                        MainTab.SEARCH -> SearchScreen(
                            ui = ui,
                            onQueryChanged = vm::updateSearchQuery,
                            onSelectRecentQuery = vm::selectRecentSearch,
                            onClearRecentQueries = vm::clearRecentSearches,
                            onOpenEntity = vm::openEntity,
                            onOpenTrace = vm::openTrace,
                        )
                    }
                }
            }
        }
    }

    if (ui.showVoiceSheet) {
        VoiceCaptureSheet(
            voice = ui.voice,
            activeJob = ui.activeJob,
            configuredProvider = ui.settings.voiceProvider,
            noiseReductionEnabled = ui.settings.noiseReductionEnabled,
            developerMode = ui.settings.developerMode,
            onStopRecording = vm::stopVoiceRecording,
            onMinimize = vm::minimizeVoiceProcessing,
            onCancel = vm::cancelVoiceCapture,
            onTranscriptChanged = vm::updateVoiceTranscript,
            onToggleCommitClassify = vm::toggleVoiceCommitClassify,
            onRunSideBranchPreview = vm::runSideBranchPreview,
            onCommit = vm::commitVoiceTranscript,
            onRetry = requestVoiceCapture,
            onSwitchToAndroidSpeech = vm::switchToAndroidSpeechFallback,
        )
    }

    ui.activeTrace?.let { trace ->
        ProvenanceSheet(
            trace = trace,
            onDismiss = vm::closeTrace,
            onOpenEntity = vm::openEntity,
        )
    }

    if (ui.showSettings) {
        SettingsDialog(
            current = ui.settings,
            geminiEnvKeyConfigured = ui.health?.geminiEnvKeyConfigured == true,
            onDismiss = { vm.setSettingsVisible(false) },
            onSave = vm::saveSettings,
            onLaunchOnboarding = vm::launchOnboarding,
        )
    }
}
