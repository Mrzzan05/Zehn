package com.zehn.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RocketLaunch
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zehn.app.data.ClientSettings
import com.zehn.app.data.EntityCategory
import com.zehn.app.data.TraceResponse
import com.zehn.app.ui.ActiveProcessingJob
import com.zehn.app.ui.CurationNotice
import com.zehn.app.ui.theme.ZehnSpacing
import com.zehn.app.ui.theme.ZehnTheme
import com.zehn.app.ui.theme.toPersianDigits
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

fun persianCategoryLabel(category: EntityCategory): String = when (category) {
    EntityCategory.PEOPLE -> "افراد"
    EntityCategory.PLACES_ORGS -> "مکان‌ها و سازمان‌ها"
    EntityCategory.PROJECTS_TOPICS -> "پروژه‌ها و موضوعات"
    EntityCategory.EVENTS -> "رویدادها"
    EntityCategory.OTHER -> "سایر"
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

/**
 * Formats ISO timestamp in local timezone wrapped in Unicode Left-to-Right Isolate
 * (\u2066...\u2069) so date and time NEVER flip backwards inside RTL Persian layouts.
 */
fun formatCompactTimestamp(iso: String): String {
    if (iso.isBlank()) return ""
    val formatted = try {
        OffsetDateTime.parse(iso)
            .atZoneSameInstant(ZoneId.systemDefault())
            .format(LOCAL_TIME_FORMATTER)
    } catch (_: Exception) {
        if (iso.length < 16) iso else "${iso.substring(0, 10)} · ${iso.substring(11, 16)}"
    }
    return "\u2066$formatted\u2069"
}

/**
 * Wraps mixed Persian/English triples with Unicode directional isolates so
 * Subject -> Predicate -> Object order remains readable regardless of script.
 */
fun formatTripleChip(subject: String, predicate: String, obj: String): String {
    val hasRtl = subject.any { it in '\u0600'..'\u06FF' } || obj.any { it in '\u0600'..'\u06FF' }
    return if (hasRtl) {
        "\u2067\u2068$subject\u2069 · \u2066$predicate\u2069 · \u2068$obj\u2069\u2069"
    } else {
        "\u2066$subject · $predicate · $obj\u2069"
    }
}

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProvenanceSheet(
    trace: TraceResponse,
    onDismiss: () -> Unit,
    onOpenEntity: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfaceContainerLow,
        contentColor = colors.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ZehnSpacing.screenHorizontal)
                .padding(bottom = ZehnSpacing.xl)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(ZehnSpacing.md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Verified,
                        contentDescription = null,
                        tint = semantic.truthAccent,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "زنجیرهٔ اثبات و منبع",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface,
                    )
                }
                Surface(shape = CircleShape, color = semantic.truthContainer) {
                    Text(
                        text = "فقط‌خواندنی",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.truthAccent,
                        modifier = Modifier.padding(horizontal = ZehnSpacing.md, vertical = ZehnSpacing.xs),
                    )
                }
            }

            TraceStepSurface(
                stepLabel = "۱ · پیوند #${trace.relationship.id}",
                accent = colors.primary,
            ) {
                Text(
                    text = formatTripleChip(
                        trace.assertion.subject,
                        trace.relationship.relationType,
                        trace.assertion.objectValue,
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                )
                Spacer(Modifier.height(ZehnSpacing.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm)) {
                    Surface(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                onDismiss()
                                onOpenEntity(trace.relationship.sourceEntityId)
                            },
                        shape = CircleShape,
                        color = colors.primaryContainer,
                    ) {
                        Text(
                            text = "مبدأ: ${trace.assertion.subject}",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = ZehnSpacing.md, vertical = ZehnSpacing.xs + 2.dp),
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                onDismiss()
                                onOpenEntity(trace.relationship.targetEntityId)
                            },
                        shape = CircleShape,
                        color = colors.tertiaryContainer,
                    ) {
                        Text(
                            text = "مقصد: ${trace.assertion.objectValue}",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = ZehnSpacing.md, vertical = ZehnSpacing.xs + 2.dp),
                        )
                    }
                }
            }

            TraceStepSurface(
                stepLabel = "۲ · ادعا #${trace.assertion.id} (${trace.assertion.assertionType})",
                accent = colors.tertiary,
            ) {
                Text(
                    text = "subject: ${trace.assertion.subject} (${trace.assertion.subjectType})\n" +
                        "predicate: ${trace.assertion.predicate}\n" +
                        "object: ${trace.assertion.objectValue}" +
                        (trace.assertion.objectType?.let { " ($it)" } ?: ""),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = colors.onSurfaceVariant,
                )
            }

            TraceStepSurface(
                stepLabel = "۳ · مشاهدهٔ منبع #${trace.observation.id}",
                accent = semantic.truthAccent,
            ) {
                Text(
                    text = "«${trace.observation.rawText}»",
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurface,
                )
                Spacer(Modifier.height(ZehnSpacing.xs))
                Text(
                    text = formatCompactTimestamp(trace.observation.createdAt).toPersianDigits(),
                    style = MaterialTheme.typography.labelSmall,
                    color = semantic.mutedText,
                )
            }
        }
    }
}

@Composable
private fun TraceStepSurface(
    stepLabel: String,
    accent: Color,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(modifier = Modifier.padding(ZehnSpacing.lg)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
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
                )
            }
            Spacer(Modifier.height(ZehnSpacing.sm))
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
    onLaunchOnboarding: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic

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
    var developerMode by remember(current) { mutableStateOf(current.developerMode) }
    var selfEntityName by remember(current) { mutableStateOf(current.selfEntityName) }

    val isRemoteLlm = llmBaseUrl.contains("googleapis.com", ignoreCase = true) ||
        (!llmBaseUrl.contains("127.0.0.1") && !llmBaseUrl.contains("localhost"))

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ZehnSpacing.lg, vertical = ZehnSpacing.xl),
            shape = MaterialTheme.shapes.extraLarge,
            color = colors.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier
                    .padding(ZehnSpacing.xl)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(ZehnSpacing.lg),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "تنظیمات ذهن",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onSurface,
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(ZehnSpacing.minTouchTarget),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "بستن")
                    }
                }

                // Section 1: Connection & LLM Provider
                SettingsSectionCard(title = "اتصال و موتور هوش مصنوعی") {
                    Text(
                        text = "آدرس سرور ذهن (USB adb reverse یا شبکه)",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("http://127.0.0.1:8000") },
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm)) {
                        FilterChip(
                            selected = serverUrl.trim() == ClientSettings.DEFAULT_SERVER_URL,
                            onClick = { serverUrl = ClientSettings.DEFAULT_SERVER_URL },
                            label = { Text("USB (127.0.0.1:8000)") },
                        )
                    }

                    Text(
                        text = "پیش‌تنظیم مدل‌های LLM",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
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
                            selected = model.trim() == "qwen3:4b" && llmBaseUrl.contains("11434"),
                            onClick = {
                                model = "qwen3:4b"
                                llmBaseUrl = ClientSettings.DEFAULT_LLM_BASE_URL
                            },
                            label = { Text("Ollama · qwen3:4b") },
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
                            label = { Text("Gemini · Flash-Lite") },
                        )
                    }

                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it },
                        singleLine = true,
                        label = { Text("نام مدل") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = llmBaseUrl,
                        onValueChange = { llmBaseUrl = it },
                        singleLine = true,
                        label = { Text("آدرس OpenAI-Compatible") },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (isRemoteLlm || apiKey.isNotBlank() || voiceProvider == ClientSettings.VOICE_PROVIDER_GEMINI) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "کلید API (اختیاری در صورت تنظیم روی سرور)",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant,
                            )
                            if (geminiEnvKeyConfigured) {
                                Surface(shape = CircleShape, color = semantic.truthContainer) {
                                    Text(
                                        text = "سرور آماده",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = semantic.truthAccent,
                                        modifier = Modifier.padding(horizontal = ZehnSpacing.sm, vertical = 2.dp),
                                    )
                                }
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
                                        imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "نمایش کلید",
                                    )
                                }
                            },
                            placeholder = {
                                Text(
                                    if (geminiEnvKeyConfigured) "خالی = استفاده از GEMINI_API_KEY سرور"
                                    else "کلید Gemini API (فقط ذخیرهٔ محلی)",
                                )
                            },
                        )
                    }
                }

                // Section 2: Voice STT
                SettingsSectionCard(title = "موتور تشخیص گفتار (Voice STT)") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
                    ) {
                        listOf(
                            ClientSettings.VOICE_PROVIDER_ANDROID to "گفتار سامسونگ/اندروید ★",
                            ClientSettings.VOICE_PROVIDER_AUTO to "خودکار (Auto)",
                            ClientSettings.VOICE_PROVIDER_WHISPER to "Whisper لوکال",
                            ClientSettings.VOICE_PROVIDER_GEMINI to "Gemini Audio",
                            ClientSettings.VOICE_PROVIDER_TINYASR to "TinyASR (آزمایشی)",
                        ).forEach { (id, label) ->
                            FilterChip(
                                selected = voiceProvider == id,
                                onClick = { voiceProvider = id },
                                label = { Text(label) },
                            )
                        }
                    }

                    Text(
                        text = "زبان گفتار",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm)) {
                        listOf(
                            ClientSettings.VOICE_LANGUAGE_FA to "فارسی (پیشنهادی)",
                            ClientSettings.VOICE_LANGUAGE_AUTO to "خودکار (FA/EN)",
                            ClientSettings.VOICE_LANGUAGE_EN to "English",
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
                            text = "مدل Whisper لوکال (CPU int8)",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm)) {
                            listOf("tiny", "base", "small", "medium").forEach { size ->
                                FilterChip(
                                    selected = whisperModel == size,
                                    onClick = { whisperModel = size },
                                    label = { Text(size) },
                                )
                            }
                        }
                    }

                    SettingsToggleRow(
                        title = "بازبینی متن پیش از ثبت",
                        subtitle = "امکان ویرایش متن صوتی قبل از ارسال به موتور واقعیت",
                        checked = previewBeforeCommit,
                        onCheckedChange = { previewBeforeCommit = it },
                    )
                    SettingsToggleRow(
                        title = "کاهش نویز DSP و سخت‌افزاری",
                        subtitle = "NoiseSuppressor + حذف سکوت و فیلتر بالاگذر",
                        checked = noiseReductionEnabled,
                        onCheckedChange = { noiseReductionEnabled = it },
                    )
                }

                // Section 3: Self Identity & Developer Tools
                SettingsSectionCard(title = "هویت شخصی و حالت توسعه‌دهنده") {
                    OutlinedTextField(
                        value = selfEntityName,
                        onValueChange = { selfEntityName = it },
                        singleLine = true,
                        label = { Text("نام شما (هویت Self)") },
                        placeholder = { Text("مثلاً: مهرسان") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    SettingsToggleRow(
                        title = "حالت توسعه‌دهنده (DevTools)",
                        subtitle = "نمایش بافر زندهٔ سرور، جزییات کامل تایم‌لاین و متریک‌ها",
                        checked = developerMode,
                        onCheckedChange = { developerMode = it },
                    )
                    SettingsToggleRow(
                        title = "شاخهٔ دسته‌بندی ایزوله (--classify)",
                        subtitle = "فقط نمایشی کنار ثبت · هیچ‌گاه در واقعیت ذخیره نمی‌شود",
                        checked = classifyEnabled,
                        onCheckedChange = { classifyEnabled = it },
                    )
                    OutlinedButton(
                        onClick = onLaunchOnboarding,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget),
                    ) {
                        Icon(Icons.Rounded.RocketLaunch, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(ZehnSpacing.sm))
                        Text("اجرای مجدد راهنمای راه‌اندازی")
                    }
                }

                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.6f))

                Button(
                    onClick = {
                        onSave(
                            current.copy(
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
                                developerMode = developerMode,
                                selfEntityName = selfEntityName,
                            ),
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    ),
                ) {
                    Text("ذخیرهٔ تنظیمات")
                }
            }
        }
    }
}

@Composable
fun LiveProcessingPill(
    job: ActiveProcessingJob,
    onExpand: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic
    val pct = job.progressPercent.coerceIn(0, 100)
    val animatedFraction by animateFloatAsState(
        targetValue = pct / 100f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "pill_progress",
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ZehnSpacing.screenHorizontal, vertical = ZehnSpacing.xs)
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onExpand),
        shape = MaterialTheme.shapes.large,
        color = if (job.isReconnecting) semantic.warningContainer else colors.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = ZehnSpacing.md, vertical = ZehnSpacing.sm + 2.dp),
            verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs + 2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (job.isReconnecting) semantic.warningAccent else colors.primary),
                    )
                    Text(
                        text = job.stageLabel.ifBlank { job.title },
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(ZehnSpacing.sm))
                Text(
                    text = "${pct.toPersianDigits()}٪ · ${(job.elapsedMs / 1000L).toInt().toPersianDigits()}ث",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (job.isReconnecting) semantic.warningAccent else colors.primary,
                )
            }
            LinearProgressIndicator(
                progress = { animatedFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(CircleShape),
                color = if (job.isReconnecting) semantic.warningAccent else colors.primary,
                trackColor = colors.surfaceContainerLowest,
                strokeCap = StrokeCap.Round,
            )
        }
    }
}

@Composable
fun CurationUndoBanner(
    notice: CurationNotice,
    busy: Boolean,
    onUndoMerge: () -> Unit,
    onRestoreRetraction: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ZehnSpacing.screenHorizontal, vertical = ZehnSpacing.xs),
        shape = MaterialTheme.shapes.large,
        color = semantic.truthContainer,
    ) {
        Row(
            modifier = Modifier.padding(
                start = ZehnSpacing.md,
                end = ZehnSpacing.xs,
                top = ZehnSpacing.xs,
                bottom = ZehnSpacing.xs,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
        ) {
            Text(
                text = notice.message,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (notice.undoMergeIds.isNotEmpty()) {
                TextButton(enabled = !busy, onClick = onUndoMerge) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("بازگردانی")
                }
            } else if (notice.restoreRetractionId != null) {
                TextButton(enabled = !busy, onClick = onRestoreRetraction) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("بازیابی")
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "بستن", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(ZehnSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(ZehnSpacing.md),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = ZehnTheme.semantic.mutedText,
            )
        }
        Spacer(Modifier.width(ZehnSpacing.md))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
