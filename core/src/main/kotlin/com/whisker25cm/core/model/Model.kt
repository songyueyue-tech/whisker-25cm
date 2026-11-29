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
    val doors: List<Door>,           // 门洞，用于逃逸路径与连通判定
    /** 分区用途（v1.7）。只在"砂盆是否要穿过厨房/玄关"这一条规则里用，见 §7.2 */
    val role: ZoneRole = ZoneRole.OTHER
)

enum class ZoneRole { LIVING, KITCHEN, BEDROOM, BATH, ENTRY, STORAGE, OTHER }

data class Door(
    val center: Vec2,
    val widthMm: Double,
    /** 平时是否常开（v1.7）。常闭门既不算逃逸路径（§6），也不能承载跨房间处方（§5.4） */
    val normallyOpen: Boolean = true
)

/**
 * 窗洞（v1.7）。只服务于「未封窗」安全警告（§9.6），不参与任何评分。
 * evidence 默认 E4：没看过就不能断言"没封窗"，见 §9.6。
 */
data class WindowOpening(
    val id: String,
    val zoneId: String,
    val from: Vec2,
    val to: Vec2,
    val sillYMm: Double,
    /** 能否打开：推拉/平开/上悬 = true，固定扇 = false */
    val openable: Boolean = true,
    /** 是否有纱窗或防护网 */
    val hasScreen: Boolean = false,
    val evidence: Evidence = Evidence.E4_UNKNOWN
)

/** 处方（v1.7）。本轮只做"给定处方能否成立 + 施加后重算"，不做候选搜索，见 §5.4 */
sealed interface Prescription {
    data class MoveResource(val type: ResourceType, val to: Vec2, val toZoneId: String,
        val from: Vec2? = null) : Prescription
    data class AddPlatform(val platform: Platform) : Prescription
    data class AddRefuge(val refuge: Refuge) : Prescription
}

sealed interface PrescriptionBlocker {
    data class SourceNotFound(val type: ResourceType) : PrescriptionBlocker
    data class SourceAmbiguous(val type: ResourceType, val count: Int) : PrescriptionBlocker
    /** 目标分区没有任何常开门洞 —— 处方等于没说 */
    data class ClosedDoor(val zoneId: String) : PrescriptionBlocker {
        val alternatives: List<String> get() = listOf("保持这扇门常开", "在门上开一个猫门")
    }
    /** 目标点压在实体家具轮廓内 */
    data class OverlapsPlatform(val platformId: String) : PrescriptionBlocker
    data object OutOfRoom : PrescriptionBlocker
}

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
    val cat: CatProfile,
    /** 藏身点，类型见 §6。空列表 + refugesChecked=false → 维度三判 E4，不是 0 分 */
    val refuges: List<Refuge> = emptyList(),
    /** 是否已清点过藏身点。只有它为 true 时，"一个都没有"才等于 0 分 */
    val refugesChecked: Boolean = false,
    /** 窗洞，见 §9.6。只用于安全警告 */
    val windows: List<WindowOpening> = emptyList(),
    /** 柜门，类型见 §9.4。第三问的输入 */
    val cabinetDoors: List<CabinetDoor> = emptyList(),
    val flowsChecked: Boolean = false
)

data class Refuge(
    val id: String,
    val pos: Vec2,
    val zoneId: String,
    val hasCeiling: Boolean,
    val enclosedSides: Int,       // 0..3
    val sightOcclusion: Double,   // 0..1
    val evidence: Evidence = Evidence.E2_OBSERVED
)

enum class SwingSide { LEFT, RIGHT, UP_OVER }

data class CabinetDoor(
    val id: String,
    val hinge: Vec2,              // 转轴平面位置
    val leafWidthMm: Double,      // 门扇宽 = 扫掠半径
    val closedDirDeg: Double,     // 关门时门扇指向（转轴 → 自由端），俯视 +x 为 0°，逆时针为正
    val openDirDeg: Double,       // 完全打开时门扇指向，通常比 closedDir 大 90 或 110
    val side: SwingSide = SwingSide.RIGHT,
    val evidence: Evidence = Evidence.E1_MEASURED
)
