package com.zehn.app.ui.screens

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.zehn.app.data.EntityCategory
import com.zehn.app.data.EntityDto
import com.zehn.app.data.EntityProfileDto
import com.zehn.app.data.GraphEdgeDto
import com.zehn.app.data.GraphNodeDto
import com.zehn.app.data.GraphProjectionDto
import com.zehn.app.data.SnapshotCounts
import com.zehn.app.data.SnapshotResponse
import com.zehn.app.data.displayString
import com.zehn.app.ui.RealitySubTab
import com.zehn.app.ui.ZehnUiState
import com.zehn.app.ui.components.categoryIcon
import com.zehn.app.ui.components.persianCategoryLabel
import com.zehn.app.ui.components.semanticCategoryColor
import com.zehn.app.ui.graph.ForceDirectedLayout
import com.zehn.app.ui.graph.Vec2
import com.zehn.app.ui.theme.ZehnSpacing
import com.zehn.app.ui.theme.ZehnTheme
import com.zehn.app.ui.theme.toPersianDigits
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

@Composable
fun RealityScreen(
    ui: ZehnUiState,
    onSubTabSelected: (RealitySubTab) -> Unit,
    onCategorySelected: (EntityCategory?) -> Unit,
    onOpenEntity: (Int) -> Unit,
    onOpenTrace: (Int) -> Unit,
    onOpenFragmentationTab: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ZehnSpacing.screenHorizontal, vertical = ZehnSpacing.md),
            horizontalArrangement = Arrangement.Center,
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = ui.realitySubTab == RealitySubTab.GRAPH,
                    onClick = { onSubTabSelected(RealitySubTab.GRAPH) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    icon = {
                        Icon(
                            Icons.Rounded.AccountTree,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                ) {
                    Text("نقشهٔ ذهن (${ui.snapshot.counts.relationships.toPersianDigits()})")
                }
                SegmentedButton(
                    selected = ui.realitySubTab == RealitySubTab.DIRECTORY,
                    onClick = { onSubTabSelected(RealitySubTab.DIRECTORY) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    icon = {
                        Icon(
                            Icons.AutoMirrored.Rounded.List,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                ) {
                    Text("موجودیت‌ها (${ui.snapshot.counts.entities.toPersianDigits()})")
                }
            }
        }

        AnimatedContent(
            targetState = ui.realitySubTab,
            label = "reality_subtab",
            modifier = Modifier.weight(1f),
        ) { subTab ->
            when (subTab) {
                RealitySubTab.DIRECTORY -> EntityDirectoryView(
                    ui = ui,
                    onCategorySelected = onCategorySelected,
                    onOpenEntity = onOpenEntity,
                    onOpenFragmentationTab = onOpenFragmentationTab,
                )

                RealitySubTab.GRAPH -> ForceDirectedMindGraphView(
                    graph = ui.snapshot.graph,
                    selectedCategory = ui.selectedCategory,
                    onCategorySelected = onCategorySelected,
                    onOpenEntity = onOpenEntity,
                    onOpenTrace = onOpenTrace,
                )
            }
        }
    }
}

@Composable
private fun EntityDirectoryView(
    ui: ZehnUiState,
    onCategorySelected: (EntityCategory?) -> Unit,
    onOpenEntity: (Int) -> Unit,
    onOpenFragmentationTab: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic

    val filtered = remember(ui.snapshot.profiles, ui.selectedCategory) {
        val base = if (ui.selectedCategory == null) {
            ui.snapshot.profiles
        } else {
            ui.snapshot.profiles.filter {
                EntityCategory.fromEntityType(it.entity.entityType) == ui.selectedCategory
            }
        }
        base.sortedByDescending { it.outgoing.size + it.incoming.size + it.attributes.size }
    }

    val fragmentedIds = remember(ui.snapshot.fragmentation) {
        ui.snapshot.fragmentation.flatMap { it.entityIds }.toSet()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = ZehnSpacing.screenHorizontal),
            horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
        ) {
            FilterChip(
                selected = ui.selectedCategory == null,
                onClick = { onCategorySelected(null) },
                label = { Text("همه (${ui.snapshot.profiles.size.toPersianDigits()})") },
            )
            EntityCategory.entries.forEach { cat ->
                val count = ui.snapshot.profiles.count {
                    EntityCategory.fromEntityType(it.entity.entityType) == cat
                }
                if (count > 0 || ui.selectedCategory == cat) {
                    FilterChip(
                        selected = ui.selectedCategory == cat,
                        onClick = { onCategorySelected(cat) },
                        label = { Text("${persianCategoryLabel(cat)} (${count.toPersianDigits()})") },
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                horizontal = ZehnSpacing.screenHorizontal,
                vertical = ZehnSpacing.md,
            ),
            verticalArrangement = Arrangement.spacedBy(ZehnSpacing.md),
        ) {
            if (ui.snapshot.fragmentation.isNotEmpty()) {
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget)
                            .clip(MaterialTheme.shapes.medium)
                            .clickable(onClick = onOpenFragmentationTab),
                        shape = MaterialTheme.shapes.medium,
                        color = semantic.warningContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(ZehnSpacing.md),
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
                                text = "${ui.snapshot.fragmentation.size.toPersianDigits()} خوشهٔ تکه‌تکه‌شدن شناسایی شد (تشخیصی · لمس برای بررسی)",
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.warningAccent,
                                modifier = Modifier.weight(1f),
                            )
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
                    if (filtered.isEmpty()) {
                        Text(
                            text = "هنوز موجودیتی در این دسته ثبت نشده است.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(ZehnSpacing.xl),
                        )
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            filtered.forEachIndexed { idx, profile ->
                                EntityDirectoryRow(
                                    profile = profile,
                                    hasFragmentationWarning = profile.entity.id in fragmentedIds,
                                    onClick = { onOpenEntity(profile.entity.id) },
                                )
                                if (idx < filtered.lastIndex) {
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
}

@Composable
private fun EntityDirectoryRow(
    profile: EntityProfileDto,
    hasFragmentationWarning: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic
    val category = EntityCategory.fromEntityType(profile.entity.entityType)
    val accent = semanticCategoryColor(category)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget)
            .clickable(onClick = onClick)
            .padding(horizontal = ZehnSpacing.lg, vertical = ZehnSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.md),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = categoryIcon(category),
                contentDescription = profile.entity.entityType,
                tint = accent,
                modifier = Modifier.size(21.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
            ) {
                Text(
                    text = profile.entity.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Surface(
                    shape = CircleShape,
                    color = accent.copy(alpha = 0.15f),
                ) {
                    Text(
                        text = profile.entity.entityType,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        modifier = Modifier.padding(horizontal = ZehnSpacing.sm, vertical = 2.dp),
                    )
                }
                if (hasFragmentationWarning) {
                    Surface(
                        shape = CircleShape,
                        color = semantic.warningContainer,
                    ) {
                        Text(
                            text = "مشابه؟",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.warningAccent,
                            modifier = Modifier.padding(horizontal = ZehnSpacing.sm, vertical = 2.dp),
                        )
                    }
                }
            }

            val factsPreview = profile.attributes.take(2)
                .joinToString(" · ") { "${it.key}: ${it.currentValue.displayString()}" }
            if (factsPreview.isNotEmpty()) {
                Text(
                    text = factsPreview,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Text(
                text = "#${profile.entity.id} · ${profile.attributes.size.toPersianDigits()} حقیقت · ${(profile.outgoing.size + profile.incoming.size).toPersianDigits()} پیوند · ${profile.supportingObservationIds.size.toPersianDigits()} منبع",
                style = MaterialTheme.typography.labelSmall,
                color = semantic.mutedText,
            )
        }
    }
}

@Composable
private fun ForceDirectedMindGraphView(
    graph: GraphProjectionDto,
    selectedCategory: EntityCategory?,
    onCategorySelected: (EntityCategory?) -> Unit,
    onOpenEntity: (Int) -> Unit,
    onOpenTrace: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic
    val haptic = LocalHapticFeedback.current

    if (graph.nodes.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(ZehnSpacing.xl),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = colors.surfaceContainerLow,
            ) {
                Text(
                    text = "نقشهٔ ذهن هنوز خالی است — اولین مشاهدهٔ صوتی یا متنی را ثبت کنید.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(ZehnSpacing.xl),
                )
            }
        }
        return
    }

    var hideOrphans by remember { mutableStateOf(false) }

    val visibleNodes = remember(graph.nodes, selectedCategory, hideOrphans) {
        graph.nodes.filter { node ->
            val catMatch = selectedCategory == null ||
                EntityCategory.fromEntityType(node.entityType) == selectedCategory
            val degreeMatch = !hideOrphans || (node.inDegree + node.outDegree) > 0
            catMatch && degreeMatch
        }
    }
    val visibleNodeIds = remember(visibleNodes) { visibleNodes.map { it.id }.toSet() }
    val visibleEdges = remember(graph.edges, visibleNodeIds) {
        graph.edges.filter { it.sourceId in visibleNodeIds && it.targetId in visibleNodeIds }
    }
    val nodeById = remember(visibleNodes) { visibleNodes.associateBy { it.id } }

    // Pure-JVM Force-Directed layout in 1000x1000 world coordinates
    val baseLayout = remember(visibleNodes, visibleEdges) {
        ForceDirectedLayout.compute(visibleNodes, visibleEdges, 1000f, 1000f, iterations = 115)
    }

    // User-dragged node positions in world space
    val userPositions = remember { mutableStateMapOf<Int, Vec2>() }
    LaunchedEffect(baseLayout) {
        // Keep layout fresh when graph membership changes
        userPositions.clear()
    }

    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var selectedNodeId by remember { mutableStateOf<Int?>(null) }

    // Compute auto-fit camera scale/pan whenever canvas size or graph layout changes
    fun computeFitCamera(): Pair<Float, Offset> {
        if (canvasSize.width == 0 || canvasSize.height == 0 || baseLayout.isEmpty()) {
            return 1f to Offset.Zero
        }
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        baseLayout.values.forEach { v ->
            if (v.x < minX) minX = v.x
            if (v.x > maxX) maxX = v.x
            if (v.y < minY) minY = v.y
            if (v.y > maxY) maxY = v.y
        }
        val spanX = (maxX - minX + 180f).coerceAtLeast(240f)
        val spanY = (maxY - minY + 180f).coerceAtLeast(240f)
        val fitScale = min(canvasSize.width / spanX, canvasSize.height / spanY).coerceIn(0.45f, 1.85f)
        val worldCenterX = (minX + maxX) / 2f
        val worldCenterY = (minY + maxY) / 2f
        val fitPan = Offset(
            x = canvasSize.width / 2f - worldCenterX * fitScale,
            y = canvasSize.height / 2f - worldCenterY * fitScale,
        )
        return fitScale to fitPan
    }

    LaunchedEffect(canvasSize, baseLayout) {
        val (fitS, fitP) = computeFitCamera()
        scale = fitS
        pan = fitP
    }

    // Build 1-hop adjacency set for focus dimming
    val focusedNeighbors = remember(selectedNodeId, visibleEdges) {
        val sel = selectedNodeId ?: return@remember emptySet<Int>()
        buildSet {
            add(sel)
            visibleEdges.forEach { e ->
                if (e.sourceId == sel) add(e.targetId)
                if (e.targetId == sel) add(e.sourceId)
            }
        }
    }

    // Palette tokens resolved once from MaterialTheme / ZehnTheme (ZERO hardcoded hex!)
    val canvasBg = colors.surfaceContainerLowest
    val nodeFill = colors.surfaceContainer
    val edgeMuted = colors.outline
    val edgeFocused = colors.primary
    val textPrimaryArgb = colors.onSurface.toArgb()
    val textSubArgb = colors.onSurfaceVariant.toArgb()
    val edgePillBg = colors.surfaceContainerHigh
    val edgeLabelArgb = semantic.warningAccent.toArgb()

    val categoryColorMap = mapOf(
        EntityCategory.PEOPLE to semantic.categoryPeople,
        EntityCategory.PLACES_ORGS to semantic.categoryPlaces,
        EntityCategory.PROJECTS_TOPICS to semantic.categoryProjects,
        EntityCategory.EVENTS to semantic.categoryEvents,
        EntityCategory.OTHER to semantic.categoryOther,
    )

    Column(modifier = Modifier.fillMaxSize()) {
        // Filter strip above graph canvas
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = ZehnSpacing.screenHorizontal),
            horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
        ) {
            FilterChip(
                selected = selectedCategory == null,
                onClick = { onCategorySelected(null) },
                label = { Text("همه (${graph.nodes.size.toPersianDigits()})") },
            )
            FilterChip(
                selected = hideOrphans,
                onClick = { hideOrphans = !hideOrphans },
                label = { Text("فقط متصل‌ها") },
            )
            EntityCategory.entries.forEach { cat ->
                val count = graph.nodes.count { EntityCategory.fromEntityType(it.entityType) == cat }
                if (count > 0 || selectedCategory == cat) {
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { onCategorySelected(if (selectedCategory == cat) null else cat) },
                        label = { Text("${persianCategoryLabel(cat)} (${count.toPersianDigits()})") },
                    )
                }
            }
        }

        Spacer(Modifier.height(ZehnSpacing.sm))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = ZehnSpacing.screenHorizontal)
                .clip(MaterialTheme.shapes.extraLarge)
                .background(canvasBg)
                .onSizeChanged { canvasSize = it },
        ) {
            val labelPaint = remember(textPrimaryArgb) {
                android.graphics.Paint().apply {
                    isAntiAlias = true
                    textAlign = android.graphics.Paint.Align.CENTER
                    color = textPrimaryArgb
                    textSize = 28f
                    isFakeBoldText = true
                }
            }
            val subPaint = remember(textSubArgb) {
                android.graphics.Paint().apply {
                    isAntiAlias = true
                    textAlign = android.graphics.Paint.Align.CENTER
                    color = textSubArgb
                    textSize = 21f
                }
            }
            val edgeTextPaint = remember(edgeLabelArgb) {
                android.graphics.Paint().apply {
                    isAntiAlias = true
                    textAlign = android.graphics.Paint.Align.CENTER
                    color = edgeLabelArgb
                    textSize = 22f
                }
            }

            fun worldToScreen(v: Vec2): Offset = Offset(v.x * scale + pan.x, v.y * scale + pan.y)
            fun nodeWorldPos(id: Int): Vec2? = userPositions[id] ?: baseLayout[id]

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(visibleNodes, visibleEdges, baseLayout) {
                        awaitEachGesture {
                            val firstDown = awaitFirstDown(requireUnconsumed = false)
                            val downPos = firstDown.position
                            var totalDrag = 0f
                            var draggedNodeId: Int? = null

                            // Hit-test if finger landed on a node for direct drag
                            for (node in visibleNodes) {
                                val w = nodeWorldPos(node.id) ?: continue
                                val sp = worldToScreen(w)
                                val r = (ForceDirectedLayout.nodeRadius(node) * scale).coerceAtLeast(32f)
                                if (hypot(downPos.x - sp.x, downPos.y - sp.y) <= r + 10f) {
                                    draggedNodeId = node.id
                                    break
                                }
                            }

                            var prevSinglePos = downPos
                            while (true) {
                                val event = awaitPointerEvent()
                                val activePointers = event.changes.filter { it.pressed }
                                if (activePointers.isEmpty()) break

                                if (activePointers.size >= 2) {
                                    // Two-finger pinch-zoom + pan around centroid
                                    draggedNodeId = null
                                    val zoomChange = event.calculateZoom()
                                    val panChange = event.calculatePan()
                                    val centroid = event.calculateCentroid(useCurrent = true)
                                    val oldScale = scale
                                    val newScale = (oldScale * zoomChange).coerceIn(0.35f, 3.2f)
                                    val ratio = newScale / oldScale
                                    pan = Offset(
                                        x = centroid.x - (centroid.x - pan.x) * ratio + panChange.x,
                                        y = centroid.y - (centroid.y - pan.y) * ratio + panChange.y,
                                    )
                                    scale = newScale
                                    totalDrag += 25f
                                    event.changes.forEach { it.consume() }
                                } else {
                                    val cur = activePointers.first().position
                                    val delta = cur - prevSinglePos
                                    prevSinglePos = cur
                                    totalDrag += hypot(delta.x, delta.y)

                                    if (totalDrag > viewConfiguration.touchSlop) {
                                        val dId = draggedNodeId
                                        if (dId != null) {
                                            val oldW = nodeWorldPos(dId)
                                            if (oldW != null) {
                                                userPositions[dId] = Vec2(
                                                    oldW.x + delta.x / scale,
                                                    oldW.y + delta.y / scale,
                                                )
                                            }
                                        } else {
                                            pan += delta
                                        }
                                        activePointers.first().consume()
                                    }
                                }
                            }

                            // Short tap -> Focus node / open Profile / inspect edge Provenance
                            if (totalDrag <= viewConfiguration.touchSlop) {
                                val hitNode = visibleNodes.firstOrNull { node ->
                                    val w = nodeWorldPos(node.id) ?: return@firstOrNull false
                                    val sp = worldToScreen(w)
                                    val r = (ForceDirectedLayout.nodeRadius(node) * scale).coerceAtLeast(36f)
                                    hypot(downPos.x - sp.x, downPos.y - sp.y) <= r + 10f
                                }
                                if (hitNode != null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (selectedNodeId == hitNode.id) {
                                        onOpenEntity(hitNode.id)
                                    } else {
                                        selectedNodeId = hitNode.id
                                    }
                                } else {
                                    val hitEdge = visibleEdges.firstOrNull { edge ->
                                        val a = nodeWorldPos(edge.sourceId)?.let { worldToScreen(it) }
                                            ?: return@firstOrNull false
                                        val b = nodeWorldPos(edge.targetId)?.let { worldToScreen(it) }
                                            ?: return@firstOrNull false
                                        distanceToSegment(downPos, a, b) <= 30f
                                    }
                                    if (hitEdge != null) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onOpenTrace(hitEdge.relationshipId)
                                    } else {
                                        selectedNodeId = null
                                    }
                                }
                            }
                        }
                    },
            ) {
                val hasFocus = selectedNodeId != null

                // 1. Draw Edges (with focus dimming + zoom-adaptive LOD predicate pills)
                visibleEdges.forEach { edge ->
                    val srcW = nodeWorldPos(edge.sourceId) ?: return@forEach
                    val tgtW = nodeWorldPos(edge.targetId) ?: return@forEach
                    val srcNode = nodeById[edge.sourceId] ?: return@forEach
                    val tgtNode = nodeById[edge.targetId] ?: return@forEach

                    val start = worldToScreen(srcW)
                    val end = worldToScreen(tgtW)
                    val dx = end.x - start.x
                    val dy = end.y - start.y
                    val len = hypot(dx, dy).coerceAtLeast(1f)
                    val ux = dx / len
                    val uy = dy / len

                    val rStart = (ForceDirectedLayout.nodeRadius(srcNode) * scale).coerceIn(14f, 56f)
                    val rEnd = (ForceDirectedLayout.nodeRadius(tgtNode) * scale).coerceIn(14f, 56f)
                    val p1 = Offset(start.x + ux * rStart, start.y + uy * rStart)
                    val p2 = Offset(end.x - ux * (rEnd + 5f), end.y - uy * (rEnd + 5f))

                    val isEdgeFocused = hasFocus &&
                        (edge.sourceId == selectedNodeId || edge.targetId == selectedNodeId)
                    val edgeAlpha = when {
                        isEdgeFocused -> 0.95f
                        hasFocus -> 0.12f
                        else -> 0.42f
                    }
                    val lineColor = if (isEdgeFocused) edgeFocused.copy(alpha = edgeAlpha) else edgeMuted.copy(alpha = edgeAlpha)

                    drawLine(
                        color = lineColor,
                        start = p1,
                        end = p2,
                        strokeWidth = if (isEdgeFocused) (3.4f * scale).coerceIn(2.2f, 5.5f) else (2f * scale).coerceIn(1.2f, 3.4f),
                    )

                    // Crisp directional arrowhead
                    val angle = atan2(dy, dx)
                    val arrowLen = (12f * scale).coerceIn(8f, 18f)
                    val arrowPath = Path().apply {
                        moveTo(p2.x, p2.y)
                        lineTo(
                            p2.x - arrowLen * cos(angle - 0.42f).toFloat(),
                            p2.y - arrowLen * sin(angle - 0.42f).toFloat(),
                        )
                        lineTo(
                            p2.x - arrowLen * cos(angle + 0.42f).toFloat(),
                            p2.y - arrowLen * sin(angle + 0.42f).toFloat(),
                        )
                        close()
                    }
                    drawPath(arrowPath, color = lineColor)

                    // Zoom-adaptive LOD edge labels: always show for focused edges, or when zoomed in
                    val showEdgeLabel = isEdgeFocused || (!hasFocus && scale >= 1.12f)
                    if (showEdgeLabel) {
                        val midX = (p1.x + p2.x) / 2f
                        val midY = (p1.y + p2.y) / 2f
                        val label = edge.relationType.take(20)
                        edgeTextPaint.alpha = if (isEdgeFocused) 255 else 210
                        val textW = edgeTextPaint.measureText(label)
                        val padX = 10f
                        drawRoundRect(
                            color = edgePillBg.copy(alpha = 0.90f),
                            topLeft = Offset(midX - textW / 2f - padX, midY - 22f),
                            size = androidx.compose.ui.geometry.Size(textW + padX * 2f, 30f),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(14f, 14f),
                        )
                        drawContext.canvas.nativeCanvas.drawText(label, midX, midY - 1f, edgeTextPaint)
                    }
                }

                // 2. Draw Nodes (hub-weighted radius, subtle ambient glow, focus dimming)
                visibleNodes.forEach { node ->
                    val w = nodeWorldPos(node.id) ?: return@forEach
                    val pos = worldToScreen(w)
                    val category = EntityCategory.fromEntityType(node.entityType)
                    val accent = categoryColorMap[category] ?: colors.primary
                    val isSelected = selectedNodeId == node.id
                    val isNeighbor = !hasFocus || node.id in focusedNeighbors
                    val nodeAlpha = if (isNeighbor) 1.0f else 0.16f
                    val radius = (ForceDirectedLayout.nodeRadius(node) * scale).coerceIn(14f, 56f)

                    if (isSelected) {
                        drawCircle(
                            color = accent.copy(alpha = 0.28f),
                            radius = radius + 14f,
                            center = pos,
                        )
                    } else if (isNeighbor && (node.inDegree + node.outDegree) >= 3) {
                        // Subtle hub halo for central nodes in the mind graph
                        drawCircle(
                            color = accent.copy(alpha = 0.12f),
                            radius = radius + 7f,
                            center = pos,
                        )
                    }

                    drawCircle(
                        color = nodeFill.copy(alpha = nodeAlpha),
                        radius = radius,
                        center = pos,
                    )
                    drawCircle(
                        color = accent.copy(alpha = nodeAlpha),
                        radius = radius,
                        center = pos,
                        style = Stroke(width = if (isSelected) 4.5f else 2.6f),
                    )

                    // Node degree dot badge for hubs when zoomed comfortably
                    val totalDeg = node.inDegree + node.outDegree
                    if (totalDeg > 0 && radius >= 18f) {
                        val badgeCenter = Offset(pos.x + radius * 0.72f, pos.y - radius * 0.72f)
                        drawCircle(
                            color = accent.copy(alpha = nodeAlpha),
                            radius = (9f * scale).coerceIn(6f, 11f),
                            center = badgeCenter,
                        )
                    }

                    // Draw node name cleanly BELOW the node so labels stay legible & unobstructed
                    val showLabel = isNeighbor || scale >= 1.05f
                    if (showLabel) {
                        labelPaint.alpha = (255 * nodeAlpha).toInt()
                        labelPaint.textSize = (26f * scale.coerceIn(0.8f, 1.15f))
                        drawContext.canvas.nativeCanvas.drawText(
                            node.name.take(18),
                            pos.x,
                            pos.y + radius + 28f,
                            labelPaint,
                        )
                        if (isSelected || scale >= 1.15f) {
                            subPaint.alpha = (220 * nodeAlpha).toInt()
                            drawContext.canvas.nativeCanvas.drawText(
                                "${node.entityType} · #${node.id}",
                                pos.x,
                                pos.y + radius + 52f,
                                subPaint,
                            )
                        }
                    }
                }
            }

            // Floating top-end camera controls (Fit & Reset Layout)
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(ZehnSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
            ) {
                if (userPositions.isNotEmpty()) {
                    Surface(
                        shape = CircleShape,
                        color = colors.surfaceContainerHigh.copy(alpha = 0.92f),
                    ) {
                        IconButton(
                            onClick = {
                                userPositions.clear()
                                val (fitS, fitP) = computeFitCamera()
                                scale = fitS
                                pan = fitP
                            },
                            modifier = Modifier.size(ZehnSpacing.minTouchTarget),
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = "چیدمان مجدد گراف",
                                tint = colors.onSurface,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = colors.surfaceContainerHigh.copy(alpha = 0.92f),
                ) {
                    IconButton(
                        onClick = {
                            val (fitS, fitP) = computeFitCamera()
                            scale = fitS
                            pan = fitP
                        },
                        modifier = Modifier.size(ZehnSpacing.minTouchTarget),
                    ) {
                        Icon(
                            Icons.Rounded.CenterFocusStrong,
                            contentDescription = "تنظیم خودکار نما",
                            tint = colors.onSurface,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            // Floating bottom Focus Preview Card (animated) or concise gesture hint
            val selectedNode = selectedNodeId?.let { nodeById[it] }
            androidx.compose.animation.AnimatedVisibility(
                visible = selectedNode != null,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(ZehnSpacing.md),
            ) {
                selectedNode?.let { node ->
                    val accent = semanticCategoryColor(EntityCategory.fromEntityType(node.entityType))
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget)
                            .clip(MaterialTheme.shapes.large)
                            .clickable { onOpenEntity(node.id) },
                        shape = MaterialTheme.shapes.large,
                        color = colors.surfaceContainerHigh.copy(alpha = 0.96f),
                    ) {
                        Row(
                            modifier = Modifier.padding(ZehnSpacing.md),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "${node.name} (${node.entityType})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "ورودی ${node.inDegree.toPersianDigits()} · خروجی ${node.outDegree.toPersianDigits()} · لمس برای پروفایل کامل",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(ZehnSpacing.sm))
                            Surface(
                                shape = CircleShape,
                                color = accent.copy(alpha = 0.18f),
                            ) {
                                Row(
                                    modifier = Modifier.padding(
                                        horizontal = ZehnSpacing.md,
                                        vertical = ZehnSpacing.xs + 2.dp,
                                    ),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
                                ) {
                                    Text(
                                        text = "پروفایل",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = accent,
                                    )
                                    Icon(
                                        Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (selectedNode == null) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(ZehnSpacing.md),
                    shape = CircleShape,
                    color = colors.surfaceContainer.copy(alpha = 0.85f),
                ) {
                    Text(
                        text = "کشیدن گره · زوم دو انگشتی · لمس گره برای تمرکز · لمس یال برای منبع",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.mutedText,
                        modifier = Modifier.padding(horizontal = ZehnSpacing.md, vertical = ZehnSpacing.xs + 2.dp),
                    )
                }
            }
        }

        // Compact tappable edge provenance strip for focused node (or all edges)
        val stripEdges = remember(visibleEdges, selectedNodeId) {
            if (selectedNodeId == null) visibleEdges.take(12)
            else visibleEdges.filter { it.sourceId == selectedNodeId || it.targetId == selectedNodeId }
        }
        if (stripEdges.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = ZehnSpacing.screenHorizontal, vertical = ZehnSpacing.sm),
                horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
            ) {
                stripEdges.forEach { edge: GraphEdgeDto ->
                    val src = nodeById[edge.sourceId]?.name ?: "#${edge.sourceId}"
                    val tgt = nodeById[edge.targetId]?.name ?: "#${edge.targetId}"
                    Surface(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onOpenTrace(edge.relationshipId) },
                        shape = CircleShape,
                        color = colors.secondaryContainer,
                    ) {
                        Text(
                            text = "\u2068$src\u2069 ← \u2066${edge.relationType}\u2069 ← \u2068$tgt\u2069",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSecondaryContainer,
                            modifier = Modifier.padding(
                                horizontal = ZehnSpacing.md,
                                vertical = ZehnSpacing.xs + 2.dp,
                            ),
                        )
                    }
                }
            }
        } else {
            Spacer(Modifier.height(ZehnSpacing.sm))
        }
    }
}

private fun distanceToSegment(p: Offset, a: Offset, b: Offset): Float {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val lenSq = dx * dx + dy * dy
    if (lenSq == 0f) return hypot(p.x - a.x, p.y - a.y)
    val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
    val projX = a.x + t * dx
    val projY = a.y + t * dy
    return hypot(p.x - projX, p.y - projY)
}

private fun previewRealityUiState(subTab: RealitySubTab): ZehnUiState {
    val nodes = listOf(
        GraphNodeDto(1, "مهرسان", "Person", inDegree = 1, outDegree = 3),
        GraphNodeDto(2, "دانشگاه صنعتی ارومیه", "University", inDegree = 1, outDegree = 0),
        GraphNodeDto(3, "متین", "Person", inDegree = 1, outDegree = 1),
        GraphNodeDto(4, "دانشگاه صنعتی شریف", "University", inDegree = 1, outDegree = 0),
        GraphNodeDto(5, "پروژه ذهن", "Project", inDegree = 1, outDegree = 0),
    )
    val edges = listOf(
        GraphEdgeDto(1, 1, 2, "studies_at", 1, 1),
        GraphEdgeDto(2, 1, 3, "friends_with", 2, 2),
        GraphEdgeDto(3, 3, 4, "studies_at", 3, 3),
        GraphEdgeDto(4, 1, 5, "builds", 4, 4),
    )
    val profiles = nodes.map { n ->
        EntityProfileDto(entity = EntityDto(n.id, n.name, n.entityType))
    }
    return ZehnUiState(
        realitySubTab = subTab,
        snapshot = SnapshotResponse(
            counts = SnapshotCounts(observations = 4, assertions = 4, entities = nodes.size, relationships = edges.size),
            graph = GraphProjectionDto(nodes, edges),
            profiles = profiles,
        ),
    )
}

@Preview(name = "Reality Mind-Graph Dark (fa)", locale = "fa", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun RealityGraphDarkPreview() {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        ZehnTheme(darkTheme = true) {
            RealityScreen(
                ui = previewRealityUiState(RealitySubTab.GRAPH),
                onSubTabSelected = {},
                onCategorySelected = {},
                onOpenEntity = {},
                onOpenTrace = {},
                onOpenFragmentationTab = {},
            )
        }
    }
}

@Preview(name = "Reality Directory Light (fa)", locale = "fa", uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Composable
private fun RealityDirectoryLightPreview() {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        ZehnTheme(darkTheme = false) {
            RealityScreen(
                ui = previewRealityUiState(RealitySubTab.DIRECTORY),
                onSubTabSelected = {},
                onCategorySelected = {},
                onOpenEntity = {},
                onOpenTrace = {},
                onOpenFragmentationTab = {},
            )
        }
    }
}
