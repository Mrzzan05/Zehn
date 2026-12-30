package com.zehn.app.ui.screens

import android.content.res.Configuration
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.zehn.app.data.EntityCategory
import com.zehn.app.data.EntityDto
import com.zehn.app.data.EntityProfileDto
import com.zehn.app.data.SearchEntityHitDto
import com.zehn.app.data.SearchObservationHitDto
import com.zehn.app.data.SearchRelationshipHitDto
import com.zehn.app.data.SearchResponse
import com.zehn.app.data.SnapshotResponse
import com.zehn.app.ui.ZehnUiState
import com.zehn.app.ui.components.categoryIcon
import com.zehn.app.ui.components.formatCompactTimestamp
import com.zehn.app.ui.components.semanticCategoryColor
import com.zehn.app.ui.theme.ZehnSpacing
import com.zehn.app.ui.theme.ZehnTheme
import com.zehn.app.ui.theme.toPersianDigits

private enum class SpotlightScope(val label: String) {
    ALL("همه"),
    ENTITIES("موجودیت‌ها"),
    RELATIONSHIPS("روابط"),
    OBSERVATIONS("مشاهدات"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    ui: ZehnUiState,
    onQueryChanged: (String) -> Unit,
    onSelectRecentQuery: (String) -> Unit,
    onClearRecentQueries: () -> Unit,
    onOpenEntity: (Int) -> Unit,
    onOpenTrace: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic
    val res = ui.searchResults
    var scope by remember { mutableStateOf(SpotlightScope.ALL) }

    val topHubs = remember(ui.snapshot.profiles) {
        ui.snapshot.profiles
            .sortedByDescending { it.outgoing.size + it.incoming.size + it.attributes.size }
            .take(8)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        // Spotlight Input Bar
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ZehnSpacing.screenHorizontal, vertical = ZehnSpacing.md)
                .defaultMinSize(minHeight = 52.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = colors.surfaceContainerHigh,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ZehnSpacing.md, vertical = ZehnSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "جستجو",
                    tint = colors.primary,
                    modifier = Modifier.size(22.dp),
                )
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (ui.searchQuery.isEmpty()) {
                        Text(
                            text = "جستجوی زنده در افراد، مکان‌ها، روابط و مشاهدات…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = semantic.mutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = ui.searchQuery,
                        onValueChange = onQueryChanged,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                        cursorBrush = SolidColor(colors.primary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (ui.isSearching) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = colors.primary,
                    )
                } else if (ui.searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = { onQueryChanged("") },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "پاک کردن",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        if (ui.searchQuery.isBlank()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    horizontal = ZehnSpacing.screenHorizontal,
                    vertical = ZehnSpacing.sm,
                ),
                verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xl),
            ) {
                if (ui.recentSearches.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(ZehnSpacing.sm)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "جستجوهای اخیر",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.onBackground,
                                )
                                Text(
                                    text = "پاک کردن",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.primary,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable(onClick = onClearRecentQueries)
                                        .padding(horizontal = ZehnSpacing.sm, vertical = ZehnSpacing.xs),
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                                verticalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                            ) {
                                ui.recentSearches.forEach { q ->
                                    Surface(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable { onSelectRecentQuery(q) },
                                        shape = CircleShape,
                                        color = colors.surfaceContainer,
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
                                                Icons.Rounded.History,
                                                contentDescription = null,
                                                tint = semantic.mutedText,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Text(
                                                text = q,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = colors.onSurface,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (topHubs.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(ZehnSpacing.sm)) {
                            Text(
                                text = "موجودیت‌های پُرارتباط",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onBackground,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                                verticalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
                            ) {
                                topHubs.forEach { prof ->
                                    val cat = EntityCategory.fromEntityType(prof.entity.entityType)
                                    val accent = semanticCategoryColor(cat)
                                    Surface(
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 40.dp)
                                            .clip(MaterialTheme.shapes.medium)
                                            .clickable { onOpenEntity(prof.entity.id) },
                                        shape = MaterialTheme.shapes.medium,
                                        color = colors.surfaceContainerLow,
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(
                                                horizontal = ZehnSpacing.md,
                                                vertical = ZehnSpacing.sm,
                                            ),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.xs + 2.dp),
                                        ) {
                                            Icon(
                                                imageVector = categoryIcon(cat),
                                                contentDescription = null,
                                                tint = accent,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = prof.entity.name,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = colors.onSurface,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = colors.surfaceContainerLow,
                    ) {
                        Column(
                            modifier = Modifier.padding(ZehnSpacing.lg),
                            verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
                        ) {
                            Text(
                                text = "جستجوی دوزبانهٔ Spotlight",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onSurface,
                            )
                            Text(
                                text = "نام موجودیت‌ها، ویژگی‌ها، روابط و متن مشاهدات را به فارسی و انگلیسی جستجو می‌کند و حروف ی/ي، ک/ك و نیم‌فاصله را خودکار یکسان‌سازی می‌کند.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            return
        }

        // Scope filter chips when searching
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = ZehnSpacing.screenHorizontal),
            horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
        ) {
            SpotlightScope.entries.forEach { s ->
                val count = when (s) {
                    SpotlightScope.ALL -> res.entities.size + res.relationships.size + res.observations.size
                    SpotlightScope.ENTITIES -> res.entities.size
                    SpotlightScope.RELATIONSHIPS -> res.relationships.size
                    SpotlightScope.OBSERVATIONS -> res.observations.size
                }
                FilterChip(
                    selected = scope == s,
                    onClick = { scope = s },
                    label = { Text("${s.label} (${count.toPersianDigits()})") },
                )
            }
        }

        val showEnt = (scope == SpotlightScope.ALL || scope == SpotlightScope.ENTITIES) && res.entities.isNotEmpty()
        val showRel = (scope == SpotlightScope.ALL || scope == SpotlightScope.RELATIONSHIPS) && res.relationships.isNotEmpty()
        val showObs = (scope == SpotlightScope.ALL || scope == SpotlightScope.OBSERVATIONS) && res.observations.isNotEmpty()
        val total = res.entities.size + res.relationships.size + res.observations.size

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                horizontal = ZehnSpacing.screenHorizontal,
                vertical = ZehnSpacing.md,
            ),
            verticalArrangement = Arrangement.spacedBy(ZehnSpacing.lg),
        ) {
            if (total == 0 && !ui.isSearching) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = colors.surfaceContainerLow,
                    ) {
                        Text(
                            text = "نتیجه‌ای برای «${ui.searchQuery}» یافت نشد.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(ZehnSpacing.xl),
                        )
                    }
                }
            }

            if (showEnt) {
                item {
                    SpotlightGroup(title = "موجودیت‌ها", count = res.entities.size) {
                        res.entities.forEachIndexed { idx, hit ->
                            EntitySearchRow(hit = hit, onClick = { onOpenEntity(hit.id) })
                            if (idx < res.entities.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = ZehnSpacing.lg),
                                    color = colors.outlineVariant.copy(alpha = 0.65f),
                                )
                            }
                        }
                    }
                }
            }

            if (showRel) {
                item {
                    SpotlightGroup(title = "روابط", count = res.relationships.size) {
                        res.relationships.forEachIndexed { idx, hit ->
                            RelationshipSearchRow(hit = hit, onClick = { onOpenTrace(hit.relationshipId) })
                            if (idx < res.relationships.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = ZehnSpacing.lg),
                                    color = colors.outlineVariant.copy(alpha = 0.65f),
                                )
                            }
                        }
                    }
                }
            }

            if (showObs) {
                item {
                    SpotlightGroup(title = "مشاهدات", count = res.observations.size) {
                        res.observations.forEachIndexed { idx, hit ->
                            ObservationSearchRow(hit = hit)
                            if (idx < res.observations.lastIndex) {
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
private fun SpotlightGroup(
    title: String,
    count: Int,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(ZehnSpacing.sm)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = count.toPersianDigits(),
                style = MaterialTheme.typography.bodySmall,
                color = ZehnTheme.semantic.mutedText,
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun EntitySearchRow(hit: SearchEntityHitDto, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic
    val cat = EntityCategory.fromEntityType(hit.entityType)
    val accent = semanticCategoryColor(cat)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget)
            .clickable(onClick = onClick)
            .padding(horizontal = ZehnSpacing.lg, vertical = ZehnSpacing.md),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = hit.name,
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
            )
            Text(
                text = "تطابق در: ${hit.matchedIn.joinToString("، ")}",
                style = MaterialTheme.typography.bodySmall,
                color = semantic.mutedText,
            )
        }
        Surface(
            shape = CircleShape,
            color = accent.copy(alpha = 0.16f),
        ) {
            Text(
                text = hit.entityType,
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                modifier = Modifier.padding(horizontal = ZehnSpacing.md, vertical = ZehnSpacing.xs),
            )
        }
    }
}

@Composable
private fun RelationshipSearchRow(hit: SearchRelationshipHitDto, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget)
            .clickable(onClick = onClick)
            .padding(horizontal = ZehnSpacing.lg, vertical = ZehnSpacing.md),
        verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
    ) {
        Text(
            text = "\u2068${hit.sourceEntityName}\u2069 ← \u2066${hit.relationType}\u2069 ← \u2068${hit.targetEntityName}\u2069",
            style = MaterialTheme.typography.titleSmall,
            color = semantic.truthAccent,
        )
        Text(
            text = "Obs #${hit.observationId}: «${hit.observationText}»",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ObservationSearchRow(hit: SearchObservationHitDto) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic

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
                text = "Obs #${hit.id}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.primary,
            )
            Text(
                text = formatCompactTimestamp(hit.createdAt).toPersianDigits(),
                style = MaterialTheme.typography.labelSmall,
                color = semantic.mutedText,
            )
        }
        Text(
            text = "«${hit.rawText}»",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface,
        )
    }
}

@Preview(name = "Spotlight Search Dark (fa)", locale = "fa", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun SearchScreenDarkPreview() {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        ZehnTheme(darkTheme = true) {
            SearchScreen(
                ui = ZehnUiState(
                    searchQuery = "خواب",
                    recentSearches = listOf("متین", "دانشگاه", "خواب"),
                    snapshot = SnapshotResponse(
                        profiles = listOf(EntityProfileDto(EntityDto(1, "مهرسان", "Person"))),
                    ),
                    searchResults = SearchResponse(
                        query = "خواب",
                        entities = listOf(SearchEntityHitDto(1, "من", "Person", matchedIn = listOf("attribute:بخوابم"))),
                        relationships = listOf(
                            SearchRelationshipHitDto(1, 1, "من", "قصد_دارم", 2, "برنامه‌های_فردا", 1, 16, "ساعت ۱۲:۳۰ بخوابم"),
                        ),
                        observations = listOf(
                            SearchObservationHitDto(16, "امروز ۱۰ ساعت درس خوندم و ساعت ۱۲:۳۰ می‌خوابم.", "2026-12-30T00:11:00+00:00"),
                        ),
                    ),
                ),
                onQueryChanged = {},
                onSelectRecentQuery = {},
                onClearRecentQueries = {},
                onOpenEntity = {},
                onOpenTrace = {},
            )
        }
    }
}
