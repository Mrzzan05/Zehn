package com.zehn.app.ui.components

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.zehn.app.data.ClassificationAcceptedDto
import com.zehn.app.data.ClassificationSideBranchDto
import com.zehn.app.data.ClientSettings
import com.zehn.app.ui.ActiveProcessingJob
import com.zehn.app.ui.VoiceCaptureStage
import com.zehn.app.ui.VoiceCaptureState
import com.zehn.app.ui.theme.ZehnSpacing
import com.zehn.app.ui.theme.ZehnTheme
import com.zehn.app.ui.theme.toPersianDigits

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceCaptureSheet(
    voice: VoiceCaptureState,
    activeJob: ActiveProcessingJob?,
    configuredProvider: String,
    noiseReductionEnabled: Boolean,
    developerMode: Boolean,
    onStopRecording: () -> Unit,
    onMinimize: () -> Unit,
    onCancel: () -> Unit,
    onTranscriptChanged: (String) -> Unit,
    onToggleCommitClassify: (Boolean) -> Unit,
    onRunSideBranchPreview: () -> Unit,
    onCommit: () -> Unit,
    onRetry: () -> Unit,
    onSwitchToAndroidSpeech: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = {
            if (voice.stage == VoiceCaptureStage.COMMITTING || voice.stage == VoiceCaptureStage.TRANSCRIBING) {
                // Gracefully minimize into the live top progress pill instead of trapping an invisible scrim!
                onMinimize()
            } else {
                onCancel()
            }
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        VoiceCaptureSheetBody(
            voice = voice,
            activeJob = activeJob,
            configuredProvider = configuredProvider,
            noiseReductionEnabled = noiseReductionEnabled,
            developerMode = developerMode,
            onStopRecording = onStopRecording,
            onMinimize = onMinimize,
            onCancel = onCancel,
            onTranscriptChanged = onTranscriptChanged,
            onToggleCommitClassify = onToggleCommitClassify,
            onRunSideBranchPreview = onRunSideBranchPreview,
            onCommit = onCommit,
            onRetry = onRetry,
            onSwitchToAndroidSpeech = onSwitchToAndroidSpeech,
        )
    }
}

@Composable
internal fun VoiceCaptureSheetBody(
    voice: VoiceCaptureState,
    activeJob: ActiveProcessingJob?,
    configuredProvider: String,
    noiseReductionEnabled: Boolean,
    developerMode: Boolean,
    onStopRecording: () -> Unit,
    onMinimize: () -> Unit,
    onCancel: () -> Unit,
    onTranscriptChanged: (String) -> Unit,
    onToggleCommitClassify: (Boolean) -> Unit,
    onRunSideBranchPreview: () -> Unit,
    onCommit: () -> Unit,
    onRetry: () -> Unit,
    onSwitchToAndroidSpeech: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ZehnSpacing.screenHorizontal)
            .padding(bottom = ZehnSpacing.xl)
            .verticalScroll(rememberScrollState())
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow,
                ),
            ),
        verticalArrangement = Arrangement.spacedBy(ZehnSpacing.lg),
    ) {
        AnimatedContent(targetState = voice.stage, label = "voice_stage_transition") { stage ->
            when (stage) {
                VoiceCaptureStage.RECORDING,
                VoiceCaptureStage.LISTENING_ON_DEVICE -> RecordingStageContent(
                    voice = voice,
                    isOnDeviceSpeech = stage == VoiceCaptureStage.LISTENING_ON_DEVICE,
                    configuredProvider = configuredProvider,
                    noiseReductionEnabled = noiseReductionEnabled,
                    onStop = onStopRecording,
                    onCancel = onCancel,
                )

                VoiceCaptureStage.TRANSCRIBING -> BusyStageContent(
                    title = "در حال تبدیل گفتار به متن…",
                    subtitle = activeJob?.stageLabel?.ifBlank { null }
                        ?: if (noiseReductionEnabled) {
                            "کاهش نویز DSP و پردازش توسط ${voiceProviderDisplayName(configuredProvider)}"
                        } else {
                            "پردازش توسط ${voiceProviderDisplayName(configuredProvider)}"
                        },
                    progressPercent = activeJob?.progressPercent ?: 20,
                    elapsedMs = activeJob?.elapsedMs ?: 0L,
                    isReconnecting = activeJob?.isReconnecting == true,
                    onMinimize = onMinimize,
                )

                VoiceCaptureStage.COMMITTING -> BusyStageContent(
                    title = "در حال ثبت در نقشهٔ ذهن…",
                    subtitle = activeJob?.stageLabel?.ifBlank { null }
                        ?: "استخراج حقایق، بررسی در فایروال و به‌روزرسانی گراف",
                    progressPercent = activeJob?.progressPercent ?: 15,
                    elapsedMs = activeJob?.elapsedMs ?: 0L,
                    isReconnecting = activeJob?.isReconnecting == true,
                    onMinimize = onMinimize,
                )

                VoiceCaptureStage.PREVIEW -> PreviewCommitStageContent(
                    voice = voice,
                    developerMode = developerMode,
                    onTranscriptChanged = onTranscriptChanged,
                    onToggleCommitClassify = onToggleCommitClassify,
                    onRunSideBranchPreview = onRunSideBranchPreview,
                    onCommit = onCommit,
                    onRetry = onRetry,
                    onCancel = onCancel,
                )

                VoiceCaptureStage.ERROR -> ErrorStageContent(
                    voice = voice,
                    onRetry = onRetry,
                    onSwitchToAndroidSpeech = onSwitchToAndroidSpeech,
                    onCancel = onCancel,
                )

                VoiceCaptureStage.IDLE -> Spacer(Modifier.height(ZehnSpacing.sm))
            }
        }
    }
}

@Composable
private fun RecordingStageContent(
    voice: VoiceCaptureState,
    isOnDeviceSpeech: Boolean,
    configuredProvider: String,
    noiseReductionEnabled: Boolean,
    onStop: () -> Unit,
    onCancel: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic

    val haloScale by animateFloatAsState(
        targetValue = 1.0f + voice.amplitude * 0.42f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "rms_halo",
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ZehnSpacing.lg),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (isOnDeviceSpeech) "شنود روی دستگاه (اندروید)" else "در حال ضبط مشاهده…",
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
            )
            VoiceBadge(
                text = if (isOnDeviceSpeech) {
                    "Android Speech"
                } else {
                    voiceProviderDisplayName(configuredProvider)
                },
                containerColor = colors.surfaceContainerHigh,
                contentColor = colors.primary,
            )
        }

        // Pulsing RMS halo + center mic glyph
        Box(
            modifier = Modifier.size(116.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .scale(haloScale)
                    .clip(CircleShape)
                    .background(semantic.voiceAccent.copy(alpha = 0.16f)),
            )
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .scale(1.0f + voice.amplitude * 0.14f)
                    .clip(CircleShape)
                    .background(semantic.voiceAccent.copy(alpha = 0.30f)),
            )
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(semantic.voiceAccent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = "میکروفون فعال",
                    tint = semantic.onVoiceAccent,
                    modifier = Modifier.size(28.dp),
                )
            }
        }

        // Real-time 28-bar RMS amplitude equalizer
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = colors.surfaceContainer,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .padding(horizontal = ZehnSpacing.lg, vertical = ZehnSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.xs, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                voice.waveform.forEach { level ->
                    val barHeight by animateDpAsState(
                        targetValue = (8f + 36f * level.coerceIn(0.08f, 1f)).dp,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                        label = "bar_h",
                    )
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(barHeight)
                            .clip(CircleShape)
                            .background(semantic.voiceAccent.copy(alpha = 0.45f + 0.55f * level)),
                    )
                }
            }
        }

        // Live timer + hardware/DSP noise suppression indicators
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
        ) {
            Text(
                text = formatElapsedTimer(voice.elapsedMs).toPersianDigits(),
                style = MaterialTheme.typography.headlineMedium,
                color = colors.onSurface,
            )
            val noiseNote = buildString {
                if (!isOnDeviceSpeech) {
                    append("۱۶ kHz PCM")
                    if (voice.hardwareNoiseSuppressor || noiseReductionEnabled) {
                        append(" · کاهش نویز فعال")
                    }
                } else {
                    append("تشخیص گفتار بومی اندروید")
                }
            }
            Text(
                text = noiseNote,
                style = MaterialTheme.typography.bodySmall,
                color = semantic.mutedText,
            )
        }

        if (isOnDeviceSpeech && voice.partialOnDeviceText.isNotBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = colors.surfaceContainerHigh,
            ) {
                Text(
                    text = voice.partialOnDeviceText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                    modifier = Modifier.padding(ZehnSpacing.md),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.md),
        ) {
            OutlinedButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCancel()
                },
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget),
            ) {
                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(ZehnSpacing.xs))
                Text("لغو")
            }
            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onStop()
                },
                modifier = Modifier
                    .weight(1.4f)
                    .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget),
                colors = ButtonDefaults.buttonColors(
                    containerColor = semantic.voiceAccent,
                    contentColor = semantic.onVoiceAccent,
                ),
            ) {
                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(ZehnSpacing.xs))
                Text("پایان و پیش‌نمایش")
            }
        }
    }
}

@Composable
private fun BusyStageContent(
    title: String,
    subtitle: String,
    progressPercent: Int,
    elapsedMs: Long,
    isReconnecting: Boolean,
    onMinimize: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic
    val pct = progressPercent.coerceIn(0, 100)
    val animatedFraction by animateFloatAsState(
        targetValue = pct / 100f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "busy_progress",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = ZehnSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ZehnSpacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
            )
            Surface(
                shape = CircleShape,
                color = if (isReconnecting) semantic.warningContainer else colors.primaryContainer,
            ) {
                Text(
                    text = "${pct.toPersianDigits()}٪",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isReconnecting) semantic.warningAccent else colors.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = ZehnSpacing.md, vertical = ZehnSpacing.xs),
                )
            }
        }

        LinearProgressIndicator(
            progress = { animatedFraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(CircleShape),
            color = if (isReconnecting) semantic.warningAccent else colors.primary,
            trackColor = colors.surfaceContainerHighest,
            strokeCap = StrokeCap.Round,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (isReconnecting) semantic.warningAccent else colors.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(ZehnSpacing.sm))
            Text(
                text = "${(elapsedMs / 1000L).toInt().toPersianDigits()} ثانیه",
                style = MaterialTheme.typography.labelMedium,
                color = semantic.mutedText,
            )
        }

        OutlinedButton(
            onClick = onMinimize,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget),
        ) {
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(ZehnSpacing.xs))
            Text("ادامه در پس‌زمینه (نمایش درصد در نوار بالا)")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreviewCommitStageContent(
    voice: VoiceCaptureState,
    developerMode: Boolean,
    onTranscriptChanged: (String) -> Unit,
    onToggleCommitClassify: (Boolean) -> Unit,
    onRunSideBranchPreview: () -> Unit,
    onCommit: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ZehnSpacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "بازبینی متن پیش از ثبت",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                )
                Text(
                    text = "در صورت نیاز متن را ویرایش کنید و «تأیید و ثبت» را بزنید",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onCancel,
                modifier = Modifier.size(ZehnSpacing.minTouchTarget),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "بستن",
                    tint = colors.onSurfaceVariant,
                )
            }
        }

        // Transparent STT provenance badges
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.xs + 2.dp),
            verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs + 2.dp),
        ) {
            if (voice.providerUsed.isNotBlank()) {
                VoiceBadge(
                    text = voice.modelUsed.ifBlank { voice.providerUsed },
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                )
            }
            voice.sttMs?.let { ms ->
                VoiceBadge(
                    text = "STT ${formatDurationMs(ms)}",
                    containerColor = colors.surfaceContainerHigh,
                    contentColor = semantic.truthAccent,
                )
            }
            voice.audioDurationS?.let { sec ->
                VoiceBadge(
                    text = "${"%.1f".format(sec).toPersianDigits()} ثانیه",
                    containerColor = colors.surfaceContainerHigh,
                    contentColor = colors.onSurfaceVariant,
                )
            }
            if (voice.noiseReduced) {
                VoiceBadge(
                    text = "کاهش نویز",
                    containerColor = semantic.truthContainer,
                    contentColor = semantic.truthAccent,
                )
            }
        }

        // Transparent Auto fallback reason (never hides provider switch!)
        AnimatedVisibility(visible = !voice.fallbackReason.isNullOrBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
                color = semantic.warningContainer,
            ) {
                Text(
                    text = "مسیر خودکار: ${voice.fallbackReason}",
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.warningAccent,
                    modifier = Modifier.padding(ZehnSpacing.md),
                )
            }
        }

        // Editable transcript box (user approves exact immutable Observation text)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 96.dp),
            shape = MaterialTheme.shapes.large,
            color = colors.surfaceContainerHigh,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(ZehnSpacing.lg),
            ) {
                if (voice.transcript.isEmpty()) {
                    Text(
                        text = "متن مشاهده را بررسی یا ویرایش کنید…",
                        style = MaterialTheme.typography.bodyLarge,
                        color = semantic.mutedText,
                    )
                }
                BasicTextField(
                    value = voice.transcript,
                    onValueChange = onTranscriptChanged,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Developer-only Academic Side-Branch (--classify) Preview: hidden in everyday user flow
        if (developerMode) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = colors.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier.padding(ZehnSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = semantic.warningAccent,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "شاخهٔ فرعی ایزوله (Dev)",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.onSurface,
                            )
                        }
                        Surface(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 36.dp)
                                .clip(CircleShape)
                                .clickable(
                                    enabled = voice.transcript.isNotBlank() && !voice.previewClassifyLoading,
                                    onClick = onRunSideBranchPreview,
                                ),
                            shape = CircleShape,
                            color = semantic.warningContainer,
                        ) {
                            Row(
                                modifier = Modifier.padding(
                                    horizontal = ZehnSpacing.md,
                                    vertical = ZehnSpacing.xs + 2.dp,
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
                            ) {
                                if (voice.previewClassifyLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                        color = semantic.warningAccent,
                                    )
                                }
                                Text(
                                    text = if (voice.previewClassification == null) "اجرای پیش‌نمایش" else "اجرای مجدد",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = semantic.warningAccent,
                                )
                            }
                        }
                    }

                    voice.previewClassifyError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.errorAccent,
                        )
                    }

                    voice.previewClassification?.let { branch ->
                        PreviewSideBranchResult(branch = branch, ms = voice.previewClassifyMs)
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
                        text = "اجرای شاخهٔ دسته‌بندی هنگام ثبت",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                    )
                    Text(
                        text = "فقط نمایشی و ایزوله (--classify) · در واقعیت ذخیره نمی‌شود",
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.mutedText,
                    )
                }
                Spacer(Modifier.width(ZehnSpacing.md))
                Switch(
                    checked = voice.commitWithClassify,
                    onCheckedChange = onToggleCommitClassify,
                )
            }
        }

        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.6f))

        // Commit vs Re-record actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
        ) {
            OutlinedButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onRetry()
                },
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(ZehnSpacing.xs))
                Text("ضبط مجدد")
            }

            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onCommit()
                },
                enabled = voice.transcript.isNotBlank(),
                modifier = Modifier
                    .weight(1.5f)
                    .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget),
                colors = ButtonDefaults.buttonColors(
                    containerColor = semantic.truthAccent,
                    contentColor = colors.onSecondary,
                ),
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(ZehnSpacing.xs))
                Text("تأیید و ثبت در واقعیت")
            }
        }
    }
}

@Composable
private fun PreviewSideBranchResult(
    branch: ClassificationSideBranchDto,
    ms: Double?,
) {
    val semantic = ZehnTheme.semantic
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs)) {
        Text(
            text = buildString {
                append("وضعیت: ${branch.status} · ذخیره نمی‌شود")
                ms?.let { append(" · ${formatDurationMs(it)}") }
            },
            style = MaterialTheme.typography.labelSmall,
            color = semantic.mutedText,
        )
        if (branch.accepted.isEmpty() && branch.dropped.isEmpty()) {
            Text(
                text = "پیشنهاد دسته‌بندی استخراج نشد.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        branch.accepted.forEach { p ->
            val conf = p.confidence?.let { " · ${"%.2f".format(it)}" }.orEmpty()
            Text(
                text = "[${p.semanticType}] ${p.subject ?: "?"} ${p.predicate} ${p.objectText ?: ""}$conf",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurface,
            )
        }
        branch.dropped.forEach { d ->
            Text(
                text = "ردشده: ${d.reasonCode} (${d.errorType})",
                style = MaterialTheme.typography.bodySmall,
                color = semantic.errorAccent,
            )
        }
    }
}

@Composable
private fun ErrorStageContent(
    voice: VoiceCaptureState,
    onRetry: () -> Unit,
    onSwitchToAndroidSpeech: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ZehnSpacing.md),
    ) {
        Text(
            text = "خطا در پردازش صدا",
            style = MaterialTheme.typography.titleMedium,
            color = semantic.errorAccent,
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = semantic.errorContainer,
        ) {
            Text(
                text = voice.errorMessage ?: "خطای ناشناخته در تبدیل گفتار به متن",
                style = MaterialTheme.typography.bodyMedium,
                color = semantic.errorAccent,
                modifier = Modifier.padding(ZehnSpacing.md),
            )
        }

        if (voice.canFallbackToAndroidSpeech) {
            Button(
                onClick = onSwitchToAndroidSpeech,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                ),
            ) {
                Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(ZehnSpacing.sm))
                Text("ادامه با تشخیص گفتار بومی اندروید")
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
        ) {
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget),
            ) {
                Text("بستن")
            }
            Button(
                onClick = onRetry,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget),
            ) {
                Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(ZehnSpacing.xs))
                Text("ضبط مجدد")
            }
        }
    }
}

@Composable
private fun VoiceBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
            modifier = Modifier.padding(horizontal = ZehnSpacing.md - 2.dp, vertical = ZehnSpacing.xs),
        )
    }
}

fun voiceProviderDisplayName(provider: String): String = when (provider.lowercase()) {
    ClientSettings.VOICE_PROVIDER_AUTO -> "خودکار (Auto)"
    ClientSettings.VOICE_PROVIDER_WHISPER -> "Whisper لوکال"
    ClientSettings.VOICE_PROVIDER_GEMINI -> "Gemini Audio"
    ClientSettings.VOICE_PROVIDER_ANDROID -> "گفتار اندروید"
    ClientSettings.VOICE_PROVIDER_TINYASR -> "TinyASR (آزمایشی)"
    else -> provider
}

fun formatElapsedTimer(elapsedMs: Long): String {
    val totalSec = (elapsedMs / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%02d:%02d".format(mins, secs)
}

@Preview(name = "Voice Recording Dark (fa)", locale = "fa", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun VoiceRecordingDarkPreview() {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        ZehnTheme(darkTheme = true) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                VoiceCaptureSheetBody(
                    voice = VoiceCaptureState(
                        stage = VoiceCaptureStage.RECORDING,
                        amplitude = 0.65f,
                        waveform = listOf(
                            0.1f, 0.2f, 0.45f, 0.7f, 0.35f, 0.8f, 0.9f, 0.6f, 0.3f, 0.5f,
                            0.75f, 0.4f, 0.85f, 0.95f, 0.6f, 0.45f, 0.25f, 0.65f, 0.8f, 0.5f,
                            0.3f, 0.55f, 0.7f, 0.4f, 0.2f, 0.5f, 0.65f, 0.4f,
                        ),
                        elapsedMs = 6400L,
                        hardwareNoiseSuppressor = true,
                    ),
                    configuredProvider = ClientSettings.VOICE_PROVIDER_AUTO,
                    noiseReductionEnabled = true,
                    activeJob = null,
                    developerMode = false,
                    onStopRecording = {},
                    onMinimize = {},
                    onCancel = {},
                    onTranscriptChanged = {},
                    onToggleCommitClassify = {},
                    onRunSideBranchPreview = {},
                    onCommit = {},
                    onRetry = {},
                    onSwitchToAndroidSpeech = {},
                )
            }
        }
    }
}

@Preview(name = "Voice Preview Commit Light (fa)", locale = "fa", uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Composable
private fun VoicePreviewLightPreview() {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        ZehnTheme(darkTheme = false) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                VoiceCaptureSheetBody(
                    voice = VoiceCaptureState(
                        stage = VoiceCaptureStage.PREVIEW,
                        transcript = "امروز با علی دربارهٔ معماری جدید پروژه ذهن جلسه داشتیم.",
                        providerUsed = "faster-whisper",
                        modelUsed = "faster-whisper/small",
                        sttMs = 840.0,
                        audioDurationS = 3.4,
                        noiseReduced = true,
                        fallbackReason = "gemini key not configured; routed to local faster-whisper",
                        previewClassification = ClassificationSideBranchDto(
                            status = "ok",
                            isolated = true,
                            stored = false,
                            accepted = listOf(
                                ClassificationAcceptedDto(
                                    semanticType = "Event",
                                    subject = "علی",
                                    predicate = "met_about",
                                    objectText = "پروژه ذهن",
                                    confidence = 0.93,
                                ),
                            ),
                        ),
                        previewClassifyMs = 420.0,
                    ),
                    configuredProvider = ClientSettings.VOICE_PROVIDER_AUTO,
                    noiseReductionEnabled = true,
                    activeJob = null,
                    developerMode = false,
                    onStopRecording = {},
                    onMinimize = {},
                    onCancel = {},
                    onTranscriptChanged = {},
                    onToggleCommitClassify = {},
                    onRunSideBranchPreview = {},
                    onCommit = {},
                    onRetry = {},
                    onSwitchToAndroidSpeech = {},
                )
            }
        }
    }
}
