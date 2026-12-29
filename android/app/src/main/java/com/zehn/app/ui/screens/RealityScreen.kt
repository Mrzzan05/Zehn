package com.zehn.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.zehn.app.data.EntityCategory
import com.zehn.app.data.EntityProfileDto
import com.zehn.app.data.GraphEdgeDto
import com.zehn.app.data.GraphNodeDto
import com.zehn.app.data.GraphProjectionDto
import com.zehn.app.data.displayString
import com.zehn.app.ui.RealitySubTab
import com.zehn.app.ui.ZehnUiState
import com.zehn.app.ui.components.StatusPill
import com.zehn.app.ui.components.categoryColor
import com.zehn.app.ui.components.categoryIcon
import com.zehn.app.ui.theme.ZehnColors
import kotlin.math.PI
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
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = ui.realitySubTab == RealitySubTab.DIRECTORY,
                    onClick = { onSubTabSelected(RealitySubTab.DIRECTORY) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    icon = { Icon(Icons.AutoMirrored.Rounded.List, contentDescription = null, modifier = Modifier.size(16.dp)) },
                ) {
                    Text("Entities (${ui.snapshot.counts.entities})")
                }
                SegmentedButton(
                    selected = ui.realitySubTab == RealitySubTab.GRAPH,
                    onClick = { onSubTabSelected(RealitySubTab.GRAPH) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    icon = { Icon(Icons.Rounded.AccountTree, contentDescription = null, modifier = Modifier.size(16.dp)) },
                ) {
                    Text("Graph (${ui.snapshot.counts.relationships})")
                }
            }
        }

        when (ui.realitySubTab) {
            RealitySubTab.DIRECTORY -> EntityDirectoryView(
                ui = ui,
                onCategorySelected = onCategorySelected,
                onOpenEntity = onOpenEntity,
                onOpenFragmentationTab = onOpenFragmentationTab,
            )

            RealitySubTab.GRAPH -> RealityGraphCanvasView(
                graph = ui.snapshot.graph,
                onOpenEntity = onOpenEntity,
                onOpenTrace = onOpenTrace,
            )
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
    val filtered = remember(ui.snapshot.profiles, ui.selectedCategory) {
        if (ui.selectedCategory == null) {
            ui.snapshot.profiles
        } else {
            ui.snapshot.profiles.filter {
                EntityCategory.fromEntityType(it.entity.entityType) == ui.selectedCategory
            }
        }
    }

    val fragmentedIds = remember(ui.snapshot.fragmentation) {
        ui.snapshot.fragmentation.flatMap { it.entityIds }.toSet()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = ui.selectedCategory == null,
                onClick = { onCategorySelected(null) },
                label = { Text("All (${ui.snapshot.profiles.size})") },
            )
            EntityCategory.entries.forEach { cat ->
                val count = ui.snapshot.profiles.count {
                    EntityCategory.fromEntityType(it.entity.entityType) == cat
                }
                if (count > 0 || ui.selectedCategory == cat) {
                    FilterChip(
                        selected = ui.selectedCategory == cat,
                        onClick = { onCategorySelected(cat) },
                        label = { Text("${cat.label} ($count)") },
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (ui.snapshot.fragmentation.isNotEmpty()) {
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenFragmentationTab),
                        shape = RoundedCornerShape(14.dp),
                        color = ZehnColors.AccentAmber.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, ZehnColors.AccentAmber.copy(alpha = 0.35f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = ZehnColors.AccentAmber,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "${ui.snapshot.fragmentation.size} fragmentation cluster(s) detected (diagnostic only · tap to inspect)",
                                style = MaterialTheme.typography.bodySmall,
                                color = ZehnColors.AccentAmber,
                            )
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = ZehnColors.Surface,
                        border = BorderStroke(1.dp, ZehnColors.Border),
                    ) {
                        Text(
                            text = "No entities in this category yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ZehnColors.TextSecondary,
                            modifier = Modifier.padding(18.dp),
                        )
                    }
                }
            } else {
                items(filtered, key = { it.entity.id }) { profile ->
                    EntityCard(
                        profile = profile,
                        hasFragmentationWarning = profile.entity.id in fragmentedIds,
                        onClick = { onOpenEntity(profile.entity.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun EntityCard(
    profile: EntityProfileDto,
    hasFragmentationWarning: Boolean,
    onClick: () -> Unit,
) {
    val category = EntityCategory.fromEntityType(profile.entity.entityType)
    val accent = categoryColor(category)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = ZehnColors.Surface,
        border = BorderStroke(1.dp, ZehnColors.Border),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = categoryIcon(category),
                    contentDescription = profile.entity.entityType,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = profile.entity.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = ZehnColors.TextPrimary,
                    )
                    StatusPill(text = profile.entity.entityType, color = accent)
                    if (hasFragmentationWarning) {
                        StatusPill(text = "Frag?", color = ZehnColors.AccentAmber)
                    }
                }
                val factsPreview = profile.attributes.take(2)
                    .joinToString(" · ") { "${it.key}: ${it.currentValue.displayString()}" }
                if (factsPreview.isNotEmpty()) {
                    Text(
                        text = factsPreview,
                        style = MaterialTheme.typography.bodySmall,
                        color = ZehnColors.TextSecondary,
                    )
                }
                Text(
                    text = "#${profile.entity.id} · ${profile.attributes.size} facts · ${profile.outgoing.size + profile.incoming.size} links · ${profile.supportingObservationIds.size} sources",
                    style = MaterialTheme.typography.bodySmall,
                    color = ZehnColors.TextMuted,
                )
            }
        }
    }
}

@Composable
private fun RealityGraphCanvasView(
    graph: GraphProjectionDto,
    onOpenEntity: (Int) -> Unit,
    onOpenTrace: (Int) -> Unit,
) {
    if (graph.nodes.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "Graph is empty — capture an observation to populate Reality.",
                style = MaterialTheme.typography.bodyMedium,
                color = ZehnColors.TextSecondary,
            )
        }
        return
    }

    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var selectedNodeId by remember { mutableStateOf<Int?>(null) }

    val nodeById = remember(graph.nodes) { graph.nodes.associateBy { it.id } }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF090D14)),
        ) {
            val textPaint = remember {
                android.graphics.Paint().apply {
                    isAntiAlias = true
                    textAlign = android.graphics.Paint.Align.CENTER
                    color = android.graphics.Color.parseColor("#F1F5F9")
                    textSize = 30f
                }
            }
            val subPaint = remember {
                android.graphics.Paint().apply {
                    isAntiAlias = true
                    textAlign = android.graphics.Paint.Align.CENTER
                    color = android.graphics.Color.parseColor("#94A3B8")
                    textSize = 23f
                }
            }
            val edgeLabelPaint = remember {
                android.graphics.Paint().apply {
                    isAntiAlias = true
                    textAlign = android.graphics.Paint.Align.CENTER
                    color = android.graphics.Color.parseColor("#FBBF24")
                    textSize = 24f
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(graph.nodes) {
                        detectTransformGestures { _, gesturePan, gestureZoom, _ ->
                            scale = (scale * gestureZoom).coerceIn(0.45f, 3.0f)
                            pan += gesturePan
                        }
                    }
                    .pointerInput(graph.nodes, graph.edges, scale, pan) {
                        detectTapGestures { tapOffset ->
                            val positions = computeNodePositions(
                                nodes = graph.nodes,
                                width = size.width.toFloat(),
                                height = size.height.toFloat(),
                                scale = scale,
                                pan = pan,
                            )
                            val hitNode = graph.nodes.firstOrNull { node ->
                                val pos = positions[node.id] ?: return@firstOrNull false
                                hypot(tapOffset.x - pos.x, tapOffset.y - pos.y) <= (46f * scale).coerceAtLeast(38f)
                            }
                            if (hitNode != null) {
                                if (selectedNodeId == hitNode.id) {
                                    onOpenEntity(hitNode.id)
                                } else {
                                    selectedNodeId = hitNode.id
                                }
                                return@detectTapGestures
                            }

                            val hitEdge = graph.edges.firstOrNull { edge ->
                                val a = positions[edge.sourceId] ?: return@firstOrNull false
                                val b = positions[edge.targetId] ?: return@firstOrNull false
                                distanceToSegment(tapOffset, a, b) <= 32f
                            }
                            if (hitEdge != null) {
                                onOpenTrace(hitEdge.relationshipId)
                            } else {
                                selectedNodeId = null
                            }
                        }
                    },
            ) {
                val positions = computeNodePositions(
                    nodes = graph.nodes,
                    width = size.width,
                    height = size.height,
                    scale = scale,
                    pan = pan,
                )
                val nodeRadius = (32f * scale).coerceIn(20f, 52f)

                // Draw edges
                graph.edges.forEach { edge ->
                    val start = positions[edge.sourceId] ?: return@forEach
                    val end = positions[edge.targetId] ?: return@forEach
                    val dx = end.x - start.x
                    val dy = end.y - start.y
                    val len = hypot(dx, dy).coerceAtLeast(1f)
                    val ux = dx / len
                    val uy = dy / len
                    val p1 = Offset(start.x + ux * nodeRadius, start.y + uy * nodeRadius)
                    val p2 = Offset(end.x - ux * (nodeRadius + 6f), end.y - uy * (nodeRadius + 6f))

                    drawLine(
                        color = ZehnColors.Border.copy(alpha = 0.95f),
                        start = p1,
                        end = p2,
                        strokeWidth = (2.5f * scale).coerceIn(1.5f, 4.5f),
                    )

                    // Arrowhead
                    val angle = atan2(dy, dx)
                    val arrowLen = (14f * scale).coerceIn(10f, 22f)
                    val arrowPath = Path().apply {
                        moveTo(p2.x, p2.y)
                        lineTo(
                            p2.x - arrowLen * cos(angle - 0.45f).toFloat(),
                            p2.y - arrowLen * sin(angle - 0.45f).toFloat(),
                        )
                        lineTo(
                            p2.x - arrowLen * cos(angle + 0.45f).toFloat(),
                            p2.y - arrowLen * sin(angle + 0.45f).toFloat(),
                        )
                        close()
                    }
                    drawPath(arrowPath, color = ZehnColors.TextSecondary)

                    val midX = (p1.x + p2.x) / 2f
                    val midY = (p1.y + p2.y) / 2f - 8f
                    drawContext.canvas.nativeCanvas.drawText(
                        edge.relationType,
                        midX,
                        midY,
                        edgeLabelPaint,
                    )
                }

                // Draw nodes
                graph.nodes.forEach { node ->
                    val pos = positions[node.id] ?: return@forEach
                    val accent = categoryColor(EntityCategory.fromEntityType(node.entityType))
                    val isSelected = selectedNodeId == node.id

                    drawCircle(
                        color = accent.copy(alpha = if (isSelected) 0.34f else 0.16f),
                        radius = nodeRadius + if (isSelected) 8f else 0f,
                        center = pos,
                    )
                    drawCircle(
                        color = ZehnColors.Surface,
                        radius = nodeRadius - 3f,
                        center = pos,
                    )
                    drawCircle(
                        color = accent,
                        radius = nodeRadius,
                        center = pos,
                        style = Stroke(width = if (isSelected) 5f else 3f),
                    )

                    drawContext.canvas.nativeCanvas.drawText(
                        node.name.take(18),
                        pos.x,
                        pos.y + 8f,
                        textPaint,
                    )
                    drawContext.canvas.nativeCanvas.drawText(
                        "${node.entityType} (#${node.id})",
                        pos.x,
                        pos.y + nodeRadius + 24f,
                        subPaint,
                    )
                }
            }

            // Reset zoom button
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp),
                shape = CircleShape,
                color = ZehnColors.SurfaceElevated.copy(alpha = 0.9f),
                border = BorderStroke(1.dp, ZehnColors.Border),
            ) {
                IconButton(
                    onClick = {
                        scale = 1f
                        pan = Offset.Zero
                    },
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        Icons.Rounded.CenterFocusStrong,
                        contentDescription = "Reset zoom",
                        tint = ZehnColors.TextPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // Floating selection hint / quick-open card
            val selectedNode = selectedNodeId?.let { nodeById[it] }
            if (selectedNode != null) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(12.dp)
                        .clickable { onOpenEntity(selectedNode.id) },
                    shape = RoundedCornerShape(14.dp),
                    color = ZehnColors.SurfaceElevated.copy(alpha = 0.96f),
                    border = BorderStroke(1.dp, ZehnColors.AccentSky.copy(alpha = 0.5f)),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${selectedNode.name} (${selectedNode.entityType})",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = "in=${selectedNode.inDegree} · out=${selectedNode.outDegree} · Tap again to open Profile",
                                style = MaterialTheme.typography.bodySmall,
                                color = ZehnColors.TextSecondary,
                            )
                        }
                        StatusPill(text = "Open →", color = ZehnColors.AccentSky)
                    }
                }
            } else {
                Text(
                    text = "Pinch/drag · Tap node for profile · Tap edge for provenance",
                    style = MaterialTheme.typography.bodySmall,
                    color = ZehnColors.TextMuted,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(12.dp),
                )
            }
        }

        // Precision tappable edge strip below canvas
        if (graph.edges.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                graph.edges.forEach { edge: GraphEdgeDto ->
                    val src = nodeById[edge.sourceId]?.name ?: "#${edge.sourceId}"
                    val tgt = nodeById[edge.targetId]?.name ?: "#${edge.targetId}"
                    StatusPill(
                        text = "$src → ${edge.relationType} → $tgt",
                        color = ZehnColors.AccentEmerald,
                        onClick = { onOpenTrace(edge.relationshipId) },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

private fun computeNodePositions(
    nodes: List<GraphNodeDto>,
    width: Float,
    height: Float,
    scale: Float,
    pan: Offset,
): Map<Int, Offset> {
    if (nodes.isEmpty()) return emptyMap()
    val cx = width / 2f + pan.x
    val cy = height / 2f + pan.y
    if (nodes.size == 1) {
        return mapOf(nodes.first().id to Offset(cx, cy))
    }
    val radius = min(width, height) * 0.34f * scale
    return nodes.mapIndexed { index, node ->
        val angle = (2.0 * PI * index / nodes.size) - (PI / 2.0)
        node.id to Offset(
            x = cx + (radius * cos(angle)).toFloat(),
            y = cy + (radius * sin(angle)).toFloat(),
        )
    }.toMap()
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
