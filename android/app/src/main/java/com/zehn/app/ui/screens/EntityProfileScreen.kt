package com.zehn.app.ui.screens

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HideSource
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.zehn.app.data.AttributeHistoryEntryDto
import com.zehn.app.data.AttributeProvenanceDto
import com.zehn.app.data.EntityCategory
import com.zehn.app.data.EntityDto
import com.zehn.app.data.EntityProfileDto
import com.zehn.app.data.FragmentationClusterDto
import com.zehn.app.data.ObservationDto
import com.zehn.app.data.RelationshipViewDto
import com.zehn.app.data.SnapshotResponse
import com.zehn.app.data.TimelineEntryDto
import com.zehn.app.data.displayString
import com.zehn.app.ui.components.formatCompactTimestamp
import com.zehn.app.ui.components.semanticCategoryColor
import com.zehn.app.ui.theme.ZehnSpacing
import com.zehn.app.ui.theme.ZehnTheme
import com.zehn.app.ui.theme.toPersianDigits
import kotlinx.serialization.json.JsonPrimitive

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntityProfileScreen(
    profile: EntityProfileDto?,
    isLoading: Boolean,
    snapshot: SnapshotResponse,
    onBack: () -> Unit,
    onOpenEntity: (Int) -> Unit,
    onOpenTrace: (Int) -> Unit,
    onRetractAssertion: (assertionId: Int, label: String) -> Unit = { _, _ -> },
) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic
    var pendingRetract by remember { mutableStateOf<Pair<Int, String>?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ZehnSpacing.sm, vertical = ZehnSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(ZehnSpacing.minTouchTarget),
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "بازگشت")
            }
            Text(
                text = "پروفایل موجودیت",
                style = MaterialTheme.typography.titleMedium,
                color = colors.onBackground,
                modifier = Modifier.weight(1f),
            )
            Surface(
                shape = CircleShape,
                color = semantic.truthContainer,
            ) {
                Text(
                    text = "فقط‌خواندنی",
                    style = MaterialTheme.typography.labelSmall,
                    color = semantic.truthAccent,
                    modifier = Modifier.padding(horizontal = ZehnSpacing.md, vertical = ZehnSpacing.xs),
                )
            }
        }

        if (profile == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (isLoading) {
                    CircularProgressIndicator(color = colors.primary)
                } else {
                    Text("موجودیت پیدا نشد.", color = colors.onSurfaceVariant)
                }
            }
            return
        }

        val category = EntityCategory.fromEntityType(profile.entity.entityType)
        val accent = semanticCategoryColor(category)
        val avatarInitial = profile.entity.name.trim().firstOrNull()?.uppercase() ?: "؟"
        val relatedClusters: List<FragmentationClusterDto> = remember(snapshot.fragmentation, profile.entity.id) {
            snapshot.fragmentation.filter { profile.entity.id in it.entityIds }
        }
        val supportingObs = remember(snapshot.timeline, profile.supportingObservationIds) {
            val idSet = profile.supportingObservationIds.toSet()
            snapshot.timeline.filter { it.observation.id in idSet }.asReversed()
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                horizontal = ZehnSpacing.screenHorizontal,
                vertical = ZehnSpacing.md,
            ),
            verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xl),
        ) {
            // 1. Identity Hero Surface (Avatar + Stats Grid)
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = colors.surfaceContainerLow,
                ) {
                    Column(
                        modifier = Modifier.padding(ZehnSpacing.lg),
                        verticalArrangement = Arrangement.spacedBy(ZehnSpacing.lg),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.lg),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = avatarInitial,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = accent,
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
                            ) {
                                Text(
                                    text = profile.entity.name,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = colors.onSurface,
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = accent.copy(alpha = 0.15f),
                                    ) {
                                        Text(
                                            text = profile.entity.entityType,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = accent,
                                            modifier = Modifier.padding(
                                                horizontal = ZehnSpacing.md,
                                                vertical = 2.dp,
                                            ),
                                        )
                                    }
                                    Text(
                                        text = "#${profile.entity.id}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = semantic.mutedText,
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                        ) {
                            ProfileStatTile(
                                label = "حقایق",
                                value = profile.attributes.size.toPersianDigits(),
                                modifier = Modifier.weight(1f),
                            )
                            ProfileStatTile(
                                label = "پیوندها",
                                value = (profile.outgoing.size + profile.incoming.size).toPersianDigits(),
                                modifier = Modifier.weight(1f),
                            )
                            ProfileStatTile(
                                label = "منابع",
                                value = profile.supportingObservationIds.size.toPersianDigits(),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            // 2. Fragmentation Diagnostic Notice (if part of any cluster)
            if (relatedClusters.isNotEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = semantic.warningContainer,
                    ) {
                        Column(
                            modifier = Modifier.padding(ZehnSpacing.lg),
                            verticalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                            ) {
                                Icon(
                                    Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = semantic.warningAccent,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = "احتمال تکه‌تکه‌شدن موجودیت",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = semantic.warningAccent,
                                )
                            }
                            Text(
                                text = "تشخیصی و فقط‌خواندنی: ذهن هرگز موجودیت‌ها را بی‌اجازه ادغام نمی‌کند.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                            relatedClusters.forEach { cluster ->
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                                    verticalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                                ) {
                                    cluster.entityIds.zip(cluster.names).forEach { (id, name) ->
                                        val isCurrent = id == profile.entity.id
                                        Surface(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .then(
                                                    if (!isCurrent) Modifier.clickable { onOpenEntity(id) }
                                                    else Modifier,
                                                ),
                                            shape = CircleShape,
                                            color = if (isCurrent) colors.primaryContainer else colors.surfaceContainerHigh,
                                        ) {
                                            Text(
                                                text = "#$id $name",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (isCurrent) colors.onPrimaryContainer else semantic.warningAccent,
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
                    }
                }
            }

            // 3. Known Facts & Attribute Evolution Timeline
            item {
                Column(verticalArrangement = Arrangement.spacedBy(ZehnSpacing.md)) {
                    ProfileSectionTitle("حقایق و سیر تغییرات", profile.attributes.size.toPersianDigits())
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = colors.surfaceContainerLow,
                    ) {
                        if (profile.attributes.isEmpty()) {
                            Text(
                                text = "هنوز ویژگی یا حقیقتی برای این موجودیت ثبت نشده است.",
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.mutedText,
                                modifier = Modifier.padding(ZehnSpacing.lg),
                            )
                        } else {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                profile.attributes.forEachIndexed { idx, attr ->
                                    AttributeEvolutionRow(
                                        attr = attr,
                                        onRequestRetract = { aid, label -> pendingRetract = aid to label },
                                    )
                                    if (idx < profile.attributes.lastIndex) {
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

            // 4. Relationships (Outgoing & Incoming)
            item {
                val relCount = "${profile.outgoing.size.toPersianDigits()} خروجی · ${profile.incoming.size.toPersianDigits()} ورودی"
                Column(verticalArrangement = Arrangement.spacedBy(ZehnSpacing.md)) {
                    ProfileSectionTitle("روابط و پیوندها", relCount)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = colors.surfaceContainerLow,
                    ) {
                        val allRels = profile.outgoing.map { it to true } + profile.incoming.map { it to false }
                        if (allRels.isEmpty()) {
                            Text(
                                text = "هنوز پیوندی برای این موجودیت ثبت نشده است.",
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.mutedText,
                                modifier = Modifier.padding(ZehnSpacing.lg),
                            )
                        } else {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                allRels.forEachIndexed { idx, (rel, isOut) ->
                                    ProfileRelationshipRow(
                                        rel = rel,
                                        isOutgoing = isOut,
                                        onOpenCounterpart = {
                                            onOpenEntity(if (isOut) rel.targetEntityId else rel.sourceEntityId)
                                        },
                                        onOpenTrace = { onOpenTrace(rel.relationshipId) },
                                        onRequestRetract = {
                                            pendingRetract = rel.assertionId to "${rel.sourceEntityName} · ${rel.relationType} · ${rel.targetEntityName}"
                                        },
                                    )
                                    if (idx < allRels.lastIndex) {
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

            // 5. Supporting Observations (Sources)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(ZehnSpacing.md)) {
                    ProfileSectionTitle("مشاهدات منبع", supportingObs.size.toPersianDigits())
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = colors.surfaceContainerLow,
                    ) {
                        if (supportingObs.isEmpty()) {
                            Text(
                                text = "مشاهدهٔ منبعی در اسنپ‌شات فعلی وجود ندارد.",
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.mutedText,
                                modifier = Modifier.padding(ZehnSpacing.lg),
                            )
                        } else {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                supportingObs.forEachIndexed { idx, entry ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = ZehnSpacing.lg, vertical = ZehnSpacing.md),
                                        verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                text = "Obs #${entry.observation.id}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = semantic.truthAccent,
                                            )
                                            Text(
                                                text = formatCompactTimestamp(entry.observation.createdAt).toPersianDigits(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = semantic.mutedText,
                                            )
                                        }
                                        Text(
                                            text = "«${entry.observation.rawText}»",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.onSurface,
                                        )
                                    }
                                    if (idx < supportingObs.lastIndex) {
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

            // Honest Reality Engine Footer
            item {
                Text(
                    text = "نمایش فقط‌خواندنی از موتور واقعیت (RFC-004 §11). تنها حقایق تاییدشده توسط Semantic Firewall در اینجا نمایش داده می‌شوند.",
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.mutedText,
                    modifier = Modifier.padding(bottom = ZehnSpacing.lg),
                )
            }
        }
    }

    pendingRetract?.let { (assertionId, label) ->
        AlertDialog(
            onDismissRequest = { pendingRetract = null },
            title = { Text("لغو غیرتخریبی ادعا") },
            text = {
                Text(
                    text = "ادعای «$label» از پروفایل و گراف پنهان می‌شود، اما مشاهدهٔ اصلی در تاریخچه دست‌نخورده باقی می‌ماند و قابل بازیابی است.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRetract = null
                        onRetractAssertion(assertionId, label)
                    },
                ) {
                    Text("تأیید و پنهان‌کردن")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRetract = null }) {
                    Text("انصراف")
                }
            },
        )
    }
}

@Composable
private fun ProfileSectionTitle(title: String, trailing: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = trailing,
            style = MaterialTheme.typography.bodySmall,
            color = ZehnTheme.semantic.mutedText,
        )
    }
}

@Composable
private fun ProfileStatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(vertical = ZehnSpacing.md, horizontal = ZehnSpacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = ZehnTheme.semantic.mutedText,
            )
        }
    }
}

@Composable
private fun AttributeEvolutionRow(
    attr: AttributeProvenanceDto,
    onRequestRetract: (Int, String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic
    var expanded by remember(attr.key) { mutableStateOf(attr.history.size > 1) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
            .clickable(enabled = attr.history.size > 1) { expanded = !expanded }
            .padding(horizontal = ZehnSpacing.lg, vertical = ZehnSpacing.md),
        verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = attr.key,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.tertiary,
                )
                Text(
                    text = attr.currentValue.displayString(),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
            ) {
                attr.latestAssertionId?.let { aid ->
                    IconButton(
                        onClick = { onRequestRetract(aid, "${attr.key}: ${attr.currentValue.displayString()}") },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.HideSource,
                            contentDescription = "لغو ادعا",
                            tint = semantic.mutedText,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                if (attr.history.size > 1) {
                    Surface(
                        shape = CircleShape,
                        color = colors.primaryContainer,
                    ) {
                        Text(
                            text = "${attr.history.size.toPersianDigits()} تغییر",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = ZehnSpacing.sm, vertical = 2.dp),
                        )
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = "نمایش تاریخچه",
                        tint = colors.onSurfaceVariant,
                    )
                }
            }
        }

        if (attr.latestObservationText != null) {
            Text(
                text = "\u2066Obs #${attr.latestObservationId}\u2069: «${attr.latestObservationText}»",
                style = MaterialTheme.typography.bodySmall,
                color = semantic.mutedText,
            )
        }

        AnimatedVisibility(visible = expanded && attr.history.size > 1) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = ZehnSpacing.xs),
                shape = MaterialTheme.shapes.medium,
                color = colors.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier.padding(ZehnSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs + 2.dp),
                ) {
                    Text(
                        text = "تاریخچهٔ تغییرات",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                    attr.history.forEachIndexed { idx, h ->
                        val isLatest = idx == attr.history.lastIndex
                        val marker = if (isLatest) "●" else "○"
                        Text(
                            text = "$marker ${h.value}  (Obs #${h.observationId} · ${formatCompactTimestamp(h.assertedAt).toPersianDigits()})",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isLatest) semantic.truthAccent else colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileRelationshipRow(
    rel: RelationshipViewDto,
    isOutgoing: Boolean,
    onOpenCounterpart: () -> Unit,
    onOpenTrace: () -> Unit,
    onRequestRetract: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic
    val counterpartName = if (isOutgoing) rel.targetEntityName else rel.sourceEntityName
    val directionLabel = if (isOutgoing) "خروجی · ${rel.relationType}" else "ورودی · ${rel.relationType}"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ZehnSpacing.lg, vertical = ZehnSpacing.md),
        verticalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget)
                    .clickable(onClick = onOpenCounterpart),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = directionLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = semantic.warningAccent,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
                ) {
                    Text(
                        text = counterpartName,
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.primary,
                    )
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "مشاهده موجودیت",
                        tint = colors.primary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
            ) {
                IconButton(
                    onClick = onRequestRetract,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.HideSource,
                        contentDescription = "لغو ادعا",
                        tint = semantic.mutedText,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Surface(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onOpenTrace),
                    shape = CircleShape,
                    color = semantic.truthContainer,
                ) {
                    Text(
                        text = "منبع #${rel.relationshipId}",
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.truthAccent,
                        modifier = Modifier.padding(horizontal = ZehnSpacing.md, vertical = ZehnSpacing.xs + 2.dp),
                    )
                }
            }
        }

        if (rel.observationText.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
            ) {
                Icon(
                    Icons.Rounded.Verified,
                    contentDescription = null,
                    tint = semantic.mutedText,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = "\u2066Obs #${rel.observationId}\u2069: «${rel.observationText}»",
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.mutedText,
                )
            }
        }
    }
}

private fun previewProfile(): Pair<EntityProfileDto, SnapshotResponse> {
    val obs1 = ObservationDto(1, "مهرسان در دانشگاه صنعتی ارومیه درس می‌خواند.", "2026-12-28T10:15:00+00:00")
    val obs2 = ObservationDto(2, "مهرسان امروز روی پروژه ذهن خیلی متمرکز است.", "2026-12-29T13:20:00+00:00")
    val prof = EntityProfileDto(
        entity = EntityDto(1, "مهرسان", "Person"),
        attributes = listOf(
            AttributeProvenanceDto(
                key = "mood",
                currentValue = JsonPrimitive("متمرکز"),
                latestAssertionId = 3,
                latestObservationId = 2,
                latestObservationText = obs2.rawText,
                history = listOf(
                    AttributeHistoryEntryDto(2, 1, obs1.rawText, "خوشحال", "2026-12-28T10:15:00+00:00"),
                    AttributeHistoryEntryDto(3, 2, obs2.rawText, "متمرکز", "2026-12-29T13:20:00+00:00"),
                ),
            ),
        ),
        outgoing = listOf(
            RelationshipViewDto(1, "studies_at", 1, "مهرسان", 2, "دانشگاه صنعتی ارومیه", 1, 1, obs1.rawText),
        ),
        supportingObservationIds = listOf(1, 2),
    )
    val snap = SnapshotResponse(
        timeline = listOf(TimelineEntryDto(obs1), TimelineEntryDto(obs2)),
    )
    return prof to snap
}

@Preview(name = "Entity Profile Dark (fa)", locale = "fa", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun EntityProfileDarkPreview() {
    val (p, s) = previewProfile()
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        ZehnTheme(darkTheme = true) {
            EntityProfileScreen(p, false, s, {}, {}, {})
        }
    }
}

@Preview(name = "Entity Profile Light (fa)", locale = "fa", uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Composable
private fun EntityProfileLightPreview() {
    val (p, s) = previewProfile()
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        ZehnTheme(darkTheme = false) {
            EntityProfileScreen(p, false, s, {}, {}, {})
        }
    }
}
