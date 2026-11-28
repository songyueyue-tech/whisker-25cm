package com.whisker25cm.core.geom

import com.whisker25cm.core.model.*
import kotlin.math.ceil
import kotlin.math.floor

data class Grid(val cellMm: Double, val cols: Int, val rows: Int,
    val originX: Double, val originZ: Double, val free: BooleanArray,
    val maxX: Double = originX + cols * cellMm, val maxZ: Double = originZ + rows * cellMm) {
    fun indexOf(p: Vec2): Int {
        if (p.x < originX || p.z < originZ || p.x >= maxX || p.z >= maxZ) return -1
        return floor((p.z - originZ) / cellMm).toInt() * cols + floor((p.x - originX) / cellMm).toInt()
    }

    fun cellCenter(i: Int) = Vec2(originX + (i % cols + 0.5) * cellMm,
        originZ + (i / cols + 0.5) * cellMm)
}

fun buildGrid(model: RoomModel, cellMm: Double = 50.0): Grid {
    require(cellMm.isFinite() && cellMm > 0)
    val vertices = model.zones.flatMap { it.polygon }
    if (vertices.isEmpty()) return Grid(cellMm, 0, 0, 0.0, 0.0, BooleanArray(0))
    val x = vertices.minOf { it.x }
    val z = vertices.minOf { it.z }
    val maxX = vertices.maxOf { it.x }
    val maxZ = vertices.maxOf { it.z }
    val cols = ceil((maxX - x) / cellMm).toInt()
    val rows = ceil((maxZ - z) / cellMm).toInt()
    val grid = Grid(cellMm, cols, rows, x, z, BooleanArray(Math.multiplyExact(cols, rows)), maxX, maxZ)
    for (i in grid.free.indices) {
        val center = grid.cellCenter(i)
        grid.free[i] = model.zones.any { contains(it.polygon, center) }
    }
    val doors = model.zones.flatMap { it.doors }.distinct().filter { it.normallyOpen }
    for (zone in model.zones) for (point in samplePolygon(zone.polygon, cellMm)) {
        val i = grid.indexOf(point)
        if (i >= 0 && doors.none { distance(it.center, point) <= it.widthMm / 2 }) grid.free[i] = false
    }
    return grid
}

fun reachableWithinMm(grid: Grid, start: Vec2, budgetMm: Double): BooleanArray {
    val result = BooleanArray(grid.free.size)
    val first = grid.indexOf(start)
    if (first < 0 || budgetMm < 0) return result
    result[first] = true
    if (!grid.free[first]) return result
    val queue = ArrayDeque<Int>()
    queue.add(first)
    fun visit(i: Int) {
        if (grid.free[i] && !result[i]) {
            result[i] = true
            queue.addLast(i)
        }
    }
    var depth = 0
    while (queue.isNotEmpty() && (depth + 1) * grid.cellMm <= budgetMm) {
        repeat(queue.size) {
            val i = queue.removeFirst()
            if (i % grid.cols > 0) visit(i - 1)
            if (i % grid.cols + 1 < grid.cols) visit(i + 1)
            if (i >= grid.cols) visit(i - grid.cols)
            if (i + grid.cols < result.size) visit(i + grid.cols)
        }
        depth++
    }
    return result
}

fun buildHotZoneGrid(flows: List<HumanFlow>, grid: Grid): BooleanArray {
    val hot = BooleanArray(grid.free.size)
    for (flow in flows.filter { it.tripsPerHour > 2 }) {
        for ((a,b) in flow.polyline.zipWithNext()) {
            val dx = b.x - a.x
            val dz = b.z - a.z
            val squared = dx * dx + dz * dz
            if (squared == 0.0) continue
            for (i in hot.indices) {
                val p = grid.cellCenter(i)
                val t = ((p.x - a.x) * dx + (p.z - a.z) * dz) / squared
                if (t in 0.0..1.0 && distance(p, Vec2(a.x + t * dx, a.z + t * dz)) <= flow.corridorWidthMm / 2)
                    hot[i] = true
            }
        }
    }
    return hot
}
