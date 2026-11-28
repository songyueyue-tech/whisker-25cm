package com.whisker25cm.core.report

import com.whisker25cm.core.metrics.DimensionResult
import com.whisker25cm.core.metrics.VerticalResult
import com.whisker25cm.core.metrics.round1

enum class Grade { A, B, C, D }

data class TotalResult(val total: Double?, val scoreOnEvaluated: Double, val evaluatedMax: Double,
    val complete: Boolean, val missing: List<String>, val grade: Grade?)

fun gradeOf(roundedTotal: Double): Grade = when {
    roundedTotal >= 85 -> Grade.A
    roundedTotal >= 70 -> Grade.B
    roundedTotal >= 55 -> Grade.C
    else -> Grade.D
}

fun aggregate(d1: VerticalResult, d2: DimensionResult, d3: DimensionResult,
    d4: DimensionResult, d5: DimensionResult): TotalResult {
    val dimensions = listOf(Triple("垂直领地",25.0,d1.score),Triple("资源分离",20.0,d2.score),
        Triple("藏身与逃逸",20.0,d3.score),Triple("人猫冲突",20.0,d4.score),Triple("感知负荷",15.0,d5.score))
    var sum = 0.0
    var maximum = 0.0
    val missing = mutableListOf<String>()
    for ((name, max, score) in dimensions) {
        if (score == null) missing.add(name) else {
            sum += score.coerceIn(0.0,max)
            maximum += max
        }
    }
    val total = sum.takeIf { missing.isEmpty() }
    return TotalResult(total, sum, maximum, missing.isEmpty(), missing, total?.let { gradeOf(round1(it)) })
}
