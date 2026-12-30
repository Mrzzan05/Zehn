package com.zehn.app.ui.screens

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.zehn.app.data.AssertionDto
import com.zehn.app.data.ClassificationSideBranchDto
import com.zehn.app.data.ClientSettings
import com.zehn.app.data.EntityCategory
import com.zehn.app.data.EntityDto
import com.zehn.app.data.EntityProfileDto
import com.zehn.app.data.HealthResponse
import com.zehn.app.data.IngestOutcomeDto
import com.zehn.app.data.IngestRealityDto
import com.zehn.app.data.IngestResponse
import com.zehn.app.data.ObservationDto
import com.zehn.app.data.PendingOutboxEntry
import com.zehn.app.data.SnapshotCounts
import com.zehn.app.data.SnapshotResponse
import com.zehn.app.data.TelemetryEntryDto
import com.zehn.app.data.TimelineEntryDto
import com.zehn.app.ui.ConnectionState
import com.zehn.app.ui.ZehnUiState
import com.zehn.app.ui.components.categoryIcon
import com.zehn.app.ui.components.formatCompactTimestamp
import com.zehn.app.ui.components.formatDurationMs
import com.zehn.app.ui.components.formatTripleChip
import com.zehn.app.ui.components.semanticCategoryColor
import com.zehn.app.ui.components.voiceProviderDisplayName
import com.zehn.app.ui.theme.ZehnSpacing
import com.zehn.app.ui.theme.ZehnTheme
import com.zehn.app.ui.theme.toPersianDigits

@Composable
fun HomeScreen(
    ui: ZehnUiState,
    onDraftChanged: (String) -> Unit,
    onSendDraft: () -> Unit,
    onRecordTapped: () -> Unit,
    onDismissVoiceNotice: () -> Unit,
    onDismissLastIngest: () -> Unit,
    onRetryOutbox: () -> Unit,
    onRemoveOutboxEntry: (String) -> Unit,
    onOpenCategory: (EntityCategory) -> Unit,
    onOpenEntityById: (Int) -> Unit,
    onOpenEntityByName: (String, String?) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenLogs: () -> Unit,
) {
    val recentEntries = ui.snapshot.timeline.asReversed().take(8)
    val countsByCategory = ui.snapshot.profiles.groupingBy {
        EntityCategory.fromEntityType(it.entity.entityType)
    }.eachCount()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(
            start = ZehnSpacing.screenHorizontal,
            end = ZehnSpacing.screenHorizontal,
            top = ZehnSpacing.md,
            bottom = ZehnSpacing.xxl,
        ),
        verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xl),
    ) {
        // 1. Unified Voice-First Capture Hub (1 primary accent action + inline tonal composer)
        item {
            CaptureHubSurface(
                draftText = ui.draftText,
                isIngesting = ui.isIngesting,
                voiceProvider = ui.settings.voiceProvider,
                previewBeforeCommit = ui.settings.previewBeforeCommit,
                modelLabel = ui.settings.model,
                classifyEnabled = ui.settings.classifyEnabled,
                voiceStatusMessage = ui.voiceStatusMessage,
                bannerError = ui.bannerError,
                onDraftChanged = onDraftChanged,
                onSendDraft = onSendDraft,
                onRecordTapped = onRecordTapped,
                onDismissVoiceNotice = onDismissVoiceNotice,
            )
        }

        // 1.5 Persistent Offline Outbox (protects long voice/text observations against network drops)
        if (ui.pendingOutbox.isNotEmpty() && ui.activeJob == null) {
            item {
                PendingOutboxSurface(
                    entries = ui.pendingOutbox,
                    isRetrying = ui.isRetryingOutbox,
                    onRetryAll = onRetryOutbox,
                    onRemove = onRemoveOutboxEntry,
                )
            }
        }

        // 2. Animated Latest Ingestion Result (spring reveal, zero wall-of-borders)
        item {
            AnimatedVisibility(
                visible = ui.lastIngest != null,
                enter = fadeIn() + expandVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessLow,
                    ),
                ),
                exit = fadeOut() + shrinkVertically(),
            ) {
                ui.lastIngest?.let { ingest ->
                    LastIngestSurface(
                        ingest = ingest,
                        clientRttMs = ui.lastIngestClientRttMs,
                        onDismiss = onDismissLastIngest,
                        onOpenEntityById = onOpenEntityById,
                        onOpenLogs = onOpenLogs,
                    )
                }
            }
        }

        // 3. Reality Category Strip (above the fold, compact tonal pills + quick Search trigger)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(ZehnSpacing.md)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "واقعیت شخصی",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "${ui.snapshot.counts.entities.toPersianDigits()} موجودیت · ${ui.snapshot.counts.relationships.toPersianDigits()} پیوند",
                        style = MaterialTheme.typography.bodySmall,
                        color = ZehnTheme.semantic.mutedText,
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                ) {
                    val orderedCategories = buildList {
                        add(EntityCategory.PEOPLE)
                        add(EntityCategory.PLACES_ORGS)
                        add(EntityCategory.PROJECTS_TOPICS)
                        add(EntityCategory.EVENTS)
                        if ((countsByCategory[EntityCategory.OTHER] ?: 0) > 0) {
                            add(EntityCategory.OTHER)
                        }
                    }
                    orderedCategories.forEach { category ->
                        RealityCategoryChip(
                            category = category,
                            count = countsByCategory[category] ?: 0,
                            onClick = { onOpenCategory(category) },
                        )
                    }
                }
            }
        }

        // 4. Unified Tonal Today & Recent Feed (hairline dividers instead of wall-of-cards)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(ZehnSpacing.md)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "امروز و اخیر",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                    ) {
                        Text(
                            text = "${ui.snapshot.counts.observations.toPersianDigits()} مشاهده",
                            style = MaterialTheme.typography.bodySmall,
                            color = ZehnTheme.semantic.mutedText,
                        )
                        Surface(
                            modifier = Modifier
                                .defaultMinSize(minWidth = ZehnSpacing.minTouchTarget, minHeight = 36.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onOpenSearch),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Row(
                                modifier = Modifier.padding(
                                    horizontal = ZehnSpacing.md,
                                    vertical = ZehnSpacing.xs + 2.dp,
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = "جستجو",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "جستجو",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            ),
                        ),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    if (recentEntries.isEmpty()) {
                        Column(
                            modifier = Modifier.padding(ZehnSpacing.xl),
                            verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
                        ) {
                            Text(
                                text = "هنوز مشاهده‌ای ثبت نشده است",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "اولین مشاهدهٔ صوتی یا متنی خود را در بالا ثبت کنید تا نقشهٔ ذهن شما شکل بگیرد.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            recentEntries.forEachIndexed { index, entry ->
                                ObservationFeedRow(
                                    entry = entry,
                                    onOpenEntityByName = onOpenEntityByName,
                                )
                                if (index < recentEntries.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = ZehnSpacing.lg),
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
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
private fun CaptureHubSurface(
    draftText: String,
    isIngesting: Boolean,
    voiceProvider: String,
    previewBeforeCommit: Boolean,
    modelLabel: String,
    classifyEnabled: Boolean,
    voiceStatusMessage: String?,
    bannerError: String?,
    onDraftChanged: (String) -> Unit,
    onSendDraft: () -> Unit,
    onRecordTapped: () -> Unit,
    onDismissVoiceNotice: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val semantic = ZehnTheme.semantic
    val colors = MaterialTheme.colorScheme

    val pulseTransition = rememberInfiniteTransition(label = "voice_halo")
    val haloScale by pulseTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.16f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "halo_scale",
    )
    val wavePhase by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "wave_phase",
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow,
                ),
            ),
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(ZehnSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(ZehnSpacing.lg),
        ) {
            // Top subtle context strip: active model & side-branch flag
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "ثبت مشاهده",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TonalTag(
                        text = modelLabel,
                        containerColor = colors.surfaceContainerHigh,
                        contentColor = colors.primary,
                    )
                    if (classifyEnabled) {
                        TonalTag(
                            text = "+classify",
                            containerColor = semantic.warningContainer,
                            contentColor = semantic.warningAccent,
                        )
                    }
                }
            }

            // Primary Accent Hero: Voice Capture Trigger (ONLY primary accent on Home)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 76.dp)
                    .clip(MaterialTheme.shapes.large)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onRecordTapped()
                    },
                shape = MaterialTheme.shapes.large,
                color = semantic.voiceContainer,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ZehnSpacing.lg, vertical = ZehnSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.lg),
                ) {
                    Box(
                        modifier = Modifier.size(56.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .scale(haloScale)
                                .clip(CircleShape)
                                .background(semantic.voiceAccent.copy(alpha = 0.22f)),
                        )
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(semantic.voiceAccent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = "ضبط صدا",
                                tint = semantic.onVoiceAccent,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "ضبط مشاهدهٔ صوتی",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.onSurface,
                        )
                        Text(
                            text = buildString {
                                append(voiceProviderDisplayName(voiceProvider))
                                append(if (previewBeforeCommit) " · پیش‌نمایش قبل از ثبت" else " · ثبت مستقیم")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Organic ambient amplitude bars (ready for real RMS amplitude in Phase B)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val barFactors = listOf(0.45f, 0.9f, 0.65f, 1.0f, 0.5f)
                        barFactors.forEachIndexed { idx, base ->
                            val heightDp = (8f + 16f * base * if (idx % 2 == 0) wavePhase else (1.35f - wavePhase)).dp
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(heightDp)
                                    .clip(CircleShape)
                                    .background(semantic.voiceAccent.copy(alpha = 0.65f)),
                            )
                        }
                    }
                }
            }

            // Voice status notice (inline, animated)
            AnimatedVisibility(visible = voiceStatusMessage != null) {
                voiceStatusMessage?.let { msg ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.small,
                        color = semantic.warningContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                start = ZehnSpacing.md,
                                end = ZehnSpacing.xs,
                                top = ZehnSpacing.sm,
                                bottom = ZehnSpacing.sm,
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.warningAccent,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = onDismissVoiceNotice,
                                modifier = Modifier.size(ZehnSpacing.minTouchTarget),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "بستن",
                                    tint = semantic.warningAccent,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.6f))

            // Secondary Action: Seamless tonal Quick Text Composer
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget),
                    shape = MaterialTheme.shapes.medium,
                    color = colors.surfaceContainerHigh,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = ZehnSpacing.lg, vertical = ZehnSpacing.md),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (draftText.isEmpty()) {
                            Text(
                                text = "یا کوتاه بنویسید… مثلاً: امروز با علی جلسه داشتم",
                                style = MaterialTheme.typography.bodyMedium,
                                color = semantic.mutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = draftText,
                            onValueChange = onDraftChanged,
                            enabled = !isIngesting,
                            maxLines = 4,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = colors.onSurface,
                            ),
                            cursorBrush = SolidColor(colors.primary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                val canSend = draftText.isNotBlank() && !isIngesting
                Surface(
                    modifier = Modifier
                        .size(ZehnSpacing.minTouchTarget)
                        .clip(CircleShape)
                        .clickable(enabled = canSend) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSendDraft()
                        },
                    shape = CircleShape,
                    color = if (canSend) colors.primaryContainer else colors.surfaceContainerHigh,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        AnimatedContent(targetState = isIngesting, label = "send_spinner") { busy ->
                            if (busy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = colors.primary,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = "ارسال مشاهده",
                                    tint = if (canSend) {
                                        colors.onPrimaryContainer
                                    } else {
                                        semantic.mutedText
                                    },
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Inline error feedback
            AnimatedVisibility(visible = bannerError != null) {
                bannerError?.let { err ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.small,
                        color = semantic.errorContainer,
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.errorAccent,
                            modifier = Modifier.padding(ZehnSpacing.md),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RealityCategoryChip(
    category: EntityCategory,
    count: Int,
    onClick: () -> Unit,
) {
    val accent = semanticCategoryColor(category)
    val persianTitle = when (category) {
        EntityCategory.PEOPLE -> "افراد"
        EntityCategory.PLACES_ORGS -> "مکان‌ها و سازمان‌ها"
        EntityCategory.PROJECTS_TOPICS -> "پروژه‌ها و موضوعات"
        EntityCategory.EVENTS -> "رویدادها"
        EntityCategory.OTHER -> "سایر"
    }

    Surface(
        modifier = Modifier
            .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = ZehnSpacing.md,
                vertical = ZehnSpacing.sm + 2.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = categoryIcon(category),
                    contentDescription = persianTitle,
                    tint = accent,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = persianTitle,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = count.toPersianDigits(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = accent,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ObservationFeedRow(
    entry: TimelineEntryDto,
    onOpenEntityByName: (String, String?) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ZehnSpacing.lg, vertical = ZehnSpacing.md + 2.dp),
        verticalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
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
            text = entry.observation.rawText,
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
                    val isRelation = a.assertionType == "relationship"
                    TonalTag(
                        text = formatTripleChip(a.subject, a.predicate, a.objectValue),
                        containerColor = if (isRelation) {
                            colors.secondaryContainer
                        } else {
                            colors.tertiaryContainer
                        },
                        contentColor = if (isRelation) {
                            colors.onSecondaryContainer
                        } else {
                            colors.onTertiaryContainer
                        },
                        onClick = { onOpenEntityByName(a.subject, a.subjectType) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LastIngestSurface(
    ingest: IngestResponse,
    clientRttMs: Double?,
    onDismiss: () -> Unit,
    onOpenEntityById: (Int) -> Unit,
    onOpenLogs: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic
    val ok = ingest.reality.status == "ok"
    val totalMs = clientRttMs ?: ingest.telemetry?.totalMs
    val latencyColor = when {
        totalMs == null -> colors.onSurfaceVariant
        totalMs < 3_500.0 -> semantic.truthAccent
        totalMs < 12_000.0 -> semantic.warningAccent
        else -> semantic.errorAccent
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainer,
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TonalTag(
                        text = if (ok) "ثبت شد" else "خطا در ثبت",
                        containerColor = if (ok) semantic.truthContainer else semantic.errorContainer,
                        contentColor = if (ok) semantic.truthAccent else semantic.errorAccent,
                    )
                    ingest.reality.observation?.let {
                        Text(
                            text = "Obs #${it.id}",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    if (totalMs != null) {
                        TonalTag(
                            text = formatDurationMs(totalMs),
                            containerColor = colors.surfaceContainerHighest,
                            contentColor = latencyColor,
                            onClick = onOpenLogs,
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(ZehnSpacing.minTouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "بستن",
                        tint = semantic.mutedText,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (ingest.reality.error != null) {
                Text(
                    text = ingest.reality.error,
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.errorAccent,
                )
            }

            val stageSummary = buildString {
                append("پذیرفته‌شده: ${ingest.reality.outcomes.size.toPersianDigits()}")
                val drops = ingest.reality.normalizationDrops + ingest.reality.validationDrops
                if (drops > 0) append(" · ردشده در فایروال: ${drops.toPersianDigits()}")
                ingest.telemetry?.sttMs?.let { append(" · صدا ${formatDurationMs(it)}") }
                ingest.telemetry?.extractionMs?.let { append(" · استخراج ${formatDurationMs(it)}") }
                ingest.telemetry?.classificationMs?.let { append(" · دسته‌بندی ${formatDurationMs(it)}") }
            }
            Text(
                text = stageSummary,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )

            if (ingest.reality.outcomes.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.xs + 2.dp),
                    verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs + 2.dp),
                ) {
                    ingest.reality.outcomes.forEach { o ->
                        TonalTag(
                            text = formatTripleChip(o.subject, o.predicate, o.objectValue),
                            containerColor = colors.primaryContainer,
                            contentColor = colors.onPrimaryContainer,
                            onClick = o.subjectEntityId?.let { id -> { onOpenEntityById(id) } },
                        )
                    }
                }
            }

            ingest.classificationSideBranch?.let { branch ->
                ClassificationSideBranchBlock(branch)
            }
        }
    }
}

@Composable
private fun ClassificationSideBranchBlock(branch: ClassificationSideBranchDto) {
    val semantic = ZehnTheme.semantic
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = semantic.warningContainer,
    ) {
        Column(
            modifier = Modifier.padding(ZehnSpacing.md),
            verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "[6] شاخهٔ ایزولهٔ دسته‌بندی · ذخیره نمی‌شود",
                    style = MaterialTheme.typography.labelMedium,
                    color = semantic.warningAccent,
                )
                if (branch.errorType != null) {
                    Text(
                        text = branch.errorType,
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.errorAccent,
                    )
                }
            }
            branch.accepted.forEach { p ->
                val confText = p.confidence?.let { " (conf=${"%.2f".format(it)})" }.orEmpty()
                Text(
                    text = "[${p.semanticType}] ${p.subject ?: "?"} ${p.predicate} ${p.objectText ?: ""}$confText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            branch.dropped.forEach { d ->
                Text(
                    text = "drop ${d.reasonCode}: ${d.errorType}",
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.errorAccent,
                )
            }
        }
    }
}

@Composable
private fun PendingOutboxSurface(
    entries: List<PendingOutboxEntry>,
    isRetrying: Boolean,
    onRetryAll: () -> Unit,
    onRemove: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = MaterialTheme.shapes.large,
        color = semantic.warningContainer,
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudOff,
                        contentDescription = null,
                        tint = semantic.warningAccent,
                        modifier = Modifier.size(20.dp),
                    )
                    Column {
                        Text(
                            text = "صف ارسال آفلاین (${entries.size.toPersianDigits()} مورد محفوظ)",
                            style = MaterialTheme.typography.titleSmall,
                            color = semantic.warningAccent,
                        )
                        Text(
                            text = "در صورت قطع اینترنت هیچ متنی از دست نمی‌رود",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
                Button(
                    enabled = !isRetrying,
                    onClick = onRetryAll,
                    modifier = Modifier.defaultMinSize(minHeight = 40.dp),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isRetrying) "در حال ارسال…" else "ارسال مجدد")
                }
            }

            entries.take(3).forEach { entry ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = colors.surfaceContainerLow,
                ) {
                    Row(
                        modifier = Modifier.padding(
                            start = ZehnSpacing.md,
                            end = ZehnSpacing.xs,
                            top = ZehnSpacing.sm,
                            bottom = ZehnSpacing.sm,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            entry.lastError?.let { err ->
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.mutedText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        IconButton(
                            onClick = { onRemove(entry.clientRequestId) },
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "حذف از صف",
                                tint = semantic.mutedText,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TonalTag(
    text: String,
    containerColor: Color,
    contentColor: Color,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        modifier = Modifier
            .clip(CircleShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = CircleShape,
        color = containerColor,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
            modifier = Modifier.padding(horizontal = ZehnSpacing.md - 2.dp, vertical = ZehnSpacing.xs + 1.dp),
        )
    }
}

// --- Previews (Dark & Light, Persian RTL with realistic Zehn data) ---

private fun previewHomeUiState(): ZehnUiState {
    val obs1 = ObservationDto(
        id = 14,
        rawText = "متین دانشجوی دانشگاه صنعتی شریف هستش و روی پروژه ذهن همکاری می‌کنیم.",
        createdAt = "2026-12-29T09:50:00+00:00",
    )
    val obs2 = ObservationDto(
        id = 13,
        rawText = "امروز با سارا در کافه نزدیک دانشگاه ارومیه جلسه داشتیم.",
        createdAt = "2026-12-29T08:15:00+00:00",
    )
    val obs3 = ObservationDto(
        id = 12,
        rawText = "Mehrsan is focused before the thesis defense.",
        createdAt = "2026-12-28T17:04:00+00:00",
    )
    val sampleProfiles = listOf(
        EntityProfileDto(EntityDto(1, "متین", "Person")),
        EntityProfileDto(EntityDto(2, "سارا", "Person")),
        EntityProfileDto(EntityDto(3, "دانشگاه صنعتی شریف", "University")),
        EntityProfileDto(EntityDto(4, "پروژه ذهن", "Project")),
    )
    val snapshot = SnapshotResponse(
        counts = SnapshotCounts(observations = 14, assertions = 18, entities = 16, relationships = 11),
        profiles = sampleProfiles,
        timeline = listOf(
            TimelineEntryDto(
                observation = obs3,
                assertions = listOf(
                    AssertionDto(3, "attribute", "Mehrsan", "Person", "mood", "focused"),
                ),
            ),
            TimelineEntryDto(
                observation = obs2,
                assertions = listOf(
                    AssertionDto(16, "relationship", "سارا", "Person", "met_at", "کافه", "Place"),
                ),
            ),
            TimelineEntryDto(
                observation = obs1,
                assertions = listOf(
                    AssertionDto(18, "relationship", "متین", "Person", "studies_at", "دانشگاه صنعتی شریف", "University"),
                ),
            ),
        ),
    )
    return ZehnUiState(
        settings = ClientSettings(model = "gemini-2.5-flash"),
        connectionState = ConnectionState.CONNECTED,
        health = HealthResponse(status = "ok", voiceEnabled = false),
        snapshot = snapshot,
        lastIngestClientRttMs = 1140.0,
        lastIngest = IngestResponse(
            reality = IngestRealityDto(
                status = "ok",
                observation = obs1,
                outcomes = listOf(
                    IngestOutcomeDto(
                        assertionId = 18,
                        assertionType = "relationship",
                        subject = "متین",
                        subjectType = "Person",
                        predicate = "studies_at",
                        objectValue = "دانشگاه صنعتی شریف",
                        objectType = "University",
                        subjectEntityId = 1,
                    ),
                ),
            ),
            telemetry = TelemetryEntryDto(extractionMs = 980.0, totalMs = 1040.0),
            snapshot = snapshot,
        ),
    )
}

@Preview(
    name = "Home Dark (fa RTL)",
    locale = "fa",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true,
)
@Composable
private fun HomeScreenDarkPreview() {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        ZehnTheme(darkTheme = true) {
            HomeScreen(
                ui = previewHomeUiState(),
                onDraftChanged = {},
                onSendDraft = {},
                onRecordTapped = {},
                onDismissVoiceNotice = {},
                onDismissLastIngest = {},
                onRetryOutbox = {},
                onRemoveOutboxEntry = {},
                onOpenCategory = {},
                onOpenEntityById = {},
                onOpenEntityByName = { _, _ -> },
                onOpenSearch = {},
                onOpenLogs = {},
            )
        }
    }
}

@Preview(
    name = "Home Light (fa RTL)",
    locale = "fa",
    uiMode = Configuration.UI_MODE_NIGHT_NO,
    showBackground = true,
)
@Composable
private fun HomeScreenLightPreview() {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        ZehnTheme(darkTheme = false) {
            HomeScreen(
                ui = previewHomeUiState(),
                onDraftChanged = {},
                onSendDraft = {},
                onRecordTapped = {},
                onDismissVoiceNotice = {},
                onDismissLastIngest = {},
                onRetryOutbox = {},
                onRemoveOutboxEntry = {},
                onOpenCategory = {},
                onOpenEntityById = {},
                onOpenEntityByName = { _, _ -> },
                onOpenSearch = {},
                onOpenLogs = {},
            )
        }
    }
}
