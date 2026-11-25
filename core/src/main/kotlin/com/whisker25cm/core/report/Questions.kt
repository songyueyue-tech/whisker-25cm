package com.whisker25cm.core.report

import com.whisker25cm.core.metrics.VerticalResult
import com.whisker25cm.core.metrics.combine
import com.whisker25cm.core.model.*
import kotlin.math.abs

data class Answer(val text: String, val evidence: Evidence, val observationTask: String?)
data class RouteNode(val platformId: String, val yMm: Double, val evidence: Evidence)
data class Step(val fromId: String, val toId: String, val deltaMm: Double)

private fun unknown(task: String) = Answer("待观察", Evidence.E4_UNKNOWN, task)

private fun answer(text: String, evidence: Evidence): Answer =
    if (evidence == Evidence.E3_DEFAULT) Answer("按当前参数，预计" + text, evidence,
        "请记录猫日常自愿上下平台的高度，校准跳跃阈值") else Answer(text, evidence, null)

fun q1WindowRoundTrip(model: RoomModel, v: VerticalResult, params: JumpParams): Answer {
    val sill = model.platforms.firstOrNull { it.note == "window_sill" }
        ?: return unknown("请在空间中标注窗台位置")
    if (sill.evidence == Evidence.E4_UNKNOWN) return unknown("请测量窗台离地高度与进深")
    val evidence = combine(sill.evidence, params.evidence)
    if (evidence == Evidence.E4_UNKNOWN) return unknown("请补充跳跃阈值")
    val ok = sill.id in v.tripIds
    val text = when {
        !ok -> "不能往返"
        evidence == Evidence.E3_DEFAULT -> "可往返"
        else -> "能往返"
    }
    return answer(text, evidence)
}

fun q2MaxSingleStep(route: List<RouteNode>, params: JumpParams): Answer {
    if (route.size < 2) return unknown("请先生成一条从地面出发的动线")
    require(route.first().platformId == "ground" && route.first().yMm == 0.0)
    val evidence = combine(params.evidence, *route.map { it.evidence }.toTypedArray())
    if (evidence == Evidence.E4_UNKNOWN) return unknown("请补充路线节点的高度与跳跃阈值")
    val steps = route.zipWithNext { a, b -> Step(a.platformId, b.platformId, b.yMm - a.yMm) }
    val worst = steps.maxBy { abs(it.deltaMm) }
    val height = abs(worst.deltaMm)
    val limit = if (worst.deltaMm >= 0) params.maxUpMm else params.maxDownMm
    val endpoints = "（${worst.fromId} → ${worst.toId}）"
    val text = if (height > limit)
        "最大单步 ${height.toInt()} mm$endpoints，超出当前阈值 ${limit.toInt()} mm，这一步会失败"
    else "最大单步高差 ${height.toInt()} mm$endpoints"
    return answer(text, evidence)
}
