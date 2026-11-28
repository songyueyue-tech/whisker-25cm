package com.whisker25cm.core.report

import com.whisker25cm.core.geom.*
import com.whisker25cm.core.metrics.combine
import com.whisker25cm.core.model.*
import kotlin.math.abs

enum class DoorStatus { FULL, TIGHT, BLOCKED, NOT_APPLICABLE }

data class DoorResult(val clearOpeningDeg: Double, val status: DoorStatus, val blockerId: String?,
    val evidence: Evidence, val observationTask: String?)
data class DoorParams(val fullOpenDeg: Double = 90.0, val usableDeg: Double = 60.0)

fun doorOpening(door: CabinetDoor, model: RoomModel, p: DoorParams = DoorParams()): DoorResult {
    if (door.side == SwingSide.UP_OVER)
        return DoorResult(180.0, DoorStatus.NOT_APPLICABLE, null, door.evidence, null)
    // Use the minor arc between the two bearings, including rotations across zero.
    val sweep = ((door.openDirDeg - door.closedDirDeg) % 360 + 540) % 360 - 180
    var opening = abs(sweep)
    var blocker: String? = null
    var evidence = door.evidence
    fun inspect(id: String, point: Vec2, source: Evidence) {
        if (distance(door.hinge, point) > door.leafWidthMm) return
        val bearing = angleOf(door.hinge, point) - door.closedDirDeg
        val delta = if (sweep >= 0) bearing else -bearing
        val reach = if (point == door.hinge) 0.0 else ((delta % 360) + 360) % 360
        if (reach < opening) {
            opening = reach
            blocker = id
            evidence = combine(door.evidence, source)
        }
    }
    for (platform in model.platforms.filter { it.walkable }) {
        if (contains(platform.footprint, door.hinge)) inspect(platform.id, door.hinge, platform.evidence)
        for (point in samplePolygon(platform.footprint, 20.0)) inspect(platform.id, point, platform.evidence)
    }
    for (point in model.resources) inspect("res:${point.type}@${point.zoneId}", point.pos, point.evidence)
    val status = when {
        blocker == null || opening >= p.fullOpenDeg -> DoorStatus.FULL
        opening >= p.usableDeg -> DoorStatus.TIGHT
        else -> DoorStatus.BLOCKED
    }
    return DoorResult(opening, status, blocker.takeUnless { status == DoorStatus.FULL }, evidence,
        if (blocker != null && evidence == Evidence.E4_UNKNOWN) "请核对柜门与障碍的位置" else null)
}
