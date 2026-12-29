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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zehn.app.data.AttributeProvenanceDto
import com.zehn.app.data.EntityCategory
import com.zehn.app.data.EntityProfileDto
import com.zehn.app.data.FragmentationClusterDto
import com.zehn.app.data.RelationshipViewDto
import com.zehn.app.data.SnapshotResponse
import com.zehn.app.data.displayString
import com.zehn.app.ui.components.SectionHeader
import com.zehn.app.ui.components.StatusPill
import com.zehn.app.ui.components.categoryColor
import com.zehn.app.ui.components.categoryIcon
import com.zehn.app.ui.components.formatCompactTimestamp
import com.zehn.app.ui.theme.ZehnColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntityProfileScreen(
    profile: EntityProfileDto?,
    isLoading: Boolean,
    snapshot: SnapshotResponse,
    onBack: () -> Unit,
    onOpenEntity: (Int) -> Unit,
    onOpenTrace: (Int) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Back navigation header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = "Entity Profile",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            StatusPill(text = "READ-ONLY", color = ZehnColors.AccentEmerald)
        }

        if (profile == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (isLoading) {
                    CircularProgressIndicator(color = ZehnColors.AccentSky)
                } else {
                    Text("Entity not found.", color = ZehnColors.TextSecondary)
                }
            }
            return
        }

        val category = EntityCategory.fromEntityType(profile.entity.entityType)
        val accent = categoryColor(category)
        val relatedClusters: List<FragmentationClusterDto> = remember(snapshot.fragmentation, profile.entity.id) {
            snapshot.fragmentation.filter { profile.entity.id in it.entityIds }
        }
        val supportingObs = remember(snapshot.timeline, profile.supportingObservationIds) {
            val idSet = profile.supportingObservationIds.toSet()
            snapshot.timeline.filter { it.observation.id in idSet }.asReversed()
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Identity Hero Header
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = ZehnColors.Surface,
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = categoryIcon(category),
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile.entity.name,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = ZehnColors.TextPrimary,
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    StatusPill(text = profile.entity.entityType, color = accent)
                                    Text(
                                        text = "#${profile.entity.id}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ZehnColors.TextMuted,
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MetricMiniTile("Known facts", "${profile.attributes.size}", Modifier.weight(1f))
                            MetricMiniTile(
                                "Links",
                                "${profile.outgoing.size + profile.incoming.size}",
                                Modifier.weight(1f),
                            )
                            MetricMiniTile(
                                "Sources",
                                "${profile.supportingObservationIds.size}",
                                Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            // Fragmentation Diagnostic Banner (if applicable)
            if (relatedClusters.isNotEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = ZehnColors.AccentAmber.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, ZehnColors.AccentAmber.copy(alpha = 0.4f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = ZehnColors.AccentAmber,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "Potential Entity Fragmentation",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ZehnColors.AccentAmber,
                                )
                            }
                            Text(
                                text = "Read-only diagnostic: Zehn preserves distinct entity identities and never silently auto-merges them.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ZehnColors.TextSecondary,
                            )
                            relatedClusters.forEach { cluster ->
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    cluster.entityIds.zip(cluster.names).forEach { (id, name) ->
                                        StatusPill(
                                            text = "#$id $name",
                                            color = if (id == profile.entity.id) {
                                                ZehnColors.AccentSky
                                            } else {
                                                ZehnColors.AccentAmber
                                            },
                                            onClick = if (id != profile.entity.id) {
                                                { onOpenEntity(id) }
                                            } else {
                                                null
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Known Facts (RFC-004 §11 Attribute Evolution)
            item {
                SectionHeader(
                    title = "Known Facts & Evolution",
                    trailing = "${profile.attributes.size}",
                )
            }
            if (profile.attributes.isEmpty()) {
                item {
                    EmptySectionCard("No attributes recorded for this entity yet.")
                }
            } else {
                items(profile.attributes, key = { it.key }) { attr ->
                    AttributeEvolutionCard(attr)
                }
            }

            // Relationships
            item {
                SectionHeader(
                    title = "Relationships",
                    trailing = "${profile.outgoing.size} out · ${profile.incoming.size} in",
                )
            }
            if (profile.outgoing.isEmpty() && profile.incoming.isEmpty()) {
                item {
                    EmptySectionCard("No relationships linked to this entity yet.")
                }
            } else {
                items(profile.outgoing, key = { "out-${it.relationshipId}" }) { rel ->
                    RelationshipRowCard(
                        rel = rel,
                        isOutgoing = true,
                        onOpenCounterpart = { onOpenEntity(rel.targetEntityId) },
                        onOpenTrace = { onOpenTrace(rel.relationshipId) },
                    )
                }
                items(profile.incoming, key = { "in-${it.relationshipId}" }) { rel ->
                    RelationshipRowCard(
                        rel = rel,
                        isOutgoing = false,
                        onOpenCounterpart = { onOpenEntity(rel.sourceEntityId) },
                        onOpenTrace = { onOpenTrace(rel.relationshipId) },
                    )
                }
            }

            // Supporting Observations (Sources)
            item {
                SectionHeader(
                    title = "Supporting Observations (Sources)",
                    trailing = "${supportingObs.size}",
                )
            }
            if (supportingObs.isEmpty()) {
                item {
                    EmptySectionCard("No supporting observations found in current snapshot.")
                }
            } else {
                items(supportingObs, key = { "obs-${it.observation.id}" }) { entry ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = ZehnColors.Surface,
                        border = BorderStroke(1.dp, ZehnColors.Border),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Obs #${entry.observation.id}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ZehnColors.AccentEmerald,
                                )
                                Text(
                                    text = formatCompactTimestamp(entry.observation.createdAt),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ZehnColors.TextMuted,
                                )
                            }
                            Text(
                                text = "“${entry.observation.rawText}”",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ZehnColors.TextPrimary,
                            )
                        }
                    }
                }
            }

            // Honest Reality Engine Footer
            item {
                Text(
                    text = "Read-only Reality Projection (RFC-001 §12 · RFC-004 §11). Reality Engine owns accepted facts; probabilistic LLM confidence lives only on the non-stored Classification Side Branch.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ZehnColors.TextMuted,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun MetricMiniTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = ZehnColors.SurfaceElevated,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = ZehnColors.TextPrimary,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = ZehnColors.TextMuted,
            )
        }
    }
}

@Composable
private fun AttributeEvolutionCard(attr: AttributeProvenanceDto) {
    var expanded by remember(attr.key) { mutableStateOf(attr.history.size > 1) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = ZehnColors.Surface,
        border = BorderStroke(1.dp, ZehnColors.Border),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = attr.history.isNotEmpty()) { expanded = !expanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = attr.key,
                        style = MaterialTheme.typography.labelMedium,
                        color = ZehnColors.AccentViolet,
                    )
                    Text(
                        text = attr.currentValue.displayString(),
                        style = MaterialTheme.typography.titleMedium,
                        color = ZehnColors.TextPrimary,
                    )
                }
                if (attr.history.size > 1) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusPill(
                            text = "${attr.history.size} updates",
                            color = ZehnColors.AccentSky,
                        )
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = "Toggle history",
                            tint = ZehnColors.TextSecondary,
                        )
                    }
                }
            }

            if (attr.latestObservationText != null) {
                Text(
                    text = "Source Obs #${attr.latestObservationId}: “${attr.latestObservationText}”",
                    style = MaterialTheme.typography.bodySmall,
                    color = ZehnColors.TextMuted,
                )
            }

            if (expanded && attr.history.size > 1) {
                Spacer(Modifier.height(4.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(ZehnColors.SurfaceElevated)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Evolution Timeline (RFC-004 §11)",
                        style = MaterialTheme.typography.labelMedium,
                        color = ZehnColors.TextSecondary,
                    )
                    attr.history.forEachIndexed { idx, h ->
                        val marker = if (idx == attr.history.lastIndex) "●" else "○"
                        Text(
                            text = "$marker ${h.value}  (Obs #${h.observationId} · ${formatCompactTimestamp(h.assertedAt)})",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (idx == attr.history.lastIndex) {
                                ZehnColors.AccentEmerald
                            } else {
                                ZehnColors.TextSecondary
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RelationshipRowCard(
    rel: RelationshipViewDto,
    isOutgoing: Boolean,
    onOpenCounterpart: () -> Unit,
    onOpenTrace: () -> Unit,
) {
    val counterpartName = if (isOutgoing) rel.targetEntityName else rel.sourceEntityName
    val directionLabel = if (isOutgoing) "→ ${rel.relationType} →" else "← ${rel.relationType} ←"
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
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
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onOpenCounterpart),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = directionLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = ZehnColors.AccentAmber,
                    )
                    Text(
                        text = counterpartName,
                        style = MaterialTheme.typography.titleSmall,
                        color = ZehnColors.AccentSky,
                    )
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "Open entity",
                        tint = ZehnColors.AccentSky,
                        modifier = Modifier.size(14.dp),
                    )
                }
                StatusPill(
                    text = "Trace #${rel.relationshipId}",
                    color = ZehnColors.AccentEmerald,
                    onClick = onOpenTrace,
                )
            }
            if (rel.observationText.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        Icons.Rounded.Verified,
                        contentDescription = null,
                        tint = ZehnColors.TextMuted,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "Obs #${rel.observationId}: “${rel.observationText}”",
                        style = MaterialTheme.typography.bodySmall,
                        color = ZehnColors.TextMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptySectionCard(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = ZehnColors.Surface,
        border = BorderStroke(1.dp, ZehnColors.Border),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = ZehnColors.TextMuted,
            modifier = Modifier.padding(14.dp),
        )
    }
}
