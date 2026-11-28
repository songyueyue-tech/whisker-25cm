package com.whisker25cm.core.geom

import com.whisker25cm.core.model.Vec2
import kotlin.math.abs
import kotlin.math.hypot

fun area(poly: List<Vec2>): Double = abs(poly.indices.sumOf { i ->
    val a = poly[i]
    val b = poly[(i + 1) % poly.size]
    a.x * b.z - b.x * a.z
}) / 2.0

private fun cross(a: Vec2, b: Vec2, p: Vec2) =
    (b.x - a.x) * (p.z - a.z) - (b.z - a.z) * (p.x - a.x)

private fun onSegment(a: Vec2, b: Vec2, p: Vec2) =
    cross(a, b, p) == 0.0 && p.x in minOf(a.x,b.x)..maxOf(a.x,b.x) &&
        p.z in minOf(a.z,b.z)..maxOf(a.z,b.z)

fun contains(poly: List<Vec2>, p: Vec2): Boolean {
    var inside = false
    for (i in poly.indices) {
        val a = poly[i]
        val b = poly[(i + 1) % poly.size]
        if (onSegment(a, b, p)) return true
        if ((a.z > p.z) != (b.z > p.z) &&
            p.x < a.x + (p.z - a.z) * (b.x - a.x) / (b.z - a.z)) inside = !inside
    }
    return inside
}

// Between consecutive vertex x coordinates a vertical cut through a simple polygon
// consists of alternating entry/exit pairs. Boundary-only contact has zero width.
private fun crossingsAt(poly: List<Vec2>, x: Double): List<Double> =
    poly.indices.mapNotNull { i ->
        val a = poly[i]
        val b = poly[(i + 1) % poly.size]
        if ((a.x > x) == (b.x > x)) null else a.z + (x - a.x) * (b.z - a.z) / (b.x - a.x)
    }.sorted()

fun interiorsOverlap(a: List<Vec2>, b: List<Vec2>): Boolean {
    if (a.size < 3 || b.size < 3) return false
    // Crossing edges can form an intersection narrower than any vertex-to-vertex slab.
    for (i in a.indices) for (j in b.indices) {
        val start = a[i]
        val end = a[(i + 1) % a.size]
        val other = b[j]
        val next = b[(j + 1) % b.size]
        if (cross(start, end, other) * cross(start, end, next) < 0.0 &&
            cross(other, next, start) * cross(other, next, end) < 0.0) return true
    }
    val cuts = (a + b).map { it.x }.distinct().sorted()
    return cuts.zipWithNext().any { (left, right) ->
        val x = (left + right) / 2
        val first = crossingsAt(a, x)
        val second = crossingsAt(b, x)
        first.indices.step(2).any { i -> second.indices.step(2).any { j ->
            maxOf(first[i], second[j]) < minOf(first[i + 1], second[j + 1])
        } }
    }
}

private fun distanceToSegment(p: Vec2, a: Vec2, b: Vec2): Double {
    val dx = b.x - a.x
    val dz = b.z - a.z
    val squared = dx * dx + dz * dz
    if (squared == 0.0) return hypot(p.x - a.x, p.z - a.z)
    val t = (((p.x - a.x) * dx + (p.z - a.z) * dz) / squared).coerceIn(0.0, 1.0)
    return hypot(p.x - a.x - t * dx, p.z - a.z - t * dz)
}

fun polygonDistance(a: List<Vec2>, b: List<Vec2>): Double {
    require(a.size >= 3 && b.size >= 3) { "A footprint needs at least three vertices" }
    if (contains(a, b.first()) || contains(b, a.first())) return 0.0
    var shortest = Double.POSITIVE_INFINITY
    for (i in a.indices) {
        val start = a[i]
        val end = a[(i + 1) % a.size]
        for (j in b.indices) {
            val other = b[j]
            val next = b[(j + 1) % b.size]
            if (cross(start, end, other) * cross(start, end, next) < 0.0 &&
                cross(other, next, start) * cross(other, next, end) < 0.0) return 0.0
            shortest = minOf(shortest, distanceToSegment(other, start, end),
                distanceToSegment(start, other, next))
        }
    }
    return shortest
}

fun distanceToPolyline(p: Vec2, line: List<Vec2>): Double = when (line.size) {
    0 -> Double.POSITIVE_INFINITY
    1 -> distance(p, line.first())
    else -> (1 until line.size).minOf { distanceToSegment(p, line[it - 1], line[it]) }
}
