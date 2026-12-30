package com.zehn.app.ui.screens

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.zehn.app.data.AuditRecordDto
import com.zehn.app.data.ClientSettings
import com.zehn.app.data.FragmentationClusterDto
import com.zehn.app.data.HealthResponse
import com.zehn.app.data.TelemetryEntryDto
import com.zehn.app.data.TimelineEntryDto
import com.zehn.app.ui.DiagnosticLogEntry
import com.zehn.app.ui.TimelineSubTab
import com.zehn.app.ui.ZehnUiState
import com.zehn.app.ui.components.formatCompactTimestamp
import com.zehn.app.ui.components.formatDurationMs
import com.zehn.app.ui.components.formatTripleChip
import com.zehn.app.ui.theme.ZehnSpacing
import com.zehn.app.ui.theme.ZehnTheme
import com.zehn.app.ui.theme.toPersianDigits

@Composable
fun TimelineAuditScreen(
    ui: ZehnUiState,
    onSubTabSelected: (TimelineSubTab) -> Unit,
    onOpenEntityById: (Int) -> Unit,
    onOpenEntityByName: (String, String?) -> Unit,
    onMergeEntities: (sourceIds: List<Int>, targetId: Int, targetName: String) -> Unit,
    onClearLogs: () -> Unit,
    onFormatLogsForClipboard: () -> String,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ZehnSpacing.screenHorizontal, vertical = ZehnSpacing.md),
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = ui.timelineSubTab == TimelineSubTab.OBSERVATIONS,
                    onClick = { onSubTabSelected(TimelineSubTab.OBSERVATIONS) },
                    shape = SegmentedButtonDefaults.itemShape(0, 4),
                ) {
                    Text("مشاهدات", maxLines = 1)
                }
                SegmentedButton(
                    selected = ui.timelineSubTab == TimelineSubTab.AUDIT,
                    onClick = { onSubTabSelected(TimelineSubTab.AUDIT) },
                    shape = SegmentedButtonDefaults.itemShape(1, 4),
                ) {
                    Text("ممیزی (${ui.snapshot.counts.auditDrops.toPersianDigits()})", maxLines = 1)
                }
                SegmentedButton(
                    selected = ui.timelineSubTab == TimelineSubTab.FRAGMENTATION,
                    onClick = { onSubTabSelected(TimelineSubTab.FRAGMENTATION) },
                    shape = SegmentedButtonDefaults.itemShape(2, 4),
                ) {
                    Text("مشابه (${ui.snapshot.counts.fragmentationClusters.toPersianDigits()})", maxLines = 1)
                }
                SegmentedButton(
                    selected = ui.timelineSubTab == TimelineSubTab.LOGS,
                    onClick = { onSubTabSelected(TimelineSubTab.LOGS) },
                    shape = SegmentedButtonDefaults.itemShape(3, 4),
                ) {
                    Text("DevTools", maxLines = 1)
                }
            }
        }

        AnimatedContent(
            targetState = ui.timelineSubTab,
            label = "timeline_subtab",
            modifier = Modifier.weight(1f),
        ) { subTab ->
            when (subTab) {
                TimelineSubTab.OBSERVATIONS -> TimelineFeedView(
                    entries = ui.snapshot.timeline.asReversed(),
                    onOpenEntityByName = onOpenEntityByName,
                )

                TimelineSubTab.AUDIT -> AuditDropsView(
                    records = ui.snapshot.audit.records.asReversed(),
                )

                TimelineSubTab.FRAGMENTATION -> FragmentationClustersView(
                    clusters = ui.snapshot.fragmentation,
                    isCurating = ui.isCurating,
                    onOpenEntityById = onOpenEntityById,
                    onMergeEntities = onMergeEntities,
                )

                TimelineSubTab.LOGS -> DevToolsTimelineView(
                    health = ui.health,
                    developerMode = ui.settings.developerMode,
                    clientLogs = ui.clientLogs,
                    serverLogs = ui.serverLogs,
                    onClearLogs = onClearLogs,
                    onFormatLogsForClipboard = onFormatLogsForClipboard,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimelineFeedView(
    entries: List<TimelineEntryDto>,
    onOpenEntityByName: (String, String?) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = ZehnSpacing.screenHorizontal, vertical = ZehnSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(ZehnSpacing.md),
    ) {
        if (entries.isEmpty()) {
            item { TonalEmptyBanner("هنوز مشاهده‌ای ثبت نشده است.") }
        } else {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = colors.surfaceContainerLow,
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        entries.forEachIndexed { idx, entry ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = ZehnSpacing.lg, vertical = ZehnSpacing.md),
                                verticalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "Obs #${entry.observation.id}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.primary,
                                    )
                                    Text(
                                        text = formatCompactTimestamp(entry.observation.createdAt).toPersianDigits(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = semantic.mutedText,
                                    )
                                }
                                Text(
                                    text = "«${entry.observation.rawText}»",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.onSurface,
                                )
                                if (entry.assertions.isEmpty()) {
                                    Text(
                                        text = "مشاهده ذخیره شد · ادعای ساختاری ثبت نشد",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = semantic.mutedText,
                                    )
                                } else {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.xs + 2.dp),
                                        verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs + 2.dp),
                                    ) {
                                        entry.assertions.forEach { a ->
                                            val isRel = a.assertionType == "relationship"
                                            Surface(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .clickable { onOpenEntityByName(a.subject, a.subjectType) },
                                                shape = CircleShape,
                                                color = if (isRel) colors.secondaryContainer else colors.tertiaryContainer,
                                            ) {
                                                Text(
                                                    text = formatTripleChip(a.subject, a.predicate, a.objectValue),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (isRel) colors.onSecondaryContainer else colors.onTertiaryContainer,
                                                    modifier = Modifier.padding(
                                                        horizontal = ZehnSpacing.md,
                                                        vertical = ZehnSpacing.xs + 1.dp,
                                                    ),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (idx < entries.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = ZehnSpacing.lg),
                                    color = colors.outlineVariant.copy(alpha = 0.65f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuditDropsView(records: List<AuditRecordDto>) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = ZehnSpacing.screenHorizontal, vertical = ZehnSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(ZehnSpacing.md),
    ) {
        if (records.isEmpty()) {
            item { TonalEmptyBanner("هیچ ادعای ردشده‌ای در ممیزی فایروال (audit.db) ثبت نشده است.") }
        } else {
            items(records, key = { it.id }) { rec ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = colors.surfaceContainerLow,
                ) {
                    Column(
                        modifier = Modifier.padding(ZehnSpacing.lg),
                        verticalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = semantic.warningContainer,
                            ) {
                                Text(
                                    text = "Drop #${rec.id} · ${rec.stage}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = semantic.warningAccent,
                                    modifier = Modifier.padding(
                                        horizontal = ZehnSpacing.md,
                                        vertical = ZehnSpacing.xs,
                                    ),
                                )
                            }
                            Text(
                                text = "Obs #${rec.observationId} · v${rec.snapshotVersion}",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.mutedText,
                            )
                        }
                        Text(
                            text = rec.reasonPreview,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurface,
                        )
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.small,
                            color = colors.surfaceContainer,
                        ) {
                            Column(
                                modifier = Modifier.padding(ZehnSpacing.md),
                                verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
                            ) {
                                Text(
                                    text = "payload: ${rec.payloadPreview}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = colors.onSurfaceVariant,
                                )
                                Text(
                                    text = "sha256: ${rec.payloadHash.take(24)}…",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = semantic.mutedText,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FragmentationClustersView(
    clusters: List<FragmentationClusterDto>,
    isCurating: Boolean,
    onOpenEntityById: (Int) -> Unit,
    onMergeEntities: (sourceIds: List<Int>, targetId: Int, targetName: String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic
    var clusterToMerge by remember { mutableStateOf<FragmentationClusterDto?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = ZehnSpacing.screenHorizontal, vertical = ZehnSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(ZehnSpacing.md),
    ) {
        if (clusters.isEmpty()) {
            item { TonalEmptyBanner("خوشهٔ تکه‌تکه‌شدنی شناسایی نشده است.") }
        } else {
            items(clusters, key = { "${it.entityType}:${it.normalizedKey}" }) { cluster ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = colors.surfaceContainerLow,
                ) {
                    Column(
                        modifier = Modifier.padding(ZehnSpacing.lg),
                        verticalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = semantic.warningContainer,
                            ) {
                                Text(
                                    text = "احتمال مشابهت · ${cluster.entityType}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = semantic.warningAccent,
                                    modifier = Modifier.padding(
                                        horizontal = ZehnSpacing.md,
                                        vertical = ZehnSpacing.xs,
                                    ),
                                )
                            }
                            if (cluster.entityIds.size >= 2) {
                                OutlinedButton(
                                    enabled = !isCurating,
                                    onClick = { clusterToMerge = cluster },
                                    modifier = Modifier.defaultMinSize(minHeight = 40.dp),
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.MergeType, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(" ادغام دستی")
                                }
                            }
                        }
                        Text(
                            text = "کلید نرمال‌شده: ${cluster.normalizedKey} (هیچ ادغامی بدون تأیید شما انجام نمی‌شود)",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                            verticalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                        ) {
                            cluster.entityIds.zip(cluster.names).forEach { (id, name) ->
                                Surface(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { onOpenEntityById(id) },
                                    shape = CircleShape,
                                    color = colors.primaryContainer,
                                ) {
                                    Text(
                                        text = "#$id «$name»",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.onPrimaryContainer,
                                        modifier = Modifier.padding(
                                            horizontal = ZehnSpacing.md,
                                            vertical = ZehnSpacing.xs + 2.dp,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    clusterToMerge?.let { cluster ->
        val pairs = cluster.entityIds.zip(cluster.names)
        var selectedTargetId by remember(cluster) { mutableStateOf(pairs.firstOrNull()?.first) }
        AlertDialog(
            onDismissRequest = { clusterToMerge = null },
            title = { Text("ادغام دستی موجودیت‌های مشابه") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(ZehnSpacing.sm)) {
                    Text(
                        text = "موجودیت اصلی (مقصد) را انتخاب کنید. بقیهٔ موارد به آن متصل می‌شوند و این عملیات کاملاً قابل بازگردانی (Undo) است:",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    pairs.forEach { (id, name) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .clickable { selectedTargetId = id }
                                .padding(vertical = ZehnSpacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selectedTargetId == id,
                                onClick = { selectedTargetId = id },
                            )
                            Text(
                                text = "#$id · $name",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurface,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = selectedTargetId != null,
                    onClick = {
                        val targetId = selectedTargetId ?: return@Button
                        val targetName = pairs.firstOrNull { it.first == targetId }?.second ?: "#$targetId"
                        val sources = cluster.entityIds.filter { it != targetId }
                        clusterToMerge = null
                        onMergeEntities(sources, targetId, targetName)
                    },
                ) {
                    Text("تأیید و ادغام")
                }
            },
            dismissButton = {
                TextButton(onClick = { clusterToMerge = null }) {
                    Text("انصراف")
                }
            },
        )
    }
}

@Composable
private fun DevToolsTimelineView(
    health: HealthResponse?,
    developerMode: Boolean,
    clientLogs: List<DiagnosticLogEntry>,
    serverLogs: List<TelemetryEntryDto>,
    onClearLogs: () -> Unit,
    onFormatLogsForClipboard: () -> String,
) {
    val clipboard = LocalClipboardManager.current
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic

    val isServerStale = health != null &&
        health.apiVersion.isNotBlank() &&
        health.apiVersion < ClientSettings.EXPECTED_MIN_API_VERSION

    val avgStt = remember(clientLogs) {
        val vals = clientLogs.mapNotNull { it.sttMs }
        if (vals.isEmpty()) null else vals.average()
    }
    val avgExt = remember(clientLogs) {
        val vals = clientLogs.mapNotNull { it.extractionMs }
        if (vals.isEmpty()) null else vals.average()
    }
    val errorCount = remember(clientLogs) { clientLogs.count { it.status != "ok" } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = ZehnSpacing.screenHorizontal, vertical = ZehnSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(ZehnSpacing.md),
    ) {
        // Stale server warning banner (catches uvicorn not restarted!)
        if (isServerStale) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = semantic.warningContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(ZehnSpacing.md),
                        horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = semantic.warningAccent,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "نسخهٔ سرور قدیمی است (v${health?.apiVersion} در برابر v${ClientSettings.EXPECTED_MIN_API_VERSION}). لطفاً سرور uvicorn را ری‌استارت کنید.",
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.warningAccent,
                        )
                    }
                }
            }
        }

        // DevTools Summary Strip
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = colors.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier.padding(ZehnSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(ZehnSpacing.md),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = "تایم‌لاین عملکرد و DevTools",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onSurface,
                            )
                            Text(
                                text = "API v${health?.apiVersion?.ifBlank { "—" } ?: "offline"} · ${if (developerMode) "حالت توسعه‌دهنده فعال" else "نمای استاندارد"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.mutedText,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.xs)) {
                            OutlinedButton(
                                onClick = { clipboard.setText(AnnotatedString(onFormatLogsForClipboard())) },
                                modifier = Modifier.defaultMinSize(minHeight = 40.dp),
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(" کپی")
                            }
                            OutlinedButton(
                                onClick = onClearLogs,
                                modifier = Modifier.defaultMinSize(minHeight = 40.dp),
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                    ) {
                        DevMetricBox("رویدادها", clientLogs.size.toPersianDigits(), colors.primary, Modifier.weight(1f))
                        DevMetricBox("خطاها", errorCount.toPersianDigits(), if (errorCount > 0) semantic.errorAccent else semantic.truthAccent, Modifier.weight(1f))
                        DevMetricBox("میانگین STT", formatDurationMs(avgStt), semantic.truthAccent, Modifier.weight(1f))
                        DevMetricBox("استخراج", formatDurationMs(avgExt), semantic.warningAccent, Modifier.weight(1f))
                    }
                }
            }
        }

        if (clientLogs.isEmpty() && serverLogs.isEmpty()) {
            item {
                TonalEmptyBanner("هنوز رویداد زمان‌بندی ثبت نشده است. با ثبت اولین مشاهدهٔ صوتی یا متنی، نمودار مرحله‌به‌مرحله در اینجا ظاهر می‌شود.")
            }
        }

        items(clientLogs, key = { it.id }) { log ->
            PerformanceTimelineCard(log = log, expandTechDetailsByDefault = developerMode)
        }

        if (developerMode && serverLogs.isNotEmpty()) {
            item {
                Text(
                    text = "بافر زندهٔ سرور (${serverLogs.size.toPersianDigits()})",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = ZehnSpacing.sm),
                )
            }
            items(serverLogs, key = { "srv-${it.id}" }) { srv ->
                val accent = if (srv.status == "ok") semantic.truthAccent else semantic.errorAccent
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = colors.surfaceContainer,
                ) {
                    Column(
                        modifier = Modifier.padding(ZehnSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "#${srv.id} · ${srv.event} · ${srv.model}",
                                style = MaterialTheme.typography.labelMedium,
                                color = accent,
                            )
                            Text(
                                text = formatDurationMs(srv.totalMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurface,
                            )
                        }
                        Text(
                            text = "stt=${formatDurationMs(srv.sttMs)} · ext=${formatDurationMs(srv.extractionMs)} · cls=${formatDurationMs(srv.classificationMs)} · acc=${srv.acceptedCount}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = colors.onSurfaceVariant,
                        )
                        if (!srv.fallbackReason.isNullOrBlank()) {
                            Text(
                                text = "fallback: ${srv.fallbackReason}",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.warningAccent,
                            )
                        }
                        if (!srv.error.isNullOrBlank()) {
                            Text(
                                text = srv.error,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = semantic.errorAccent,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DevMetricBox(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(vertical = ZehnSpacing.sm, horizontal = ZehnSpacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = ZehnTheme.semantic.mutedText,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PerformanceTimelineCard(
    log: DiagnosticLogEntry,
    expandTechDetailsByDefault: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic
    var expanded by remember(log.id, expandTechDetailsByDefault) { mutableStateOf(expandTechDetailsByDefault) }

    val totalRef = (log.clientRttMs ?: log.serverTotalMs ?: log.sttMs ?: 1.0).coerceAtLeast(1.0)
    val statusColor = when {
        log.status != "ok" -> semantic.errorAccent
        totalRef >= 10_000.0 -> semantic.warningAccent
        else -> semantic.truthAccent
    }
    val statusBg = when {
        log.status != "ok" -> semantic.errorContainer
        totalRef >= 10_000.0 -> semantic.warningContainer
        else -> semantic.truthContainer
    }
    val statusLabel = when {
        log.status != "ok" -> "خطا"
        totalRef >= 10_000.0 -> "کند"
        else -> "موفق"
    }

    val stages = buildList {
        log.sttMs?.let { add(Triple("تبدیل گفتار (STT)", it, semantic.truthAccent)) }
        log.extractionMs?.let { add(Triple("استخراج معنایی (LLM)", it, colors.primary)) }
        log.classificationMs?.let { add(Triple("شاخهٔ دسته‌بندی", it, semantic.warningAccent)) }
        log.serverTotalMs?.let { srv ->
            val overhead = (srv - (log.extractionMs ?: 0.0) - (log.classificationMs ?: 0.0)).coerceAtLeast(0.0)
            if (overhead > 1.0 && log.extractionMs != null) {
                add(Triple("ثبت واقعیت و اسنپ‌شات", overhead, colors.tertiary))
            }
        }
        log.clientRttMs?.let { add(Triple("زمان کل رفت‌وبرگشت (RTT)", it, statusColor)) }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .clip(MaterialTheme.shapes.large)
            .clickable { expanded = !expanded },
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(ZehnSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.xs + 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(shape = CircleShape, color = statusBg) {
                        Text(
                            text = "$statusLabel · ${log.event}",
                            style = MaterialTheme.typography.labelMedium,
                            color = statusColor,
                            modifier = Modifier.padding(horizontal = ZehnSpacing.md, vertical = ZehnSpacing.xs),
                        )
                    }
                    log.observationId?.let { id ->
                        Surface(shape = CircleShape, color = colors.primaryContainer) {
                            Text(
                                text = "Obs #$id",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = ZehnSpacing.sm, vertical = ZehnSpacing.xs),
                            )
                        }
                    }
                }
                Text(
                    text = formatCompactTimestamp(log.timestampIso).toPersianDigits(),
                    style = MaterialTheme.typography.labelSmall,
                    color = semantic.mutedText,
                )
            }

            if (log.detail.isNotBlank()) {
                Text(
                    text = log.detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                )
            }

            // Visual Stage-by-Stage Performance Bars
            if (stages.isNotEmpty()) {
                val maxBar = stages.maxOf { it.second }.coerceAtLeast(1.0)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .background(colors.surfaceContainer)
                        .padding(ZehnSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                ) {
                    stages.forEach { (label, ms, barColor) ->
                        val fraction = (ms / maxBar).toFloat().coerceIn(0.06f, 1f)
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                )
                                Text(
                                    text = formatDurationMs(ms),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = barColor,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(colors.surfaceContainerHighest),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fraction)
                                        .height(5.dp)
                                        .clip(CircleShape)
                                        .background(barColor),
                                )
                            }
                        }
                    }
                }
            }

            if (expanded) {
                Text(
                    text = buildString {
                        append("model=${log.model} · via=${log.providerUrl}")
                        log.acceptedCount?.let { append(" · accepted=$it") }
                        log.dropsCount?.takeIf { it > 0 }?.let { append(" · drops=$it") }
                        log.providerAttempts?.takeIf { it > 0 }?.let { append(" · tries=$it") }
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = semantic.mutedText,
                )
            }

            if (!log.error.isNullOrBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                    color = semantic.errorContainer,
                ) {
                    Text(
                        text = log.error,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = semantic.errorAccent,
                        modifier = Modifier.padding(ZehnSpacing.md),
                    )
                }
            }
        }
    }
}

@Composable
private fun TonalEmptyBanner(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(ZehnSpacing.xl),
        )
    }
}

@Preview(name = "DevTools Timeline Dark (fa)", locale = "fa", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun DevToolsTimelineDarkPreview() {
    val sampleLogs = listOf(
        DiagnosticLogEntry(
            id = "c-1",
            timestampIso = "2026-12-30T10:15:00+00:00",
            source = "client+server",
            event = "ingest_voice_commit",
            status = "ok",
            model = "gemini-2.5-flash",
            providerUrl = "android-speech",
            observationId = 17,
            detail = "امروز با علی دربارهٔ معماری ذهن جلسه داشتیم.",
            clientRttMs = 1480.0,
            serverTotalMs = 1320.0,
            sttMs = 420.0,
            extractionMs = 890.0,
            classificationMs = 310.0,
            acceptedCount = 2,
            providerAttempts = 1,
        ),
    )
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        ZehnTheme(darkTheme = true) {
            TimelineAuditScreen(
                ui = ZehnUiState(
                    timelineSubTab = TimelineSubTab.LOGS,
                    health = HealthResponse(apiVersion = "0.7.0"),
                    clientLogs = sampleLogs,
                ),
                onSubTabSelected = {},
                onOpenEntityById = {},
                onOpenEntityByName = { _, _ -> },
                onMergeEntities = { _, _, _ -> },
                onClearLogs = {},
                onFormatLogsForClipboard = { "" },
            )
        }
    }
}
