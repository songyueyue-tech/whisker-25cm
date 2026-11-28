package com.whisker25cm.core.report

import com.whisker25cm.core.geom.contains
import com.whisker25cm.core.geom.interiorsOverlap
import com.whisker25cm.core.model.*

private fun RoomModel.matchingSources(p: Prescription.MoveResource) =
    resources.filter { it.type == p.type && (p.from == null || it.pos == p.from) }

fun validatePrescription(model: RoomModel, p: Prescription): List<PrescriptionBlocker> = buildList {
    val source = if (p is Prescription.MoveResource) {
        val matches = model.matchingSources(p)
        matches.singleOrNull() ?: run {
            add(if (matches.isEmpty()) PrescriptionBlocker.SourceNotFound(p.type)
                else PrescriptionBlocker.SourceAmbiguous(p.type, matches.size))
            return@buildList
        }
    } else null
    val points = when (p) {
        is Prescription.MoveResource -> listOf(p.to)
        is Prescription.AddRefuge -> listOf(p.refuge.pos)
        is Prescription.AddPlatform -> p.platform.footprint
    }
    val targetId = when (p) {
        is Prescription.MoveResource -> p.toZoneId
        is Prescription.AddRefuge -> p.refuge.zoneId
        is Prescription.AddPlatform -> null
    }
    val zones = model.zones.filter { targetId == null || it.id == targetId }
    if (points.isEmpty() || points.any { pt -> zones.none { contains(it.polygon, pt) } })
        add(PrescriptionBlocker.OutOfRoom)
    for (existing in model.platforms.filter { it.walkable }) {
        val overlaps = if (p is Prescription.AddPlatform)
            interiorsOverlap(existing.footprint, p.platform.footprint)
        else contains(existing.footprint, points.single())
        if (overlaps) add(PrescriptionBlocker.OverlapsPlatform(existing.id))
    }
    if (source != null && source.zoneId != targetId) {
        val zone = zones.singleOrNull()
        if (zone != null && points.all { contains(zone.polygon, it) } &&
            zone.doors.none { it.normallyOpen && it.widthMm >= 200.0 })
            add(PrescriptionBlocker.ClosedDoor(zone.id))
    }
}

fun applyPrescription(model: RoomModel, p: Prescription): RoomModel {
    require(validatePrescription(model, p).isEmpty()) { "处方未通过位置或门状态校验" }
    return when (p) {
        is Prescription.MoveResource -> {
            val source = requireNotNull(model.matchingSources(p).singleOrNull())
            model.copy(resources = model.resources.map {
                if (it === source) it.copy(pos = p.to, zoneId = p.toZoneId) else it
            })
        }
        is Prescription.AddPlatform -> {
            require(model.platforms.none { it.id == p.platform.id } && p.platform.id != "ground")
            model.copy(platforms = model.platforms + p.platform)
        }
        is Prescription.AddRefuge -> {
            require(model.refuges.none { it.id == p.refuge.id })
            model.copy(refuges = model.refuges + p.refuge)
        }
    }
}
