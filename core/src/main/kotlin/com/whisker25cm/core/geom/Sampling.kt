package com.whisker25cm.core.geom

import com.whisker25cm.core.model.Vec2
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot

fun distance(a: Vec2, b: Vec2) = hypot(a.x - b.x, a.z - b.z)
fun midpoint(a: Vec2, b: Vec2) = Vec2((a.x + b.x) / 2, (a.z + b.z) / 2)

fun sampleSegment(from: Vec2, to: Vec2, stepMm: Double): List<Vec2> {
    require(stepMm.isFinite() && stepMm > 0)
    if (from == to) return listOf(from)
    val count = ceil(distance(from, to) / stepMm).toInt()
    return List(count + 1) { i ->
        if (i == count) to else {
            val t = i.toDouble() / count
            Vec2(from.x + t * (to.x - from.x), from.z + t * (to.z - from.z))
        }
    }
}

fun samplePolygon(poly: List<Vec2>, stepMm: Double): List<Vec2> {
    if (poly.size <= 1) return poly.toList()
    return poly.indices.flatMap { i ->
        sampleSegment(poly[i], poly[(i + 1) % poly.size], stepMm).dropLast(1)
    }
}

fun angleOf(from: Vec2, to: Vec2): Double =
    (Math.toDegrees(atan2(to.z - from.z, to.x - from.x)) + 360.0) % 360.0
