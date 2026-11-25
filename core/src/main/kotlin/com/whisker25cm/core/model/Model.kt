package com.whisker25cm.core.model

enum class Evidence { E1_MEASURED, E2_OBSERVED, E3_DEFAULT, E4_UNKNOWN }

data class Vec2(val x: Double, val z: Double)

data class Platform(
    val id: String,
    val footprint: List<Vec2>,
    val yMm: Double,
    val walkable: Boolean = true,
    val safe: Boolean = true,
    val evidence: Evidence = Evidence.E1_MEASURED,
    val note: String? = null,
    /** 平台面到上方最近障碍的垂直净空。null = 未标注（E4），见 §4.6 */
    val clearanceMm: Double? = null
)

data class Zone(
    val id: String,
    val polygon: List<Vec2>,
    val doors: List<Door>            // 门洞，用于逃逸路径与连通判定
)

data class Door(
    val center: Vec2,
    val widthMm: Double
)

enum class ResourceType { FOOD, WATER, LITTER, REST }

data class ResourcePoint(
    val type: ResourceType,
    val pos: Vec2,
    val zoneId: String,
    val evidence: Evidence
)

enum class SourceType { NOISE, STRONG_LIGHT, ODOR }

data class SourcePoint(
    val type: SourceType,
    val label: String,
    val pos: Vec2,
    val evidence: Evidence
)

data class HumanFlow(
    val id: String,
    val polyline: List<Vec2>,
    val corridorWidthMm: Double,
    val tripsPerHour: Double,
    val evidence: Evidence
)

data class CatProfile(
    val preset: BodyPreset,          // KITTEN / ADULT / SENIOR
    val count: Int = 1,
    val evidence: Evidence = Evidence.E2_OBSERVED
)

enum class BodyPreset { KITTEN, ADULT, SENIOR }

data class RoomModel(
    val id: String,
    val floorAreaMm2: Double,
    val zones: List<Zone>,
    val platforms: List<Platform>,
    val resources: List<ResourcePoint>,
    val sources: List<SourcePoint>,
    val humanFlows: List<HumanFlow>,
    val cat: CatProfile
)
