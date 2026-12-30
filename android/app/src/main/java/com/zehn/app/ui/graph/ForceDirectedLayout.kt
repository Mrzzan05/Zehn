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
 * Pure-JVM deterministic Fruchterman-Reingold Force-Directed layout engine
 * with Connected-Component Clustering and hub-weighted collision avoidance.
 *
 * Designed specifically for Zehn's Personal Mind-Graph:
 *  - Groups connected islands cleanly before simulation so unrelated topics
 *    never overlap or tangle.
 *  - Applies pairwise Coulomb repulsion + Hooke edge springs + soft centering
 *    gravity so hub entities naturally occupy the center of their clusters.
 *  - Enforces a final collision-resolution pass so no two nodes ever overlap.
 */
object ForceDirectedLayout {

    fun nodeRadius(node: GraphNodeDto, baseRadius: Float = 26f): Float {
        val degree = (node.inDegree + node.outDegree).coerceAtLeast(0)
        return baseRadius + min(16f, degree * 2.8f)
    }

    fun compute(
        nodes: List<GraphNodeDto>,
        edges: List<GraphEdgeDto>,
        worldWidth: Float = 1000f,
        worldHeight: Float = 1000f,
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

        // 1. Discover connected components (BFS) so disconnected islands seed cleanly apart.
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
            // Sort highest-degree hubs first inside each component.
            comp.sortByDescending { sortedNodes[it].inDegree + sortedNodes[it].outDegree }
            components.add(comp)
        }
        components.sortByDescending { it.size }

        // 2. Deterministic initial seed positions: largest component centered,
        //    smaller components arranged smoothly around a cluster ring.
        val px = FloatArray(n)
        val py = FloatArray(n)
        val radii = FloatArray(n) { i -> nodeRadius(sortedNodes[i]) }
        val minSpan = min(worldWidth, worldHeight)

        components.forEachIndexed { compIdx, comp ->
            val (compCx, compCy) = if (components.size == 1 || compIdx == 0) {
                cx to cy
            } else {
                val ringAngle = (2.0 * PI * (compIdx - 1) / (components.size - 1)) - (PI / 2.0)
                val ringDist = minSpan * 0.36f
                (cx + ringDist * cos(ringAngle).toFloat()) to (cy + ringDist * sin(ringAngle).toFloat())
            }
            if (comp.size == 1) {
                px[comp[0]] = compCx
                py[comp[0]] = compCy
            } else {
                // Place primary hub at cluster center; arrange rest on spiral ring.
                px[comp[0]] = compCx
                py[comp[0]] = compCy
                val localR = (95f + comp.size * 14f).coerceAtMost(minSpan * 0.28f)
                for (k in 1 until comp.size) {
                    val idx = comp[k]
                    val ang = (2.0 * PI * (k - 1) / (comp.size - 1)) + compIdx * 0.7
                    px[idx] = compCx + localR * cos(ang).toFloat()
                    py[idx] = compCy + localR * sin(ang).toFloat()
                }
            }
        }

        // 3. Fruchterman-Reingold simulation with annealed cooling schedule.
        val area = worldWidth * worldHeight * 0.92f
        val k = max(135f, sqrt(area / n.toFloat()) * 0.72f)
        val dx = FloatArray(n)
        val dy = FloatArray(n)
        var temp = minSpan * 0.16f
        val cooling = temp / (iterations + 1f)

        val uniqueEdges = edges.mapNotNull { e ->
            val u = indexById[e.sourceId]
            val v = indexById[e.targetId]
            if (u != null && v != null && u != v) u to v else null
        }.distinct()

        for (step in 0 until iterations) {
            dx.fill(0f)
            dy.fill(0f)

            // Pairwise Coulomb repulsion (extra clearance for larger hub nodes)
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
                    val desiredClearance = radii[i] + radii[j] + 48f
                    val boost = if (dist < desiredClearance) 2.2f else 1.0f
                    val repulse = (k * k / dist) * boost
                    val ux = vx / dist
                    val uy = vy / dist
                    dx[i] += ux * repulse
                    dy[i] += uy * repulse
                    dx[j] -= ux * repulse
                    dy[j] -= uy * repulse
                }
            }

            // Hooke attraction along edges
            for ((u, v) in uniqueEdges) {
                val vx = px[u] - px[v]
                val vy = py[u] - py[v]
                val dist = hypot(vx, vy).coerceAtLeast(1f)
                val attract = (dist * dist) / (k * 1.15f)
                val ux = vx / dist
                val uy = vy / dist
                dx[u] -= ux * attract
                dy[u] -= uy * attract
                dx[v] += ux * attract
                dy[v] += uy * attract
            }

            // Soft gravity toward center so orphan nodes stay comfortably visible
            for (i in 0 until n) {
                val gx = cx - px[i]
                val gy = cy - py[i]
                val gravity = if (adj[i].isEmpty()) 0.055f else 0.025f
                dx[i] += gx * gravity
                dy[i] += gy * gravity
            }

            // Integrate with annealed temperature cap
            for (i in 0 until n) {
                val disp = hypot(dx[i], dy[i]).coerceAtLeast(0.001f)
                val stepLen = min(disp, temp)
                px[i] += (dx[i] / disp) * stepLen
                py[i] += (dy[i] / disp) * stepLen
            }
            temp = max(2f, temp - cooling)
        }

        // 4. Deterministic hard collision-avoidance pass so zero nodes overlap.
        for (pass in 0 until 18) {
            var moved = false
            for (i in 0 until n) {
                for (j in i + 1 until n) {
                    var vx = px[i] - px[j]
                    var vy = py[i] - py[j]
                    var dist = hypot(vx, vy)
                    val minDist = radii[i] + radii[j] + 46f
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

        // 5. Recenter bounding box cleanly onto (cx, cy).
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
