package com.whisker25cm.core.metrics

import com.whisker25cm.core.geom.area
import com.whisker25cm.core.geom.polygonDistance
import com.whisker25cm.core.model.*
import kotlin.math.roundToLong

data class VerticalResult(
    val score: Double,
    val rawScore: Double,
    val aTotalMm2: Double,
    val aTripMm2: Double,
    val roundTripRatio: Double,
    val networkCohesion: Double,
    val coverageRatio: Double,
    val tripIds: Set<String>,
    val unreachableHighPlatformIds: List<String>,
    val unsafePlatformIds: List<String>,
    val unverifiedClearanceIds: List<String>,
    val evidence: Evidence,
    val performanceWarning: Boolean,
    val clearanceBlockedIds: List<String> = emptyList()
)

fun round1(score: Double) = (score * 10).roundToLong() / 10.0

private fun jumpAllowed(dy: Double, gap: Double, p: JumpParams) = when {
    dy > p.levelBandMm -> dy <= p.maxUpMm && gap <= p.maxUpGapMm
    dy < -p.levelBandMm -> -dy <= p.maxDownMm && gap <= p.maxDownGapMm
    else -> gap <= p.maxFlatGapMm
}

fun edgeExists(from: Platform, to: Platform, p: JumpParams) =
    jumpAllowed(to.yMm - from.yMm, polygonDistance(from.footprint, to.footprint), p)

fun groundTo(p: Platform, params: JumpParams) = p.yMm <= params.maxUpMm
fun platformToGround(p: Platform, params: JumpParams) = p.yMm <= params.maxDownMm

private fun visit(seeds: Iterable<Int>, edges: Array<MutableList<Int>>): Set<Int> {
    val visited = seeds.toMutableSet()
    val queue = ArrayDeque(visited)
    while (queue.isNotEmpty()) {
        for (neighbor in edges[queue.removeFirst()]) {
            if (visited.add(neighbor)) queue.addLast(neighbor)
        }
    }
    return visited
}

// Footprints are simple polygons. Normalize the start vertex and winding.
private fun footprintKey(points: List<Vec2>): List<Vec2> {
    require(points.size >= 3)
    val order = compareBy<Vec2>({ it.x }, { it.z })
    val first = points.indices.minWith { a, b -> order.compare(points[a], points[b]) }
    val n = points.size
    val forward = order.compare(points[(first + 1) % n], points[(first + n - 1) % n]) <= 0
    val direction = if (forward) 1 else -1
    return List(n) { offset -> points[(first + direction * offset + n) % n] }
}

fun computeVertical(model: RoomModel, params: JumpParams): VerticalResult {
    require(model.platforms.none { it.id == "ground" }) { "Ground is a virtual node" }
    val usable = model.platforms.filter {
        it.walkable && it.safe && it.evidence != Evidence.E4_UNKNOWN &&
            (it.clearanceMm == null || it.clearanceMm >= params.minClearanceMm)
    }.groupBy { footprintKey(it.footprint) }.values.map { group -> group.maxBy { it.yMm } }
    val outgoing = Array(usable.size) { mutableListOf<Int>() }
    val incoming = Array(usable.size) { mutableListOf<Int>() }
    fun connect(from: Int, to: Int) {
        outgoing[from].add(to)
        incoming[to].add(from)
    }
    for (i in usable.indices) for (j in i + 1 until usable.size) {
        val gap = polygonDistance(usable[i].footprint, usable[j].footprint)
        val dy = usable[j].yMm - usable[i].yMm
        if (jumpAllowed(dy, gap, params)) connect(i, j)
        if (jumpAllowed(-dy, gap, params)) connect(j, i)
    }
    val up = visit(usable.indices.filter { groundTo(usable[it], params) }, outgoing)
    val down = visit(usable.indices.filter { platformToGround(usable[it], params) }, incoming)
    val trip = up intersect down
    val areas = usable.map { area(it.footprint) }
    val total = areas.sum()
    val reachable = trip.sumOf { areas[it] }
    val ratio = if (total > 0) reachable / total else 0.0

    // Cohesion considers platform-to-platform links only, after intersecting both searches.
    val neighbors = Array(usable.size) { i ->
        (outgoing[i] + incoming[i]).filterTo(mutableListOf()) { it in trip }
    }
    val pending = trip.toMutableSet()
    var largest = 0.0
    while (pending.isNotEmpty()) {
        val component = visit(listOf(pending.first()), neighbors)
        pending.removeAll(component)
        largest = maxOf(largest, component.sumOf { areas[it] })
    }
    val cohesion = if (reachable > 0) largest / reachable else 0.0
    val coverage = if (model.floorAreaMm2 > 0) total / model.floorAreaMm2 else 0.0
    val raw = 25 * (0.45 * ratio + 0.20 * cohesion +
        0.35 * minOf(coverage / params.coverTargetRatio, 1.0))
    val ids = trip.mapTo(mutableSetOf()) { usable[it].id }
    val high = usable.filter { it.yMm > 1200 && it.id !in ids }.map { it.id }
    val unsafe = model.platforms.filter { it.walkable && !it.safe }.map { it.id }
    var score = raw
    if (high.isNotEmpty()) score -= 4
    if (total > 0 && ratio < 0.2) score -= 3
    if (usable.firstOrNull { it.note == "window_sill" }?.let { it.id !in ids } == true) score -= 3
    if (unsafe.isNotEmpty()) score -= 4
    val blocked = model.platforms.filter { it.walkable && it.clearanceMm != null && it.clearanceMm < params.minClearanceMm }
    score -= minOf(4.0, blocked.size * 2.0)
    return VerticalResult(score.coerceIn(0.0, 25.0), raw, total, reachable, ratio, cohesion,
        coverage, ids, high, unsafe,
        model.platforms.filter { it.walkable && it.safe && it.clearanceMm == null }.map { it.id },
        if (model.floorAreaMm2 > 0) combine(params.evidence, *usable.map { it.evidence }.toTypedArray())
        else Evidence.E4_UNKNOWN,
        model.platforms.size > 60, blocked.map { it.id })
}
