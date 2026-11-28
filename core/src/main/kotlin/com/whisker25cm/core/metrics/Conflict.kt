package com.whisker25cm.core.metrics

import com.whisker25cm.core.geom.*
import com.whisker25cm.core.model.*

fun resourceOnHumanFlow(model: RoomModel): Boolean = model.resources.any { resource ->
    model.humanFlows.any { distanceToPolyline(resource.pos, it.polyline) < 300.0 }
}

fun litterPathCrossesKitchenOrEntry(model: RoomModel): Boolean {
    val litter = model.resources.filter { it.type == ResourceType.LITTER }
    val zones = model.zones.filter { it.role == ZoneRole.KITCHEN || it.role == ZoneRole.ENTRY }
    if (zones.isEmpty() || litter.isEmpty()) return false
    return model.resources.filter { it.type == ResourceType.REST }.any { rest ->
        val nearest = litter.minBy { distance(rest.pos, it.pos) }
        sampleSegment(rest.pos, nearest.pos, 100.0).any { p -> zones.any { contains(it.polygon, p) } }
    }
}

fun computeConflict(model: RoomModel, catPath: List<Vec2>, refuges: List<Refuge>,
    params: JumpParams, cellMm: Double = 50.0): DimensionResult {
    val grid = buildGrid(model, cellMm)
    val hot = buildHotZoneGrid(model.humanFlows, grid)
    val shelters = refuges.filter(::isRefuge)
    val evidence = combine(params.evidence, *model.humanFlows.map { it.evidence }.toTypedArray())
    val issues = mutableListOf<Issue>()
    var length = 0.0
    var weighted = 0.0
    for ((a,b) in catPath.zipWithNext()) {
        val segment = distance(a,b)
        if (segment == 0.0) continue
        length += segment
        val mid = midpoint(a,b)
        val cell = grid.indexOf(mid)
        if (cell < 0 || !hot[cell]) continue
        val candidates = shelters.filter { distance(it.pos, mid) <= params.refugeEscapeMm }
        val sheltered = if (!grid.free[cell] || candidates.isEmpty()) false else {
            val reach = reachableWithinMm(grid, mid, params.refugeEscapeMm)
            candidates.any { refuge ->
                val i = grid.indexOf(refuge.pos)
                i >= 0 && reach[i]
            }
        }
        if (sheltered) weighted += segment else {
            weighted += segment * params.exposedWeight
            issues += Issue("猫在 (${mid.x.toInt()}, ${mid.z.toInt()}) 穿过人流，附近没有可达藏身点", null, evidence)
        }
    }
    val ratio = if (length > 0) (weighted / length).coerceAtMost(1.0) else 0.0
    var score = 20.0 * (1.0 - ratio)
    if (resourceOnHumanFlow(model)) {
        score -= 4.0
        issues += Issue("资源点位于人的动线上", 4.0, evidence)
    }
    if (litterPathCrossesKitchenOrEntry(model)) {
        score -= 3.0
        issues += Issue("休息点至砂盆的直线路径经过厨房或玄关", 3.0, evidence)
    }
    return DimensionResult(score.coerceIn(0.0,20.0), evidence, issues)
}
