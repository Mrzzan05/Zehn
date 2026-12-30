package com.zehn.app.ui.screens

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.material.icons.rounded.AutoAwesome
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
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
import com.zehn.app.ui.graph.ObsidianGraphPhysics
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

                RealitySubTab.GRAPH -> ObsidianMindGraphView(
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
                                text = "${ui.snapshot.fragmentation.size.toPersianDigits()} خوشهٔ مشابه شناسایی شد (لمس برای بررسی و ادغام دستی)",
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
private fun ObsidianMindGraphView(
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
    var livePhysicsEnabled by remember { mutableStateOf(true) }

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

    // Compact 640x640 world layout + real-time Obsidian damped spring physics engine
    val baseLayout = remember(visibleNodes, visibleEdges) {
        ForceDirectedLayout.compute(visibleNodes, visibleEdges, 640f, 640f, iterations = 115)
    }
    val physics = remember(visibleNodes, visibleEdges, baseLayout) {
        ObsidianGraphPhysics(
            nodes = visibleNodes,
            edges = visibleEdges,
            initialPositions = baseLayout,
            centerX = 320f,
            centerY = 320f,
        )
    }

    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var selectedNodeId by remember { mutableStateOf<Int?>(null) }
    var draggedNodeId by remember { mutableStateOf<Int?>(null) }
    var draggedWorldPos by remember { mutableStateOf<Vec2?>(null) }
    var physicsFrameTick by remember { mutableLongStateOf(0L) }

    // Live 60fps Obsidian floating & neighbor-pulling spring loop
    LaunchedEffect(physics, livePhysicsEnabled) {
        if (!livePhysicsEnabled) return@LaunchedEffect
        var lastNanos = 0L
        var elapsedSec = 0f
        while (true) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) 0.016f else (frameNanos - lastNanos) / 1_000_000_000f
                lastNanos = frameNanos
                elapsedSec += dt.coerceIn(0.004f, 0.033f)
                physics.step(
                    dtSec = dt,
                    elapsedSec = elapsedSec,
                    draggedNodeId = draggedNodeId,
                    draggedWorldPos = draggedWorldPos,
                    focusedNodeId = selectedNodeId,
                    ambientFloatEnabled = true,
                )
                physicsFrameTick = frameNanos
            }
        }
    }

    // Safe-area auto-fit camera: accounts for top controls, bottom hint pill, and below-node labels
    fun computeSafeFitCamera(): Pair<Float, Offset> {
        val currentPositions = physics.snapshotPositions()
        if (canvasSize.width == 0 || canvasSize.height == 0 || currentPositions.isEmpty()) {
            return 1f to Offset.Zero
        }
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        currentPositions.forEach { (id, v) ->
            val r = nodeById[id]?.let { ForceDirectedLayout.nodeRadius(it) } ?: 24f
            if (v.x - r - 44f < minX) minX = v.x - r - 44f
            if (v.x + r + 44f > maxX) maxX = v.x + r + 44f
            if (v.y - r - 22f < minY) minY = v.y - r - 22f
            if (v.y + r + 62f > maxY) maxY = v.y + r + 62f
        }
        val topInset = 78f
        val bottomInset = 112f
        val sideInset = 44f
        val usableW = (canvasSize.width - sideInset * 2f).coerceAtLeast(160f)
        val usableH = (canvasSize.height - topInset - bottomInset).coerceAtLeast(180f)
        val spanX = (maxX - minX).coerceAtLeast(220f)
        val spanY = (maxY - minY).coerceAtLeast(220f)

        val fitScale = min(usableW / spanX, usableH / spanY).coerceIn(0.60f, 1.55f)
        val worldCenterX = (minX + maxX) / 2f
        val worldCenterY = (minY + maxY) / 2f
        val screenCenterX = canvasSize.width / 2f
        val screenCenterY = topInset + usableH / 2f
        val fitPan = Offset(
            x = screenCenterX - worldCenterX * fitScale,
            y = screenCenterY - worldCenterY * fitScale,
        )
        return fitScale to fitPan
    }

    LaunchedEffect(canvasSize, baseLayout) {
        val (fitS, fitP) = computeSafeFitCamera()
        scale = fitS
        pan = fitP
    }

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

    // Material 3 / ZehnTheme tokens ONLY (ZERO hardcoded hex!)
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
                    textSize = 27f
                    isFakeBoldText = true
                }
            }
            val subPaint = remember(textSubArgb) {
                android.graphics.Paint().apply {
                    isAntiAlias = true
                    textAlign = android.graphics.Paint.Align.CENTER
                    color = textSubArgb
                    textSize = 20f
                }
            }
            val edgeTextPaint = remember(edgeLabelArgb) {
                android.graphics.Paint().apply {
                    isAntiAlias = true
                    textAlign = android.graphics.Paint.Align.CENTER
                    color = edgeLabelArgb
                    textSize = 21f
                }
            }

            fun worldToScreen(v: Vec2): Offset = Offset(v.x * scale + pan.x, v.y * scale + pan.y)
            fun screenToWorld(o: Offset): Vec2 = Vec2((o.x - pan.x) / scale, (o.y - pan.y) / scale)

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(visibleNodes, visibleEdges, physics) {
                        awaitEachGesture {
                            val firstDown = awaitFirstDown(requireUnconsumed = false)
                            val downPos = firstDown.position
                            var totalDrag = 0f
                            var activeDragNodeId: Int? = null

                            for (node in visibleNodes) {
                                val w = physics.positionOf(node.id) ?: continue
                                val sp = worldToScreen(w)
                                val r = (ForceDirectedLayout.nodeRadius(node) * scale).coerceAtLeast(34f)
                                if (hypot(downPos.x - sp.x, downPos.y - sp.y) <= r + 12f) {
                                    activeDragNodeId = node.id
                                    break
                                }
                            }

                            // Track every pointer by PointerId and reset cleanly whenever pointer
                            // count changes (1 <-> 2) so pinch/zoom/pan NEVER jumps!
                            val prevPositions = mutableMapOf<PointerId, Offset>(firstDown.id to downPos)
                            var prevCount = 1

                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val active = event.changes.filter { it.pressed }
                                    if (active.isEmpty()) break

                                    // Pointer count transitioned (e.g. 2nd finger down or lifted):
                                    // re-anchor tracking map without applying a bogus jump delta!
                                    if (active.size != prevCount) {
                                        if (active.size >= 2) {
                                            activeDragNodeId = null
                                            draggedNodeId = null
                                            draggedWorldPos = null
                                            totalDrag += 30f
                                        }
                                        prevPositions.clear()
                                        active.forEach { prevPositions[it.id] = it.position }
                                        prevCount = active.size
                                        active.forEach { it.consume() }
                                        continue
                                    }

                                    if (active.size >= 2) {
                                        val pA = active[0]
                                        val pB = active[1]
                                        val oldA = prevPositions[pA.id]
                                        val oldB = prevPositions[pB.id]
                                        if (oldA != null && oldB != null) {
                                            val oldCx = (oldA.x + oldB.x) * 0.5f
                                            val oldCy = (oldA.y + oldB.y) * 0.5f
                                            val newCx = (pA.position.x + pB.position.x) * 0.5f
                                            val newCy = (pA.position.y + pB.position.y) * 0.5f

                                            val oldDist = hypot(oldA.x - oldB.x, oldA.y - oldB.y)
                                            val newDist = hypot(pA.position.x - pB.position.x, pA.position.y - pB.position.y)

                                            val zoomFactor = if (oldDist > 24f && newDist > 24f) {
                                                (newDist / oldDist).coerceIn(0.84f, 1.20f)
                                            } else {
                                                1f
                                            }
                                            val oldScale = scale
                                            val newScale = (oldScale * zoomFactor).coerceIn(0.45f, 3.2f)
                                            val ratio = newScale / oldScale

                                            // Exact focal-point affine transform: world point under
                                            // midpoint of both fingers stays glued to the fingers!
                                            pan = Offset(
                                                x = newCx - (oldCx - pan.x) * ratio,
                                                y = newCy - (oldCy - pan.y) * ratio,
                                            )
                                            scale = newScale
                                            totalDrag += hypot(newCx - oldCx, newCy - oldCy) + 8f
                                        }
                                        prevPositions.clear()
                                        active.forEach { prevPositions[it.id] = it.position }
                                        active.forEach { it.consume() }
                                    } else {
                                        val pointer = active.first()
                                        val prev = prevPositions[pointer.id]
                                        prevPositions[pointer.id] = pointer.position
                                        if (prev != null) {
                                            val delta = pointer.position - prev
                                            totalDrag += hypot(delta.x, delta.y)
                                            if (totalDrag > viewConfiguration.touchSlop) {
                                                val dId = activeDragNodeId
                                                if (dId != null) {
                                                    val targetW = screenToWorld(pointer.position)
                                                    draggedNodeId = dId
                                                    draggedWorldPos = targetW
                                                    if (!livePhysicsEnabled) {
                                                        physics.step(
                                                            dtSec = 0.016f,
                                                            elapsedSec = 0f,
                                                            draggedNodeId = dId,
                                                            draggedWorldPos = targetW,
                                                            ambientFloatEnabled = false,
                                                        )
                                                        physicsFrameTick++
                                                    }
                                                } else {
                                                    pan += delta
                                                }
                                                pointer.consume()
                                            }
                                        }
                                    }
                                }
                            } finally {
                                draggedNodeId = null
                                draggedWorldPos = null
                            }

                            // Short tap -> Focus node / open Profile / inspect edge Provenance
                            if (totalDrag <= viewConfiguration.touchSlop) {
                                val hitNode = visibleNodes.firstOrNull { node ->
                                    val w = physics.positionOf(node.id) ?: return@firstOrNull false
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
                                        val a = physics.positionOf(edge.sourceId)?.let { worldToScreen(it) }
                                            ?: return@firstOrNull false
                                        val b = physics.positionOf(edge.targetId)?.let { worldToScreen(it) }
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
                // Subscribe Canvas draw pass cleanly to live physics frames
                @Suppress("UNUSED_VARIABLE")
                val frame = physicsFrameTick
                val hasFocus = selectedNodeId != null

                // 1. Draw Obsidian-style subtle edges with crisp focus glow & directional arrows
                visibleEdges.forEach { edge ->
                    val srcW = physics.positionOf(edge.sourceId) ?: return@forEach
                    val tgtW = physics.positionOf(edge.targetId) ?: return@forEach
                    val srcNode = nodeById[edge.sourceId] ?: return@forEach
                    val tgtNode = nodeById[edge.targetId] ?: return@forEach

                    val start = worldToScreen(srcW)
                    val end = worldToScreen(tgtW)
                    val dx = end.x - start.x
                    val dy = end.y - start.y
                    val len = hypot(dx, dy).coerceAtLeast(1f)
                    val ux = dx / len
                    val uy = dy / len

                    val rStart = (ForceDirectedLayout.nodeRadius(srcNode) * scale).coerceIn(13f, 52f)
                    val rEnd = (ForceDirectedLayout.nodeRadius(tgtNode) * scale).coerceIn(13f, 52f)
                    val p1 = Offset(start.x + ux * rStart, start.y + uy * rStart)
                    val p2 = Offset(end.x - ux * (rEnd + 5f), end.y - uy * (rEnd + 5f))

                    val isEdgeFocused = hasFocus &&
                        (edge.sourceId == selectedNodeId || edge.targetId == selectedNodeId)
                    val edgeAlpha = when {
                        isEdgeFocused -> 0.94f
                        hasFocus -> 0.10f
                        else -> 0.36f
                    }
                    val lineColor = if (isEdgeFocused) {
                        edgeFocused.copy(alpha = edgeAlpha)
                    } else {
                        edgeMuted.copy(alpha = edgeAlpha)
                    }

                    drawLine(
                        color = lineColor,
                        start = p1,
                        end = p2,
                        strokeWidth = if (isEdgeFocused) (3.2f * scale).coerceIn(2.0f, 5.0f) else (1.8f * scale).coerceIn(1.1f, 3.0f),
                    )

                    val angle = atan2(dy, dx)
                    val arrowLen = (11f * scale).coerceIn(7f, 16f)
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

                    val showEdgeLabel = isEdgeFocused || (!hasFocus && scale >= 1.15f)
                    if (showEdgeLabel) {
                        val midX = (p1.x + p2.x) / 2f
                        val midY = (p1.y + p2.y) / 2f
                        val label = edge.relationType.take(20)
                        edgeTextPaint.alpha = if (isEdgeFocused) 255 else 210
                        val textW = edgeTextPaint.measureText(label)
                        val padX = 10f
                        drawRoundRect(
                            color = edgePillBg.copy(alpha = 0.92f),
                            topLeft = Offset(midX - textW / 2f - padX, midY - 21f),
                            size = Size(textW + padX * 2f, 29f),
                            cornerRadius = CornerRadius(14f, 14f),
                        )
                        drawContext.canvas.nativeCanvas.drawText(label, midX, midY - 1f, edgeTextPaint)
                    }
                }

                // 2. Draw Obsidian-style softly glowing nodes + clear typography
                visibleNodes.forEach { node ->
                    val w = physics.positionOf(node.id) ?: return@forEach
                    val pos = worldToScreen(w)
                    val category = EntityCategory.fromEntityType(node.entityType)
                    val accent = categoryColorMap[category] ?: colors.primary
                    val isSelected = selectedNodeId == node.id
                    val isDragged = draggedNodeId == node.id
                    val isNeighbor = !hasFocus || node.id in focusedNeighbors
                    val nodeAlpha = if (isNeighbor) 1.0f else 0.14f
                    val radius = (ForceDirectedLayout.nodeRadius(node) * scale).coerceIn(13f, 52f)

                    if (isSelected || isDragged) {
                        drawCircle(
                            color = accent.copy(alpha = 0.28f),
                            radius = radius + 15f,
                            center = pos,
                        )
                    } else if (isNeighbor) {
                        val totalDeg = node.inDegree + node.outDegree
                        val glowAlpha = if (totalDeg >= 2) 0.14f else 0.08f
                        drawCircle(
                            color = accent.copy(alpha = glowAlpha),
                            radius = radius + (if (totalDeg >= 2) 8f else 4f),
                            center = pos,
                        )
                    }

                    // Soft tinted core + crisp Obsidian ring
                    drawCircle(
                        color = nodeFill.copy(alpha = nodeAlpha),
                        radius = radius,
                        center = pos,
                    )
                    drawCircle(
                        color = accent.copy(alpha = if (isSelected) 0.32f else 0.16f * nodeAlpha),
                        radius = radius * 0.72f,
                        center = pos,
                    )
                    drawCircle(
                        color = accent.copy(alpha = nodeAlpha),
                        radius = radius,
                        center = pos,
                        style = Stroke(width = if (isSelected || isDragged) 4.2f else 2.4f),
                    )

                    val showLabel = isNeighbor || scale >= 1.05f
                    if (showLabel) {
                        labelPaint.alpha = (255 * nodeAlpha).toInt()
                        labelPaint.textSize = (25f * scale.coerceIn(0.82f, 1.15f))
                        drawContext.canvas.nativeCanvas.drawText(
                            node.name.take(18),
                            pos.x,
                            pos.y + radius + 28f,
                            labelPaint,
                        )
                        if (isSelected || scale >= 1.25f) {
                            subPaint.alpha = (210 * nodeAlpha).toInt()
                            drawContext.canvas.nativeCanvas.drawText(
                                "${node.entityType} · #${node.id}",
                                pos.x,
                                pos.y + radius + 51f,
                                subPaint,
                            )
                        }
                    }
                }
            }

            // Floating top-end camera & live-physics controls
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(ZehnSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (livePhysicsEnabled) {
                        colors.primaryContainer.copy(alpha = 0.92f)
                    } else {
                        colors.surfaceContainerHigh.copy(alpha = 0.90f)
                    },
                ) {
                    IconButton(
                        onClick = { livePhysicsEnabled = !livePhysicsEnabled },
                        modifier = Modifier.size(ZehnSpacing.minTouchTarget),
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = "فیزیک معلق زنده",
                            tint = if (livePhysicsEnabled) colors.onPrimaryContainer else colors.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = colors.surfaceContainerHigh.copy(alpha = 0.90f),
                ) {
                    IconButton(
                        onClick = {
                            physics.resetTo(baseLayout)
                            physicsFrameTick++
                            val (fitS, fitP) = computeSafeFitCamera()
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
                Surface(
                    shape = CircleShape,
                    color = colors.surfaceContainerHigh.copy(alpha = 0.90f),
                ) {
                    IconButton(
                        onClick = {
                            val (fitS, fitP) = computeSafeFitCamera()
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
                        text = "کشیدن گره (فنری) · زوم دو انگشتی · لمس گره برای تمرکز",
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
