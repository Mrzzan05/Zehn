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
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.zehn.app.data.ClientSettings
import com.zehn.app.data.EntityCategory
import com.zehn.app.data.TraceResponse
import com.zehn.app.ui.theme.ZehnColors
import com.zehn.app.ui.theme.ZehnTheme
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun semanticCategoryColor(category: EntityCategory): Color {
    val s = ZehnTheme.semantic
    return when (category) {
        EntityCategory.PEOPLE -> s.categoryPeople
        EntityCategory.PLACES_ORGS -> s.categoryPlaces
        EntityCategory.PROJECTS_TOPICS -> s.categoryProjects
        EntityCategory.EVENTS -> s.categoryEvents
        EntityCategory.OTHER -> s.categoryOther
    }
}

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

fun formatDurationMs(ms: Double?): String {
    if (ms == null) return "—"
    return when {
        ms < 1000.0 -> "${ms.toInt()}ms"
        ms < 60_000.0 -> "${"%.2f".format(ms / 1000.0)}s"
        else -> {
            val totalSec = (ms / 1000.0).toInt()
            "${totalSec / 60}m ${totalSec % 60}s"
        }
    }
}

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
    geminiEnvKeyConfigured: Boolean,
    onDismiss: () -> Unit,
    onSave: (ClientSettings) -> Unit,
    onSeedDemo: () -> Unit,
) {
    var serverUrl by remember(current) { mutableStateOf(current.serverUrl) }
    var model by remember(current) { mutableStateOf(current.model) }
    var llmBaseUrl by remember(current) { mutableStateOf(current.llmBaseUrl) }
    var apiKey by remember(current) { mutableStateOf(current.apiKey) }
    var showApiKey by remember { mutableStateOf(false) }
    var classifyEnabled by remember(current) { mutableStateOf(current.classifyEnabled) }
    var voiceProvider by remember(current) { mutableStateOf(current.voiceProvider) }
    var voiceLanguage by remember(current) { mutableStateOf(current.voiceLanguage) }
    var whisperModel by remember(current) { mutableStateOf(current.whisperModel) }
    var noiseReductionEnabled by remember(current) { mutableStateOf(current.noiseReductionEnabled) }
    var previewBeforeCommit by remember(current) { mutableStateOf(current.previewBeforeCommit) }

    val isRemoteLlm = llmBaseUrl.contains("googleapis.com", ignoreCase = true) ||
        (!llmBaseUrl.contains("127.0.0.1") && !llmBaseUrl.contains("localhost"))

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
                    text = "Zehn Server URL (USB adb reverse, Wi-Fi LAN, or Remote Server)",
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
                    text = "LLM Provider Presets",
                    style = MaterialTheme.typography.labelMedium,
                    color = ZehnColors.TextSecondary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = model.trim() == "gemma3:4b" && llmBaseUrl.contains("11434"),
                        onClick = {
                            model = "gemma3:4b"
                            llmBaseUrl = ClientSettings.DEFAULT_LLM_BASE_URL
                        },
                        label = { Text("Ollama · gemma3:4b") },
                    )
                    FilterChip(
                        selected = model.trim() == "qwen-local:latest" && llmBaseUrl.contains("11434"),
                        onClick = {
                            model = "qwen-local:latest"
                            llmBaseUrl = ClientSettings.DEFAULT_LLM_BASE_URL
                        },
                        label = { Text("Ollama · qwen-local") },
                    )
                    FilterChip(
                        selected = model.trim() == "qwen3:4b" && llmBaseUrl.contains("11434"),
                        onClick = {
                            model = "qwen3:4b"
                            llmBaseUrl = ClientSettings.DEFAULT_LLM_BASE_URL
                        },
                        label = { Text("Ollama · qwen3:4b") },
                    )
                    FilterChip(
                        selected = model.trim() == ClientSettings.GEMINI_FLASH_MODEL &&
                            llmBaseUrl.contains("googleapis.com"),
                        onClick = {
                            model = ClientSettings.GEMINI_FLASH_MODEL
                            llmBaseUrl = ClientSettings.GEMINI_OPENAI_BASE_URL
                        },
                        label = { Text("Gemini · 2.5 Flash") },
                    )
                    FilterChip(
                        selected = model.trim() == ClientSettings.GEMINI_FLASH_LITE_MODEL &&
                            llmBaseUrl.contains("googleapis.com"),
                        onClick = {
                            model = ClientSettings.GEMINI_FLASH_LITE_MODEL
                            llmBaseUrl = ClientSettings.GEMINI_OPENAI_BASE_URL
                        },
                        label = { Text("Gemini · 2.5 Flash-Lite") },
                    )
                }

                Text(
                    text = "Model Name",
                    style = MaterialTheme.typography.labelMedium,
                    color = ZehnColors.TextSecondary,
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = "LLM OpenAI-Compatible Base URL",
                    style = MaterialTheme.typography.labelMedium,
                    color = ZehnColors.TextSecondary,
                )
                OutlinedTextField(
                    value = llmBaseUrl,
                    onValueChange = { llmBaseUrl = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (isRemoteLlm || apiKey.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "API Key (optional if set on server)",
                            style = MaterialTheme.typography.labelMedium,
                            color = ZehnColors.TextSecondary,
                        )
                        if (geminiEnvKeyConfigured) {
                            StatusPill(text = "Server Env Ready", color = ZehnColors.AccentEmerald)
                        }
                    }
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        visualTransformation = if (showApiKey) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { showApiKey = !showApiKey }) {
                                Icon(
                                    imageVector = if (showApiKey) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = "Toggle key visibility",
                                )
                            }
                        },
                        placeholder = {
                            Text(
                                if (geminiEnvKeyConfigured) {
                                    "Leave blank to use server GEMINI_API_KEY"
                                } else {
                                    "Paste Gemini API key (stored locally only)"
                                },
                            )
                        },
                    )
                }

                HorizontalDivider(color = ZehnColors.Border)

                Text(
                    text = "Voice STT Provider",
                    style = MaterialTheme.typography.labelMedium,
                    color = ZehnColors.TextSecondary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        ClientSettings.VOICE_PROVIDER_AUTO to "Auto (Smart)",
                        ClientSettings.VOICE_PROVIDER_WHISPER to "Local Whisper",
                        ClientSettings.VOICE_PROVIDER_GEMINI to "Gemini Audio",
                        ClientSettings.VOICE_PROVIDER_ANDROID to "Android Speech",
                        ClientSettings.VOICE_PROVIDER_TINYASR to "TinyASR (Exp)",
                    ).forEach { (id, label) ->
                        FilterChip(
                            selected = voiceProvider == id,
                            onClick = { voiceProvider = id },
                            label = { Text(label) },
                        )
                    }
                }

                Text(
                    text = "Voice Language",
                    style = MaterialTheme.typography.labelMedium,
                    color = ZehnColors.TextSecondary,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ClientSettings.VOICE_LANGUAGE_AUTO to "Auto (FA/EN)",
                        ClientSettings.VOICE_LANGUAGE_FA to "فارسی (FA)",
                        ClientSettings.VOICE_LANGUAGE_EN to "English (EN)",
                    ).forEach { (id, label) ->
                        FilterChip(
                            selected = voiceLanguage == id,
                            onClick = { voiceLanguage = id },
                            label = { Text(label) },
                        )
                    }
                }

                if (voiceProvider == ClientSettings.VOICE_PROVIDER_AUTO ||
                    voiceProvider == ClientSettings.VOICE_PROVIDER_WHISPER
                ) {
                    Text(
                        text = "Local Whisper Model (CPU int8)",
                        style = MaterialTheme.typography.labelMedium,
                        color = ZehnColors.TextSecondary,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("tiny", "base", "small", "medium").forEach { size ->
                            FilterChip(
                                selected = whisperModel == size,
                                onClick = { whisperModel = size },
                                label = { Text(size) },
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Preview Before Commit (Git-style)",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = "Review/edit transcript & side branch before Reality commit",
                            style = MaterialTheme.typography.bodySmall,
                            color = ZehnColors.TextMuted,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = previewBeforeCommit,
                        onCheckedChange = { previewBeforeCommit = it },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "DSP Noise Reduction",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = "Hardware NoiseSuppressor + high-pass silence trim",
                            style = MaterialTheme.typography.bodySmall,
                            color = ZehnColors.TextMuted,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = noiseReductionEnabled,
                        onCheckedChange = { noiseReductionEnabled = it },
                    )
                }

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
                                    apiKey = apiKey,
                                    classifyEnabled = classifyEnabled,
                                    voiceProvider = voiceProvider,
                                    voiceLanguage = voiceLanguage,
                                    whisperModel = whisperModel,
                                    noiseReductionEnabled = noiseReductionEnabled,
                                    previewBeforeCommit = previewBeforeCommit,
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
