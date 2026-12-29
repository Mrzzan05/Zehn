package com.zehn.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zehn.app.data.ClassificationSideBranchDto
import com.zehn.app.data.EntityCategory
import com.zehn.app.data.IngestResponse
import com.zehn.app.data.TimelineEntryDto
import com.zehn.app.ui.ZehnUiState
import com.zehn.app.ui.components.SectionHeader
import com.zehn.app.ui.components.StatusPill
import com.zehn.app.ui.components.categoryColor
import com.zehn.app.ui.components.categoryIcon
import com.zehn.app.ui.components.formatCompactTimestamp
import com.zehn.app.ui.components.formatDurationMs
import com.zehn.app.ui.components.formatTripleChip
import com.zehn.app.ui.theme.ZehnColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    ui: ZehnUiState,
    onDraftChanged: (String) -> Unit,
    onSendDraft: () -> Unit,
    onRecordTapped: () -> Unit,
    onDismissVoiceNotice: () -> Unit,
    onDismissLastIngest: () -> Unit,
    onOpenCategory: (EntityCategory) -> Unit,
    onOpenEntityById: (Int) -> Unit,
    onOpenEntityByName: (String, String?) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenLogs: () -> Unit,
) {
    val recentEntries = ui.snapshot.timeline.asReversed().take(6)
    val countsByCategory = ui.snapshot.profiles.groupingBy {
        EntityCategory.fromEntityType(it.entity.entityType)
    }.eachCount()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. Voice-First Hero Record Card
        item {
            RecordHeroCard(
                voiceEnabled = ui.health?.voiceEnabled == true,
                onClick = onRecordTapped,
            )
        }

        if (ui.voiceStatusMessage != null) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = ZehnColors.AccentAmber.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, ZehnColors.AccentAmber.copy(alpha = 0.35f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = ui.voiceStatusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = ZehnColors.AccentAmber,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onDismissVoiceNotice, modifier = Modifier.size(28.dp)) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Dismiss",
                                tint = ZehnColors.AccentAmber,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        // 2. Fast Bilingual Capture Composer
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = ZehnColors.Surface,
                border = BorderStroke(1.dp, ZehnColors.Border),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Capture Observation",
                            style = MaterialTheme.typography.labelMedium,
                            color = ZehnColors.TextSecondary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusPill(text = ui.settings.model, color = ZehnColors.AccentSky)
                            if (ui.settings.classifyEnabled) {
                                StatusPill(text = "+classify", color = ZehnColors.AccentAmber)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = ui.draftText,
                            onValueChange = onDraftChanged,
                            modifier = Modifier.weight(1f),
                            enabled = !ui.isIngesting,
                            maxLines = 4,
                            placeholder = {
                                Text(
                                    text = "Type a fact or moment… | مثلاً: امروز با علی جلسه داشتم",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ZehnColors.TextMuted,
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ZehnColors.AccentSky,
                                unfocusedBorderColor = ZehnColors.Border,
                                focusedContainerColor = ZehnColors.Background,
                                unfocusedContainerColor = ZehnColors.Background,
                            ),
                        )
                        FilledIconButton(
                            onClick = onSendDraft,
                            enabled = ui.draftText.isNotBlank() && !ui.isIngesting,
                            modifier = Modifier.size(50.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = ZehnColors.AccentSky,
                                contentColor = Color(0xFF031522),
                            ),
                        ) {
                            if (ui.isIngesting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = Color(0xFF031522),
                                )
                            } else {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send")
                            }
                        }
                    }
                }
            }
        }

        // Error Banner (if any)
        if (ui.bannerError != null) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = ZehnColors.AccentCoral.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, ZehnColors.AccentCoral.copy(alpha = 0.4f)),
                ) {
                    Text(
                        text = ui.bannerError,
                        style = MaterialTheme.typography.bodySmall,
                        color = ZehnColors.AccentCoral,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }

        // Latest Ingestion Feedback (Reality + Isolated Classification Side Branch)
        if (ui.lastIngest != null) {
            item {
                LastIngestCard(
                    ingest = ui.lastIngest,
                    clientRttMs = ui.lastIngestClientRttMs,
                    onDismiss = onDismissLastIngest,
                    onOpenEntityById = onOpenEntityById,
                    onOpenLogs = onOpenLogs,
                )
            }
        }

        // 3. Today / Recent Observations Feed
        item {
            SectionHeader(
                title = "Today & Recent",
                trailing = "${ui.snapshot.counts.observations} observations",
            )
        }

        if (recentEntries.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = ZehnColors.Surface,
                    border = BorderStroke(1.dp, ZehnColors.Border),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "No observations yet",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "Write your first observation above, or open Settings to seed the bilingual demo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ZehnColors.TextSecondary,
                        )
                    }
                }
            }
        } else {
            items(recentEntries, key = { it.observation.id }) { entry ->
                RecentObservationCard(
                    entry = entry,
                    onOpenEntityByName = onOpenEntityByName,
                )
            }
        }

        // 4. Reality Categories Grid
        item {
            SectionHeader(
                title = "Reality",
                trailing = "${ui.snapshot.counts.entities} entities · ${ui.snapshot.counts.relationships} links",
            )
        }

        item {
            val primaryCategories = listOf(
                EntityCategory.PEOPLE,
                EntityCategory.PLACES_ORGS,
                EntityCategory.PROJECTS_TOPICS,
                EntityCategory.EVENTS,
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                primaryCategories.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        pair.forEach { cat ->
                            CategoryTile(
                                category = cat,
                                count = countsByCategory[cat] ?: 0,
                                modifier = Modifier.weight(1f),
                                onClick = { onOpenCategory(cat) },
                            )
                        }
                    }
                }
                val otherCount = countsByCategory[EntityCategory.OTHER] ?: 0
                if (otherCount > 0) {
                    CategoryTile(
                        category = EntityCategory.OTHER,
                        count = otherCount,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onOpenCategory(EntityCategory.OTHER) },
                    )
                }
            }
        }

        // 5. Quick Search Trigger
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenSearch),
                shape = RoundedCornerShape(16.dp),
                color = ZehnColors.SurfaceElevated,
                border = BorderStroke(1.dp, ZehnColors.Border),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search",
                        tint = ZehnColors.TextSecondary,
                    )
                    Text(
                        text = "Search Reality (English / فارسی)…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ZehnColors.TextMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordHeroCard(
    voiceEnabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = ZehnColors.Surface,
        border = BorderStroke(1.dp, ZehnColors.RecordRed.copy(alpha = 0.35f)),
    ) {
        Box(
            modifier = Modifier
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            ZehnColors.RecordRed.copy(alpha = 0.14f),
                            ZehnColors.Surface,
                        ),
                    ),
                )
                .padding(horizontal = 18.dp, vertical = 16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(ZehnColors.RecordRed.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(ZehnColors.RecordRed),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = "Record",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "● Record",
                            style = MaterialTheme.typography.titleMedium,
                            color = ZehnColors.TextPrimary,
                        )
                        StatusPill(
                            text = if (voiceEnabled) "Whisper Ready" else "Phase B Next",
                            color = if (voiceEnabled) ZehnColors.AccentEmerald else ZehnColors.AccentAmber,
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Voice -> Local Whisper STT -> Reality Engine",
                        style = MaterialTheme.typography.bodySmall,
                        color = ZehnColors.TextSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryTile(
    category: EntityCategory,
    count: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val accent = categoryColor(category)
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = ZehnColors.Surface,
        border = BorderStroke(1.dp, ZehnColors.Border),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = categoryIcon(category),
                    contentDescription = category.label,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = category.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = ZehnColors.TextPrimary,
                )
                Text(
                    text = "$count",
                    style = MaterialTheme.typography.bodySmall,
                    color = accent,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentObservationCard(
    entry: TimelineEntryDto,
    onOpenEntityByName: (String, String?) -> Unit,
) {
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
                    text = "Obs #${entry.observation.id}",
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
                text = entry.observation.rawText,
                style = MaterialTheme.typography.bodyLarge,
                color = ZehnColors.TextPrimary,
            )
            if (entry.assertions.isEmpty()) {
                Text(
                    text = "Observation stored · no structured assertions accepted",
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
                            text = formatTripleChip(a.subject, a.predicate, a.objectValue),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LastIngestCard(
    ingest: IngestResponse,
    clientRttMs: Double?,
    onDismiss: () -> Unit,
    onOpenEntityById: (Int) -> Unit,
    onOpenLogs: () -> Unit,
) {
    val ok = ingest.reality.status == "ok"
    val borderColor = if (ok) ZehnColors.AccentEmerald else ZehnColors.AccentCoral
    val totalMs = clientRttMs ?: ingest.telemetry?.totalMs
    val latencyColor = when {
        totalMs == null -> ZehnColors.TextSecondary
        totalMs < 3_500.0 -> ZehnColors.AccentEmerald
        totalMs < 12_000.0 -> ZehnColors.AccentAmber
        else -> ZehnColors.AccentCoral
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = ZehnColors.SurfaceElevated,
        border = BorderStroke(1.dp, borderColor.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusPill(
                        text = if (ok) "REALITY: STORED" else "REALITY: FAILED",
                        color = borderColor,
                    )
                    ingest.reality.observation?.let {
                        Text(
                            text = "Obs #${it.id}",
                            style = MaterialTheme.typography.labelMedium,
                            color = ZehnColors.TextSecondary,
                        )
                    }
                    if (totalMs != null) {
                        StatusPill(
                            text = formatDurationMs(totalMs),
                            color = latencyColor,
                            onClick = onOpenLogs,
                        )
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Dismiss",
                        tint = ZehnColors.TextMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            if (ingest.reality.error != null) {
                Text(
                    text = ingest.reality.error,
                    style = MaterialTheme.typography.bodySmall,
                    color = ZehnColors.AccentCoral,
                )
            }

            val stageSummary = buildString {
                append("accepted=${ingest.reality.outcomes.size}")
                append(" · drops=${ingest.reality.normalizationDrops + ingest.reality.validationDrops}")
                ingest.telemetry?.extractionMs?.let { append(" · extract ${formatDurationMs(it)}") }
                ingest.telemetry?.classificationMs?.let { append(" · classify ${formatDurationMs(it)}") }
            }
            Text(
                text = stageSummary,
                style = MaterialTheme.typography.bodySmall,
                color = ZehnColors.TextSecondary,
            )

            if (ingest.reality.outcomes.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ingest.reality.outcomes.forEach { o ->
                        StatusPill(
                            text = formatTripleChip(o.subject, o.predicate, o.objectValue),
                            color = ZehnColors.AccentSky,
                            onClick = o.subjectEntityId?.let { id -> { onOpenEntityById(id) } },
                        )
                    }
                }
            }

            ingest.classificationSideBranch?.let { branch ->
                ClassificationSideBranchCard(branch)
            }
        }
    }
}

@Composable
private fun ClassificationSideBranchCard(branch: ClassificationSideBranchDto) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = ZehnColors.AccentAmber.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, ZehnColors.AccentAmber.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(
                    text = "[6] SIDE BRANCH · NOT STORED",
                    color = ZehnColors.AccentAmber,
                )
                if (branch.errorType != null) {
                    Text(
                        text = branch.errorType,
                        style = MaterialTheme.typography.bodySmall,
                        color = ZehnColors.AccentCoral,
                    )
                }
            }
            branch.accepted.forEach { p ->
                val confText = p.confidence?.let { " (conf=${"%.2f".format(it)})" }.orEmpty()
                Text(
                    text = "[${p.semanticType}] ${p.subject ?: "?"} ${p.predicate} ${p.objectText ?: ""}$confText",
                    style = MaterialTheme.typography.bodySmall,
                    color = ZehnColors.TextPrimary,
                )
            }
            branch.dropped.forEach { d ->
                Text(
                    text = "drop ${d.reasonCode}: ${d.errorType}",
                    style = MaterialTheme.typography.bodySmall,
                    color = ZehnColors.AccentCoral,
                )
            }
        }
    }
}
