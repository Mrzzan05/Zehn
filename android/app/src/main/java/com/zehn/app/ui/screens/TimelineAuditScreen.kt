package com.zehn.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.zehn.app.data.AuditRecordDto
import com.zehn.app.data.FragmentationClusterDto
import com.zehn.app.data.TelemetryEntryDto
import com.zehn.app.data.TimelineEntryDto
import com.zehn.app.ui.DiagnosticLogEntry
import com.zehn.app.ui.TimelineSubTab
import com.zehn.app.ui.ZehnUiState
import com.zehn.app.ui.components.StatusPill
import com.zehn.app.ui.components.formatCompactTimestamp
import com.zehn.app.ui.components.formatDurationMs
import com.zehn.app.ui.components.formatTripleChip
import com.zehn.app.ui.theme.ZehnColors

@Composable
fun TimelineAuditScreen(
    ui: ZehnUiState,
    onSubTabSelected: (TimelineSubTab) -> Unit,
    onOpenEntityById: (Int) -> Unit,
    onOpenEntityByName: (String, String?) -> Unit,
    onClearLogs: () -> Unit,
    onFormatLogsForClipboard: () -> String,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = ui.timelineSubTab == TimelineSubTab.OBSERVATIONS,
                    onClick = { onSubTabSelected(TimelineSubTab.OBSERVATIONS) },
                    shape = SegmentedButtonDefaults.itemShape(0, 4),
                ) {
                    Text("Feed (${ui.snapshot.counts.observations})")
                }
                SegmentedButton(
                    selected = ui.timelineSubTab == TimelineSubTab.AUDIT,
                    onClick = { onSubTabSelected(TimelineSubTab.AUDIT) },
                    shape = SegmentedButtonDefaults.itemShape(1, 4),
                ) {
                    Text("Audit (${ui.snapshot.counts.auditDrops})")
                }
                SegmentedButton(
                    selected = ui.timelineSubTab == TimelineSubTab.FRAGMENTATION,
                    onClick = { onSubTabSelected(TimelineSubTab.FRAGMENTATION) },
                    shape = SegmentedButtonDefaults.itemShape(2, 4),
                ) {
                    Text("Frag (${ui.snapshot.counts.fragmentationClusters})")
                }
                SegmentedButton(
                    selected = ui.timelineSubTab == TimelineSubTab.LOGS,
                    onClick = { onSubTabSelected(TimelineSubTab.LOGS) },
                    shape = SegmentedButtonDefaults.itemShape(3, 4),
                ) {
                    Text("Logs (${ui.clientLogs.size})")
                }
            }
        }

        when (ui.timelineSubTab) {
            TimelineSubTab.OBSERVATIONS -> TimelineList(
                entries = ui.snapshot.timeline.asReversed(),
                onOpenEntityByName = onOpenEntityByName,
            )

            TimelineSubTab.AUDIT -> AuditList(records = ui.snapshot.audit.records.asReversed())

            TimelineSubTab.FRAGMENTATION -> FragmentationList(
                clusters = ui.snapshot.fragmentation,
                onOpenEntityById = onOpenEntityById,
            )

            TimelineSubTab.LOGS -> DiagnosticLogsView(
                clientLogs = ui.clientLogs,
                serverLogs = ui.serverLogs,
                onClearLogs = onClearLogs,
                onFormatLogsForClipboard = onFormatLogsForClipboard,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimelineList(
    entries: List<TimelineEntryDto>,
    onOpenEntityByName: (String, String?) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (entries.isEmpty()) {
            item {
                EmptyBox("No observations recorded yet.")
            }
        } else {
            items(entries, key = { it.observation.id }) { entry ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = ZehnColors.Surface,
                    border = BorderStroke(1.dp, ZehnColors.Border),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Observation #${entry.observation.id}",
                                style = MaterialTheme.typography.labelMedium,
                                color = ZehnColors.AccentSky,
                            )
                            Text(
                                text = formatCompactTimestamp(entry.observation.createdAt),
                                style = MaterialTheme.typography.bodySmall,
                                color = ZehnColors.TextMuted,
                            )
                        }
                        Text(
                            text = "“${entry.observation.rawText}”",
                            style = MaterialTheme.typography.bodyLarge,
                            color = ZehnColors.TextPrimary,
                        )
                        if (entry.assertions.isEmpty()) {
                            Text(
                                text = "↳ (no assertions stored)",
                                style = MaterialTheme.typography.bodySmall,
                                color = ZehnColors.TextMuted,
                            )
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                entry.assertions.forEach { a ->
                                    StatusPill(
                                        text = "#${a.id} [${a.assertionType}] ${formatTripleChip(a.subject, a.predicate, a.objectValue)}",
                                        color = if (a.assertionType == "relationship") {
                                            ZehnColors.AccentEmerald
                                        } else {
                                            ZehnColors.AccentViolet
                                        },
                                        onClick = { onOpenEntityByName(a.subject, a.subjectType) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuditList(records: List<AuditRecordDto>) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (records.isEmpty()) {
            item {
                EmptyBox("No Semantic Firewall drops recorded in audit.db.")
            }
        } else {
            items(records, key = { it.id }) { rec ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = ZehnColors.Surface,
                    border = BorderStroke(1.dp, ZehnColors.AccentAmber.copy(alpha = 0.35f)),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            StatusPill(
                                text = "Drop #${rec.id} · ${rec.stage}",
                                color = ZehnColors.AccentAmber,
                            )
                            Text(
                                text = "Obs #${rec.observationId} · v${rec.snapshotVersion}",
                                style = MaterialTheme.typography.bodySmall,
                                color = ZehnColors.TextMuted,
                            )
                        }
                        Text(
                            text = rec.reasonPreview,
                            style = MaterialTheme.typography.bodyMedium,
                            color = ZehnColors.TextPrimary,
                        )
                        Text(
                            text = "payload: ${rec.payloadPreview}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = ZehnColors.TextSecondary,
                        )
                        Text(
                            text = "sha256: ${rec.payloadHash.take(24)}… (truncated=${rec.payloadTruncated})",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = ZehnColors.TextMuted,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FragmentationList(
    clusters: List<FragmentationClusterDto>,
    onOpenEntityById: (Int) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (clusters.isEmpty()) {
            item {
                EmptyBox("No entity fragmentation clusters detected.")
            }
        } else {
            items(clusters, key = { "${it.entityType}:${it.normalizedKey}" }) { cluster ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = ZehnColors.Surface,
                    border = BorderStroke(1.dp, ZehnColors.AccentAmber.copy(alpha = 0.4f)),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatusPill(
                            text = "Possible Fragmentation · ${cluster.entityType}",
                            color = ZehnColors.AccentAmber,
                        )
                        Text(
                            text = "Normalized key: ${cluster.normalizedKey}",
                            style = MaterialTheme.typography.bodySmall,
                            color = ZehnColors.TextSecondary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            cluster.entityIds.zip(cluster.names).forEach { (id, name) ->
                                StatusPill(
                                    text = "#$id \"$name\"",
                                    color = ZehnColors.AccentSky,
                                    onClick = { onOpenEntityById(id) },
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
private fun DiagnosticLogsView(
    clientLogs: List<DiagnosticLogEntry>,
    serverLogs: List<TelemetryEntryDto>,
    onClearLogs: () -> Unit,
    onFormatLogsForClipboard: () -> String,
) {
    val clipboard = LocalClipboardManager.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Processing & Timing Logs",
                    style = MaterialTheme.typography.titleSmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        clipboard.setText(AnnotatedString(onFormatLogsForClipboard()))
                    }) {
                        Text("Copy")
                    }
                    OutlinedButton(onClick = onClearLogs) {
                        Text("Clear")
                    }
                }
            }
        }

        if (clientLogs.isEmpty() && serverLogs.isEmpty()) {
            item {
                EmptyBox("No timing or error logs yet. Send an observation to see stage latency breakdown.")
            }
        }

        items(clientLogs, key = { it.id }) { log ->
            val rtt = log.clientRttMs ?: log.serverTotalMs
            val statusColor = when {
                log.status != "ok" -> ZehnColors.AccentCoral
                rtt != null && rtt >= 10_000.0 -> ZehnColors.AccentAmber
                else -> ZehnColors.AccentEmerald
            }
            val statusText = when {
                log.status != "ok" -> "ERROR"
                rtt != null && rtt >= 10_000.0 -> "SLOW"
                else -> "OK"
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = ZehnColors.Surface,
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StatusPill(text = "$statusText · ${log.event}", color = statusColor)
                            log.observationId?.let {
                                StatusPill(text = "Obs #$it", color = ZehnColors.AccentSky)
                            }
                        }
                        Text(
                            text = formatCompactTimestamp(log.timestampIso),
                            style = MaterialTheme.typography.bodySmall,
                            color = ZehnColors.TextMuted,
                        )
                    }
                    if (log.detail.isNotBlank()) {
                        Text(
                            text = log.detail,
                            style = MaterialTheme.typography.bodyMedium,
                            color = ZehnColors.TextPrimary,
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        log.clientRttMs?.let {
                            StatusPill("RTT ${formatDurationMs(it)}", ZehnColors.AccentSky)
                        }
                        log.serverTotalMs?.let {
                            StatusPill("Srv ${formatDurationMs(it)}", ZehnColors.AccentViolet)
                        }
                        log.sttMs?.let {
                            StatusPill("STT ${formatDurationMs(it)}", ZehnColors.AccentEmerald)
                        }
                        log.extractionMs?.let {
                            StatusPill("Ext ${formatDurationMs(it)}", ZehnColors.AccentEmerald)
                        }
                        log.classificationMs?.let {
                            StatusPill("Cls ${formatDurationMs(it)}", ZehnColors.AccentAmber)
                        }
                        log.providerAttempts?.takeIf { it > 0 }?.let {
                            StatusPill("tries=$it", ZehnColors.TextSecondary)
                        }
                        log.dropsCount?.takeIf { it > 0 }?.let {
                            StatusPill("drops=$it", ZehnColors.AccentAmber)
                        }
                    }
                    Text(
                        text = "${log.model} · ${log.providerUrl}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = ZehnColors.TextMuted,
                    )
                    if (!log.error.isNullOrBlank()) {
                        Text(
                            text = log.error,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = ZehnColors.AccentCoral,
                        )
                    }
                }
            }
        }

        if (serverLogs.isNotEmpty()) {
            item {
                Text(
                    text = "Server Ring Buffer (${serverLogs.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = ZehnColors.TextSecondary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            items(serverLogs, key = { "srv-${it.id}" }) { srv ->
                val color = if (srv.status == "ok") ZehnColors.AccentEmerald else ZehnColors.AccentCoral
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = ZehnColors.SurfaceElevated,
                    border = BorderStroke(1.dp, ZehnColors.Border),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "#${srv.id} · ${srv.model} · ${formatDurationMs(srv.totalMs)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = color,
                            )
                            Text(
                                text = formatCompactTimestamp(srv.timestamp),
                                style = MaterialTheme.typography.bodySmall,
                                color = ZehnColors.TextMuted,
                            )
                        }
                        Text(
                            text = "ext=${formatDurationMs(srv.extractionMs)} · cls=${formatDurationMs(srv.classificationMs)} · accepted=${srv.acceptedCount} · tries=${srv.providerAttempts}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = ZehnColors.TextSecondary,
                        )
                        if (!srv.error.isNullOrBlank()) {
                            Text(
                                text = srv.error,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = ZehnColors.AccentCoral,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyBox(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = ZehnColors.Surface,
        border = BorderStroke(1.dp, ZehnColors.Border),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = ZehnColors.TextSecondary,
            modifier = Modifier.padding(18.dp),
        )
    }
}
