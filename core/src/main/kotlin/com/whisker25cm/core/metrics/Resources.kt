package com.whisker25cm.core.metrics

import com.whisker25cm.core.geom.distance
import com.whisker25cm.core.model.*
import kotlin.math.roundToLong

internal fun nearestPair(a: List<ResourcePoint>, b: List<ResourcePoint>): Triple<ResourcePoint, ResourcePoint, Double>? {
    var nearest: Triple<ResourcePoint, ResourcePoint, Double>? = null
    for (from in a) for (to in b) {
        val gap = distance(from.pos, to.pos)
        if (nearest == null || gap < nearest.third) nearest = Triple(from, to, gap)
    }
    return nearest
}

fun computeResources(model: RoomModel, params: JumpParams): DimensionResult {
    val points = model.resources.filter { it.type != ResourceType.REST }
    if (points.isEmpty()) return DimensionResult(null, Evidence.E4_UNKNOWN, message = "请标注食盆、水碗和砂盆")
    val evidence = combine(params.evidence, *points.map { it.evidence }.toTypedArray())
    val foods = points.filter { it.type == ResourceType.FOOD }
    val litter = points.filter { it.type == ResourceType.LITTER }
    val water = points.filter { it.type == ResourceType.WATER }
    val issues = mutableListOf<Issue>()
    if (foods.any { food -> litter.any { it.zoneId == food.zoneId } })
        issues += Issue("食盆与砂盆在同一房间", 6.0, evidence)
    fun checkGap(others: List<ResourcePoint>, limit: Double, deduction: Double, label: String) {
        val (from, to, gap) = nearestPair(foods, others) ?: return
        issues += Issue("${label}距离 ${gap.roundToLong()} mm，建议 ≥ ${limit.roundToLong()} mm",
            if (gap < limit) deduction else 0.0, combine(params.evidence, from.evidence, to.evidence))
    }
    checkGap(litter, params.foodLitterMinMm, 4.0, "食砂")
    checkGap(water, params.foodWaterMinMm, 3.0, "食水")
    val missing = model.cat.count - litter.size
    if (missing > 0) issues += Issue("砂盆缺少 ${missing} 个", minOf(8.0, 4.0 * missing), model.cat.evidence)
    if (missing == 0) issues += Issue("可增设一个备用砂盆", null, model.cat.evidence)
    return DimensionResult((20.0 - issues.sumOf { it.deduction ?: 0.0 }).coerceAtLeast(0.0), evidence, issues)
}
