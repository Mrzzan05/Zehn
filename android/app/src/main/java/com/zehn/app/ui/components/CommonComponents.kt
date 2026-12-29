package com.zehn.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.zehn.app.data.ClientSettings
import com.zehn.app.data.EntityCategory
import com.zehn.app.data.TraceResponse
import com.zehn.app.ui.theme.ZehnColors
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

fun categoryColor(category: EntityCategory): Color = when (category) {
    EntityCategory.PEOPLE -> ZehnColors.AccentSky
    EntityCategory.PLACES_ORGS -> ZehnColors.AccentViolet
    EntityCategory.PROJECTS_TOPICS -> ZehnColors.AccentEmerald
    EntityCategory.EVENTS -> ZehnColors.AccentAmber
    EntityCategory.OTHER -> ZehnColors.TextSecondary
}

fun categoryIcon(category: EntityCategory): ImageVector = when (category) {
    EntityCategory.PEOPLE -> Icons.Rounded.Person
    EntityCategory.PLACES_ORGS -> Icons.Rounded.LocationOn
    EntityCategory.PROJECTS_TOPICS -> Icons.Rounded.Work
    EntityCategory.EVENTS -> Icons.Rounded.Event
    EntityCategory.OTHER -> Icons.Rounded.Category
}

private val LOCAL_TIME_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd · HH:mm")

fun formatCompactTimestamp(iso: String): String {
    if (iso.isBlank()) return ""
    return try {
        OffsetDateTime.parse(iso)
            .atZoneSameInstant(ZoneId.systemDefault())
            .format(LOCAL_TIME_FORMATTER)
    } catch (_: Exception) {
        if (iso.length < 16) iso else "${iso.substring(0, 10)} · ${iso.substring(11, 16)}"
    }
}

/**
 * Wraps mixed Persian/English triples with Unicode First-Strong Isolates (FSI/PDI)
 * so RTL entity names and LTR predicates never scramble order inside one chip.
 */
fun formatTripleChip(subject: String, predicate: String, obj: String): String =
    "\u2068$subject\u2069 · \u2066$predicate\u2069 · \u2068$obj\u2069"

@Composable
fun StatusPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier.then(
            if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
        ),
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.38f)),
    ) {
        Text(
            text = text,
            color = color,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    trailing: String? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = ZehnColors.TextPrimary,
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.bodySmall,
                color = ZehnColors.TextMuted,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProvenanceSheet(
    trace: TraceResponse,
    onDismiss: () -> Unit,
    onOpenEntity: (Int) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ZehnColors.Surface,
        contentColor = ZehnColors.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Verified,
                        contentDescription = null,
                        tint = ZehnColors.AccentEmerald,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Provenance Chain",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                StatusPill(text = "READ-ONLY", color = ZehnColors.AccentEmerald)
            }

            TraceStepCard(
                stepLabel = "1 · RELATIONSHIP #${trace.relationship.id}",
                accent = ZehnColors.AccentSky,
            ) {
                Text(
                    text = "${trace.assertion.subject}  —[${trace.relationship.relationType}]→  ${trace.assertion.objectValue}",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill(
                        text = "Source: ${trace.assertion.subject}",
                        color = ZehnColors.AccentSky,
                        onClick = {
                            onDismiss()
                            onOpenEntity(trace.relationship.sourceEntityId)
                        },
                    )
                    StatusPill(
                        text = "Target: ${trace.assertion.objectValue}",
                        color = ZehnColors.AccentViolet,
                        onClick = {
                            onDismiss()
                            onOpenEntity(trace.relationship.targetEntityId)
                        },
                    )
                }
            }

            TraceStepCard(
                stepLabel = "2 · ASSERTION #${trace.assertion.id} (${trace.assertion.assertionType})",
                accent = ZehnColors.AccentViolet,
            ) {
                Text(
                    text = "subject: ${trace.assertion.subject} (${trace.assertion.subjectType})\n" +
                        "predicate: ${trace.assertion.predicate}\n" +
                        "object: ${trace.assertion.objectValue}" +
                        (trace.assertion.objectType?.let { " ($it)" } ?: ""),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = ZehnColors.TextSecondary,
                )
            }

            TraceStepCard(
                stepLabel = "3 · SOURCE OBSERVATION #${trace.observation.id}",
                accent = ZehnColors.AccentEmerald,
            ) {
                Text(
                    text = "“${trace.observation.rawText}”",
                    style = MaterialTheme.typography.bodyLarge,
                    color = ZehnColors.TextPrimary,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = formatCompactTimestamp(trace.observation.createdAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = ZehnColors.TextMuted,
                )
            }
        }
    }
}

@Composable
private fun TraceStepCard(
    stepLabel: String,
    accent: Color,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = ZehnColors.SurfaceElevated,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.32f)),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accent),
                )
                Text(
                    text = stepLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = accent,
                    letterSpacing = 0.5.sp,
                )
            }
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsDialog(
    current: ClientSettings,
    onDismiss: () -> Unit,
    onSave: (ClientSettings) -> Unit,
    onSeedDemo: () -> Unit,
) {
    var serverUrl by remember(current) { mutableStateOf(current.serverUrl) }
    var model by remember(current) { mutableStateOf(current.model) }
    var llmBaseUrl by remember(current) { mutableStateOf(current.llmBaseUrl) }
    var classifyEnabled by remember(current) { mutableStateOf(current.classifyEnabled) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = ZehnColors.Surface,
            border = BorderStroke(1.dp, ZehnColors.Border),
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Connection & Engine", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }

                Text(
                    text = "Zehn Server URL (USB adb reverse or LAN IP)",
                    style = MaterialTheme.typography.labelMedium,
                    color = ZehnColors.TextSecondary,
                )
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("http://127.0.0.1:8000") },
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = serverUrl.trim() == ClientSettings.DEFAULT_SERVER_URL,
                        onClick = { serverUrl = ClientSettings.DEFAULT_SERVER_URL },
                        label = { Text("USB (127.0.0.1:8000)") },
                    )
                }

                Text(
                    text = "Local Ollama Model",
                    style = MaterialTheme.typography.labelMedium,
                    color = ZehnColors.TextSecondary,
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("gemma3:4b", "qwen-local:latest", "qwen3:4b").forEach { preset ->
                        FilterChip(
                            selected = model.trim() == preset,
                            onClick = { model = preset },
                            label = { Text(preset) },
                        )
                    }
                }

                Text(
                    text = "LLM Base URL (on laptop)",
                    style = MaterialTheme.typography.labelMedium,
                    color = ZehnColors.TextSecondary,
                )
                OutlinedTextField(
                    value = llmBaseUrl,
                    onValueChange = { llmBaseUrl = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                HorizontalDivider(color = ZehnColors.Border)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Classification Side Branch (--classify)",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = "Isolated annotation only · Never stored in Reality",
                            style = MaterialTheme.typography.bodySmall,
                            color = ZehnColors.TextMuted,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = classifyEnabled,
                        onCheckedChange = { classifyEnabled = it },
                    )
                }

                HorizontalDivider(color = ZehnColors.Border)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onSeedDemo,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Seed Demo")
                    }
                    Button(
                        onClick = {
                            onSave(
                                ClientSettings(
                                    serverUrl = serverUrl,
                                    model = model,
                                    llmBaseUrl = llmBaseUrl,
                                    classifyEnabled = classifyEnabled,
                                ),
                            )
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ZehnColors.AccentSky,
                            contentColor = Color(0xFF031522),
                        ),
                    ) {
                        Text("Save")
                    }
                }
            }
        }
    }
}
