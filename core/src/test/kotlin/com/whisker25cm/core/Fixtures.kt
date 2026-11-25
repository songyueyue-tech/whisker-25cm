package com.whisker25cm.core

import com.whisker25cm.core.model.*

internal fun rectangle(x: Double, z: Double, width: Double, depth: Double) =
    listOf(Vec2(x,z), Vec2(x+width,z), Vec2(x+width,z+depth), Vec2(x,z+depth))

internal fun platform(id: String, y: Double) =
    Platform(id, rectangle(1000.0,1000.0,1200.0,500.0), y)

internal fun room(platforms: List<Platform> = emptyList()) =
    RoomModel("sample", 25_000_000.0, emptyList(), platforms, emptyList(),
        emptyList(), emptyList(), CatProfile(BodyPreset.ADULT))

internal fun oneCabinet(y: Double) = room(listOf(platform("cab_1", y)))

internal fun twoAdjacentCabinets() = room(listOf(platform("cab_1", 2000.0),
    Platform("cab_2", rectangle(2200.0,1000.0,1200.0,500.0), 2000.0)))

internal operator fun RoomModel.plus(platform: Platform) = copy(platforms = platforms + platform)

internal fun stepA() = Platform("step_a", rectangle(1000.0,1600.0,600.0,300.0), 600.0)
internal fun stepB() = Platform("step_b", rectangle(1000.0,1900.0,600.0,300.0), 1300.0)

internal fun modelWithSill(yMm: Double, evidence: Evidence) =
    room(listOf(platform("sill", yMm).copy(note = "window_sill", evidence = evidence)))
