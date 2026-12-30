package com.zehn.app.ui.graph

import com.zehn.app.data.GraphEdgeDto
import com.zehn.app.data.GraphNodeDto
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec2(val x: Float, val y: Float)

/**
 * Pure-JVM deterministic compact Force-Directed layout + Obsidian-inspired
 * live damped spring physics simulator for Zehn's Personal Mind-Graph.
 *
 * Improvements over v1:
 *  - Compact constellation spacing so small & medium graphs sit comfortably
 *    together instead of flinging disconnected nodes 800px apart.
 *  - Live 60fps spring physics ([ObsidianGraphPhysics]) with subtle organic
 *    floating motion and interactive neighbor-pulling when dragging any node.
 */
object ForceDirectedLayout {

    fun nodeRadius(node: GraphNodeDto, baseRadius: Float = 20f): Float {
        val degree = (node.inDegree + node.outDegree).coerceAtLeast(0)
        return baseRadius + min(14f, degree * 2.4f)
    }

    fun compute(
        nodes: List<GraphNodeDto>,
        edges: List<GraphEdgeDto>,
        worldWidth: Float = 640f,
        worldHeight: Float = 640f,
        iterations: Int = 110,
    ): Map<Int, Vec2> {
        if (nodes.isEmpty()) return emptyMap()
        val cx = worldWidth / 2f
        val cy = worldHeight / 2f
        if (nodes.size == 1) {
            return mapOf(nodes.first().id to Vec2(cx, cy))
        }

        val sortedNodes = nodes.sortedBy { it.id }
        val indexById = sortedNodes.withIndex().associate { (i, n) -> n.id to i }
        val n = sortedNodes.size

        // 1. Connected components (BFS) so disconnected islands seed cleanly close by.
        val adj = Array(n) { mutableListOf<Int>() }
        edges.forEach { e ->
            val u = indexById[e.sourceId]
            val v = indexById[e.targetId]
            if (u != null && v != null && u != v) {
                adj[u].add(v)
                adj[v].add(u)
            }
        }
        val visited = BooleanArray(n)
        val components = mutableListOf<List<Int>>()
        for (start in 0 until n) {
            if (visited[start]) continue
            val comp = mutableListOf<Int>()
            val queue = ArrayDeque<Int>()
            queue.add(start)
            visited[start] = true
            while (queue.isNotEmpty()) {
                val cur = queue.removeFirst()
                comp.add(cur)
                for (nxt in adj[cur]) {
                    if (!visited[nxt]) {
                        visited[nxt] = true
                        queue.add(nxt)
                    }
                }
            }
            comp.sortByDescending { sortedNodes[it].inDegree + sortedNodes[it].outDegree }
            components.add(comp)
        }
        components.sortByDescending { it.size }

        // 2. Compact deterministic initial seed positions (Obsidian constellation density).
        val px = FloatArray(n)
        val py = FloatArray(n)
        val radii = FloatArray(n) { i -> nodeRadius(sortedNodes[i]) }
        val minSpan = min(worldWidth, worldHeight)

        components.forEachIndexed { compIdx, comp ->
            val (compCx, compCy) = if (components.size == 1 || compIdx == 0) {
                cx to cy
            } else {
                val ringAngle = (2.0 * PI * (compIdx - 1) / (components.size - 1)) - (PI / 2.0)
                val ringDist = (135f + sqrt(n.toFloat()) * 18f).coerceAtMost(minSpan * 0.30f)
                (cx + ringDist * cos(ringAngle).toFloat()) to (cy + ringDist * sin(ringAngle).toFloat())
            }
            if (comp.size == 1) {
                px[comp[0]] = compCx
                py[comp[0]] = compCy
            } else {
                px[comp[0]] = compCx
                py[comp[0]] = compCy
                val localR = (76f + comp.size * 9f).coerceAtMost(minSpan * 0.24f)
                for (k in 1 until comp.size) {
                    val idx = comp[k]
                    val ang = (2.0 * PI * (k - 1) / (comp.size - 1)) + compIdx * 0.65
                    px[idx] = compCx + localR * cos(ang).toFloat()
                    py[idx] = compCy + localR * sin(ang).toFloat()
                }
            }
        }

        // 3. Compact Fruchterman-Reingold annealing with strong cohesion toward center.
        val k = (92f + sqrt(n.toFloat()) * 10f).coerceIn(92f, 155f)
        val dx = FloatArray(n)
        val dy = FloatArray(n)
        var temp = minSpan * 0.14f
        val cooling = temp / (iterations + 1f)

        val uniqueEdges = edges.mapNotNull { e ->
            val u = indexById[e.sourceId]
            val v = indexById[e.targetId]
            if (u != null && v != null && u != v) u to v else null
        }.distinct()

        for (step in 0 until iterations) {
            dx.fill(0f)
            dy.fill(0f)

            for (i in 0 until n) {
                for (j in i + 1 until n) {
                    var vx = px[i] - px[j]
                    var vy = py[i] - py[j]
                    var dist = hypot(vx, vy)
                    if (dist < 0.01f) {
                        val angle = ((i * 31 + j * 17) % 360) * (PI / 180.0)
                        vx = cos(angle).toFloat()
                        vy = sin(angle).toFloat()
                        dist = 1f
                    }
                    // Bounded repulsion range so unrelated islands do not fly to infinity.
                    val desiredClearance = radii[i] + radii[j] + 44f
                    val boost = if (dist < desiredClearance) 1.9f else 1.0f
                    val repulse = ((k * k) / dist) * boost * (if (dist > k * 2.6f) 0.25f else 1.0f)
                    val ux = vx / dist
                    val uy = vy / dist
                    dx[i] += ux * repulse
                    dy[i] += uy * repulse
                    dx[j] -= ux * repulse
                    dy[j] -= uy * repulse
                }
            }

            // Crisp Hooke attraction along edges
            for ((u, v) in uniqueEdges) {
                val vx = px[u] - px[v]
                val vy = py[u] - py[v]
                val dist = hypot(vx, vy).coerceAtLeast(1f)
                val attract = (dist * dist) / (k * 0.92f)
                val ux = vx / dist
                val uy = vy / dist
                dx[u] -= ux * attract
                dy[u] -= uy * attract
                dx[v] += ux * attract
                dy[v] += uy * attract
            }

            // Strong Obsidian-style center gravity so orphan & island nodes stay grouped naturally.
            for (i in 0 until n) {
                val gx = cx - px[i]
                val gy = cy - py[i]
                val gravity = if (adj[i].isEmpty()) 0.30f else 0.16f
                dx[i] += gx * gravity * k * 0.08f
                dy[i] += gy * gravity * k * 0.08f
            }

            for (i in 0 until n) {
                val disp = hypot(dx[i], dy[i]).coerceAtLeast(0.001f)
                val stepLen = min(disp, temp)
                px[i] += (dx[i] / disp) * stepLen
                py[i] += (dy[i] / disp) * stepLen
            }
            temp = max(1.6f, temp - cooling)
        }

        // 4. Hard collision-avoidance pass so zero circles/labels ever overlap.
        for (pass in 0 until 20) {
            var moved = false
            for (i in 0 until n) {
                for (j in i + 1 until n) {
                    var vx = px[i] - px[j]
                    var vy = py[i] - py[j]
                    var dist = hypot(vx, vy)
                    val minDist = radii[i] + radii[j] + 40f
                    if (dist < minDist) {
                        if (dist < 0.01f) {
                            vx = 1f
                            vy = 0.5f
                            dist = hypot(vx, vy)
                        }
                        val push = (minDist - dist) * 0.52f
                        val ux = vx / dist
                        val uy = vy / dist
                        px[i] += ux * push
                        py[i] += uy * push
                        px[j] -= ux * push
                        py[j] -= uy * push
                        moved = true
                    }
                }
            }
            if (!moved) break
        }

        // 5. Center bounding box cleanly on (cx, cy).
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (i in 0 until n) {
            if (px[i] < minX) minX = px[i]
            if (px[i] > maxX) maxX = px[i]
            if (py[i] < minY) minY = py[i]
            if (py[i] > maxY) maxY = py[i]
        }
        val shiftX = cx - (minX + maxX) / 2f
        val shiftY = cy - (minY + maxY) / 2f

        return buildMap(n) {
            for (i in 0 until n) {
                put(sortedNodes[i].id, Vec2(px[i] + shiftX, py[i] + shiftY))
            }
        }
    }
}

/**
 * Obsidian-style real-time damped spring physics engine.
 *
 * Keeps the mind-graph gently alive in a calm floating equilibrium while
 * responding organically to direct node dragging (pulling connected neighbors
 * along elastic springs and smoothly settling on release).
 */
class ObsidianGraphPhysics(
    nodes: List<GraphNodeDto>,
    edges: List<GraphEdgeDto>,
    initialPositions: Map<Int, Vec2>,
    private val centerX: Float = 320f,
    private val centerY: Float = 320f,
) {
    val nodeIds: IntArray = nodes.map { it.id }.toIntArray()
    private val indexById: Map<Int, Int> = nodeIds.withIndex().associate { (i, id) -> id to i }
    private val n = nodeIds.size
    private val radii = FloatArray(n) { i -> ForceDirectedLayout.nodeRadius(nodes[i]) }
    private val isOrphan = BooleanArray(n) { i -> (nodes[i].inDegree + nodes[i].outDegree) == 0 }
    private val edgePairs: List<Pair<Int, Int>> = edges.mapNotNull { e ->
        val u = indexById[e.sourceId]
        val v = indexById[e.targetId]
        if (u != null && v != null && u != v) u to v else null
    }.distinct()

    private val x = FloatArray(n) { i -> initialPositions[nodeIds[i]]?.x ?: centerX }
    private val y = FloatArray(n) { i -> initialPositions[nodeIds[i]]?.y ?: centerY }
    private val vx = FloatArray(n)
    private val vy = FloatArray(n)
    private val fx = FloatArray(n)
    private val fy = FloatArray(n)
    private val phase = FloatArray(n) { i -> (nodeIds[i] * 1.6180339f) % (2f * PI.toFloat()) }
    private val freq = FloatArray(n) { i -> 0.42f + ((nodeIds[i] * 13) % 7) * 0.055f }

    fun positionOf(nodeId: Int): Vec2? {
        val idx = indexById[nodeId] ?: return null
        return Vec2(x[idx], y[idx])
    }

    fun snapshotPositions(): Map<Int, Vec2> = buildMap(n) {
        for (i in 0 until n) put(nodeIds[i], Vec2(x[i], y[i]))
    }

    fun resetTo(positions: Map<Int, Vec2>) {
        for (i in 0 until n) {
            val p = positions[nodeIds[i]] ?: continue
            x[i] = p.x
            y[i] = p.y
            vx[i] = 0f
            vy[i] = 0f
        }
    }

    /**
     * Advance physics by [dtSec] (clamped for frame-drop stability).
     * When [draggedNodeId] is non-null, that node smoothly tracks [draggedWorldPos]
     * while exerting genuine Hooke spring tension on its neighbors.
     */
    fun step(
        dtSec: Float,
        elapsedSec: Float,
        draggedNodeId: Int? = null,
        draggedWorldPos: Vec2? = null,
        focusedNodeId: Int? = null,
        ambientFloatEnabled: Boolean = true,
    ) {
        if (n == 0) return
        val dt = dtSec.coerceIn(0.004f, 0.033f)
        val dragIdx = draggedNodeId?.let { indexById[it] }
        val focusIdx = focusedNodeId?.let { indexById[it] }

        fx.fill(0f)
        fy.fill(0f)

        val idealEdgeLen = 112f

        // 1. Short-to-medium range Coulomb repulsion + soft collision clearance
        for (i in 0 until n) {
            for (j in i + 1 until n) {
                var dx = x[i] - x[j]
                var dy = y[i] - y[j]
                var dist = hypot(dx, dy)
                if (dist < 0.1f) {
                    dx = 1f
                    dy = 0.5f
                    dist = hypot(dx, dy)
                }
                val minClearance = radii[i] + radii[j] + 44f
                val maxRange = 290f
                if (dist < maxRange) {
                    val ux = dx / dist
                    val uy = dy / dist
                    val repulse = if (dist < minClearance) {
                        (minClearance - dist) * 18f + 9500f / (dist * dist + 160f)
                    } else {
                        9500f / (dist * dist + 180f)
                    }
                    fx[i] += ux * repulse
                    fy[i] += uy * repulse
                    fx[j] -= ux * repulse
                    fy[j] -= uy * repulse
                }
            }
        }

        // 2. Elastic Hooke springs along graph edges (pulls connected clusters when dragging!)
        for ((u, v) in edgePairs) {
            val dx = x[v] - x[u]
            val dy = y[v] - y[u]
            val dist = hypot(dx, dy).coerceAtLeast(1f)
            val stretch = dist - idealEdgeLen
            val stiffness = if (u == dragIdx || v == dragIdx) 14.5f else 6.8f
            val force = stretch * stiffness
            val ux = dx / dist
            val uy = dy / dist
            fx[u] += ux * force
            fy[u] += uy * force
            fx[v] -= ux * force
            fy[v] -= uy * force
        }

        // 3. Calm centering gravity + subtle Obsidian organic floating drift
        for (i in 0 until n) {
            val grav = if (isOrphan[i]) 1.15f else 0.42f
            fx[i] += (centerX - x[i]) * grav
            fy[i] += (centerY - y[i]) * grav

            if (ambientFloatEnabled && i != dragIdx && i != focusIdx) {
                val theta = elapsedSec * freq[i] + phase[i]
                fx[i] += cos(theta) * 11f
                fy[i] += sin(theta * 0.87f + 0.5f) * 11f
            }
        }

        // 4. Semi-implicit Euler integration with smooth viscous damping
        val damping = 0.86f
        for (i in 0 until n) {
            if (i == dragIdx && draggedWorldPos != null) {
                vx[i] = (draggedWorldPos.x - x[i]) / dt * 0.35f
                vy[i] = (draggedWorldPos.y - y[i]) / dt * 0.35f
                x[i] = draggedWorldPos.x
                y[i] = draggedWorldPos.y
            } else {
                vx[i] = (vx[i] + fx[i] * dt) * damping
                vy[i] = (vy[i] + fy[i] * dt) * damping
                // Cap velocity so extreme pulls stay silky and never explode
                val speed = hypot(vx[i], vy[i])
                val maxSpeed = 420f
                if (speed > maxSpeed) {
                    val s = maxSpeed / speed
                    vx[i] *= s
                    vy[i] *= s
                }
                x[i] += vx[i] * dt
                y[i] += vy[i] * dt
            }
        }
    }
}
