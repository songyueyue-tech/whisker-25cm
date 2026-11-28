package com.whisker25cm.core

import com.whisker25cm.core.model.*

internal fun rectangle(x: Double, z: Double, width: Double, depth: Double) =
    listOf(Vec2(x,z), Vec2(x+width,z), Vec2(x+width,z+depth), Vec2(x,z+depth))

internal fun platform(id: String, y: Double) =
    Platform(id, rectangle(1000.0,1000.0,1200.0,500.0), y)

internal fun room(platforms: List<Platform> = emptyList()) =
    RoomModel("sample", 25_000_000.0, emptyList(), platforms, emptyList(),
        emptyList(), emptyList(), CatProfile(BodyPreset.ADULT))

internal fun oneCabinet(y: Double, clearanceMm: Double? = null) =
    room(listOf(platform("cab_1", y).copy(clearanceMm = clearanceMm)))

internal fun twoAdjacentCabinets() = room(listOf(platform("cab_1", 2000.0),
    Platform("cab_2", rectangle(2200.0,1000.0,1200.0,500.0), 2000.0)))

internal operator fun RoomModel.plus(platform: Platform) = copy(platforms = platforms + platform)

internal fun stepA() = Platform("step_a", rectangle(1000.0,1600.0,600.0,300.0), 600.0)
internal fun stepB() = Platform("step_b", rectangle(1000.0,1900.0,600.0,300.0), 1300.0)

internal fun modelWithSill(yMm: Double, evidence: Evidence) =
    room(listOf(platform("sill", yMm).copy(note = "window_sill", evidence = evidence)))

internal fun Double?.unwrap() = requireNotNull(this)

internal fun refuge() = Refuge("nest", Vec2(600.0,600.0), "store", true, 2, 0.5)
internal fun openCorner() = refuge().copy(hasCeiling = false)
internal fun storeRoom() = room().copy(
    zones = listOf(Zone("store", rectangle(0.0,0.0,1800.0,2000.0),
        listOf(Door(Vec2(900.0,0.0),800.0)), ZoneRole.STORAGE)),
    refuges = listOf(refuge())
)
internal fun windowOpenable() = WindowOpening("window", "store", Vec2(0.0,0.0),
    Vec2(900.0,0.0), 1050.0, evidence = Evidence.E1_MEASURED)
internal fun wardrobeDoor() = CabinetDoor("wardrobe", Vec2(2000.0,600.0),450.0,0.0,90.0)
internal fun modelWithoutObstacles() = room()
internal fun modelWithStepAt(center: Vec2) = room() + Platform("step_1",
    rectangle(center.x-300.0,center.z-150.0,600.0,300.0),400.0)
internal fun resource(type: ResourceType, x: Double, z: Double, zone: String = "living") =
    ResourcePoint(type, Vec2(x,z), zone, Evidence.E1_MEASURED)

internal fun walledRooms(): RoomModel {
    val door = Door(Vec2(3900.0,2000.0),400.0)
    val zones = listOf(Zone("lower",rectangle(0.0,0.0,4000.0,2000.0),listOf(door)),
        Zone("upper",rectangle(0.0,2000.0,4000.0,2000.0),listOf(door)))
    return room().copy(zones=zones, floorAreaMm2=16_000_000.0)
}

internal fun mWithHotPath(wall: Boolean = false): RoomModel {
    val open = Zone("open",rectangle(0.0,0.0,4000.0,4000.0),emptyList())
    val model = if (wall) walledRooms() else room().copy(zones=listOf(open),floorAreaMm2=16_000_000.0)
    val flow = HumanFlow("entry",listOf(Vec2(0.0,1000.0),Vec2(2000.0,1000.0)),1000.0,6.0,Evidence.E2_OBSERVED)
    return model.copy(humanFlows=listOf(flow))
}

internal fun straightPath(lengthMm: Double) = com.whisker25cm.core.geom.sampleSegment(
    Vec2(0.0,1000.0), Vec2(lengthMm,1000.0), 200.0)
