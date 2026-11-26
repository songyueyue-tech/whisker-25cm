package com.whisker25cm.core.metrics

import com.whisker25cm.core.geom.distance
import com.whisker25cm.core.model.*

fun computeSensory(model: RoomModel, params: JumpParams): DimensionResult {
    val noise = model.sources.filter { it.type == SourceType.NOISE }
    if (noise.isEmpty()) return DimensionResult(null, Evidence.E4_UNKNOWN, message = "请标注家中噪声源的位置")
    val issues = model.resources.mapNotNull { point ->
        val source = noise.firstOrNull { distance(it.pos, point.pos) < params.noiseRadiusMm }
            ?: return@mapNotNull null
        Issue("${source.label} 距 ${point.type} 过近", if (point.type == ResourceType.REST) 3.0 else 1.5,
            combine(source.evidence, point.evidence, Evidence.E3_DEFAULT))
    }
    val evidence = combine(Evidence.E3_DEFAULT, *noise.map { it.evidence }.toTypedArray(),
        *model.resources.map { it.evidence }.toTypedArray())
    return DimensionResult(15.0 - minOf(6.0, issues.sumOf { it.deduction ?: 0.0 }), evidence, issues)
}
