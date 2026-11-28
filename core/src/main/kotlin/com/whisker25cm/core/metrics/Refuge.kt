package com.whisker25cm.core.metrics

import com.whisker25cm.core.model.*
import kotlin.math.ceil

fun isRefuge(r: Refuge) = r.hasCeiling && r.enclosedSides >= 2 && r.sightOcclusion >= 0.5

private fun Zone.escapeDoors() = doors.count { it.normallyOpen && it.widthMm >= 200.0 }

fun escapeCount(r: Refuge, model: RoomModel) = model.zones.single { it.id == r.zoneId }.escapeDoors()

fun computeRefuge(model: RoomModel, params: JumpParams): DimensionResult {
    val shelters = model.refuges.filter(::isRefuge)
    if (model.refuges.isEmpty() && !model.refugesChecked)
        return DimensionResult(null, Evidence.E4_UNKNOWN, message = "待观察：请清点并标注藏身点")
    if (shelters.isEmpty()) return DimensionResult(0.0, combine(Evidence.E2_OBSERVED, params.evidence),
        message = "未发现合格藏身点")
    val issues = mutableListOf<Issue>()
    for (shelter in shelters) {
        val exits = escapeCount(shelter, model)
        if (exits <= 1) issues += Issue("${shelter.id} 有 ${exits} 条逃逸路径",
            if (exits == 0) 5.0 else 2.0, shelter.evidence)
    }
    val deadEnds = model.zones.filter { it.escapeDoors() == 1 }
    if (deadEnds.isNotEmpty()) issues += Issue("单出口分区：" + deadEnds.joinToString { it.id },
        minOf(deadEnds.size * 3.0, 6.0), Evidence.E2_OBSERVED)
    if (shelters.size < ceil(model.floorAreaMm2 / params.refugeDensityMm2))
        issues += Issue("藏身点密度不足", 4.0, params.evidence)
    return DimensionResult((20.0 - issues.sumOf { it.deduction ?: 0.0 }).coerceAtLeast(0.0),
        combine(params.evidence, *shelters.map { it.evidence }.toTypedArray()), issues)
}
