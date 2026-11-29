# METRICS · 五维指标实现规格

**Whisker 25 ｜ 算法层规格 v1.10 ｜ 对应方案文档 v1.2 §4**

> 本文档是**实现规格**，不是设计说明。目标是让任何一个人（或 AI 编程助手）照着它敲代码，不需要再做判断。
> 所有公式、阈值、取舍都写死。改动需同步更新本文档与单元测试。

**修订记录**

| 版本 | 变更 |
|---|---|
| v1.0 | 初版 |
| v1.1 | 有向图求 `A_trip`（弃并查集）、下落公式补方向守卫、证据分级 E1–E4 |
| v1.2 | T-03 拆三例（新增"单级踏板不连通"）、`q1` 先判 E4、`JumpParams.evidence`、噪声重复计分修复 |
| v1.3 | Q2 改为按实际路线连续节点计算（§9.3）、新增落点遮挡净空 §4.6 与 T-12（P02 落地）、补 `clearanceMm` / `minClearanceMm` |
| v1.4 | 补齐第三问算法定义 §9.4（`CabinetDoor` / `doorOpening` / T-13）：此前第三问只有产品描述、无数据模型，实测数据无处安放。公开 §10 的测试轮次分配表。新增 `docs/SURVEY.md`（窗墙实测任务书） |
| v1.5 | 明确「地面是虚拟节点、不得进 `model.platforms`」，加 `require` 守卫与 T-14（§4.2）：此前未写明，地面一旦入表会让 `R_trip` 虚高、`Cov` 报废。新增 `docs/SHOWROOM.md`（样板间数据规格） |
| **v1.6** | **维度四改为「冲突占比 × 退路」加权（§7.2–7.3）：原公式只数人流量，漏掉"有退路"这一半机制。新增 `refugeEscapeMm` / `exposedWeight` 两个参数，复用 §6 的 `isRefuge()`。** |
| **v1.7** | **P02 开工前补齐建模缺口（6 处）**：`Door.normallyOpen`（常闭门既不算逃路，也不能承载跨房间处方）、`Refuge` 进 `RoomModel` + `refugesChecked` 区分"没标注"与"确实没有"、`WindowOpening` 与未封窗安全警告 §9.6、多猫砂盆硬线 §5.1、处方校验 §5.2、栅格与墙体定义 §3.2、退路改**可通行连通性**（§7.2）并加 T-15 第五例、新增总分聚合 §11（原 §11/§12 顺延为 §12/§13）。**同时重写 T-13 坐标**：v1.4 的 `(2350,850)` 距转轴实为 430 < 450，注释与断言自相矛盾。 |
| **v1.8** | **P02-M1 复审回写（5 处）**：`Refuge` 补 `evidence` 字段（维度三原先把结论写死 E2，比输入更可信）；`refugeDensitySqm` 更名为 `refugeDensityMm2`（值是 mm²，原名自相矛盾）；§5 维度二证据补 `params.evidence`（与维度一对齐）；**§9.4 匣门判定改为跨零安全的短弧**（原 `min/max` 写法在 `closedDir=350°/openDir=80°` 时算出 `[80,350]` 的错误扇区）；§8 明确 `STRONG_LIGHT` / `ODOR` 本轮不提供输入项。 |
| **v1.9** | **P02-M1 补丁复审回写（5 处）**：§5.2 的重叠判定改用 `interiorsOverlap`（**实现优于规格**：我原来写的"顶点包含"判据在十字交叉时漏判，边相交 + 扫描线才完整）；新增 §5.3 `deduction` 三态约定（`null` / `0.0` / `>0`，报告层据此分流）；§7.2 修正 BFS 在每个候选里重复调用（改为每段算一次）、明确 `hot` 与 `grid` 必须同参、`indexOf` 越界规则；§3.2 补 `buildHotZoneGrid` 签名。 |
| **v1.10** | **P02-M2 复审回写（7 处）**：**T-15 例 1 的期望 10.0 → 4.0**（v1.9 把退路改成连通性后，直线公式下的 10.0 不再成立，是我改了公式没重算断言）、新增第六例"全段有退路 → 10.0"（原五例中四例期望 0.0，空实现能过四例）、§10 装置与 `Fixtures.kt` 对齐（v1.7 的 z=300 / 每段 50mm 作废）；`RoomModel` 加 `flowsChecked`（**没有人流数据时维度四原本给满分 20**，与维度二/三/五的处理不一致）；§7.2 无退路段 Issue 合并为区间（一条 4m 过道原本产出 20 条重复文案）；文案加"走过去"（连通性语义）；`resourceOnFlowMm` 进 `JumpParams`（原为函数体硬编码 300）。 |

---

## 0. 范围

本文档定义**纯 Kotlin 算法层**：

- 输入：`RoomModel`（房间几何 + 资源点 + 标注）+ `JumpParams`（阈值参数）
- 输出：`DiagnosisResult`（五维得分 + 三问答案 + 处方候选 + 证据等级）
- 约束：**零 Android 依赖**，可在 JVM 上直接 `./gradlew test`

表现层（Compose / 3D 渲染）不在本文档范围内。

---

## 1. 单位与坐标约定

### 1.1 单位

**内部统一使用毫米（mm），`Double`。**

理由：浮点比较阈值时用米会产生 `0.8999999 ≤ 0.9` 这类边界抖动。毫米下阈值都是整数，比较稳定。

| 方案文档中的写法 | 代码中的值 |
|---|---|
| 向上跳极限 90cm | `maxUpMm = 900.0` |
| 向下跳极限 180cm | `maxDownMm = 1800.0` |
| 水平跳极限 150cm | `maxFlatGapMm = 1500.0` |
| 层级判定带 ±30cm | `levelBandMm = 300.0` |
| 身体宽度 18cm | `bodyWidthMm = 180.0` |

### 1.2 坐标系

- **X–Z 为水平面，Y 为高度**，右手系，单位 mm。
- 原点在房间地面左下角，Y=0 为地面。
- 多边形顶点按**逆时针**存储，闭合（首尾不重复）。
- 面积计算取绝对值，不依赖绕向。

### 1.3 面积

```
area(polygon) = |Σ (x_i · z_{i+1} − x_{i+1} · z_i)| / 2
```

---

## 2. 数据模型

```kotlin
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
    data class MoveResource(val type: ResourceType, val to: Vec2, val toZoneId: String) : Prescription
    data class AddPlatform(val platform: Platform) : Prescription
    data class AddRefuge(val refuge: Refuge) : Prescription
}

sealed interface PrescriptionBlocker {
    /** 目标分区没有任何常开门洞 —— 处方等于没说 */
    data class ClosedDoor(val zoneId: String) : PrescriptionBlocker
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
    /** 是否已清点过人的动线。只有它为 true 时，"一条都没有"才等于维度四满分 */
    val flowsChecked: Boolean = false,
    /** 窗洞，见 §9.6。只用于安全警告 */
    val windows: List<WindowOpening> = emptyList(),
    /** 柜门，类型见 §9.4。第三问的输入 */
    val cabinetDoors: List<CabinetDoor> = emptyList()
)

data class JumpParams(
    val maxUpMm: Double,
    val maxDownMm: Double,
    val maxFlatGapMm: Double,
    val maxUpGapMm: Double,
    val maxDownGapMm: Double,
    val levelBandMm: Double = 300.0,
    val coverTargetRatio: Double = 0.08,
    val foodLitterMinMm: Double = 1500.0,
    val foodWaterMinMm: Double = 1000.0,
    val noiseRadiusMm: Double = 2000.0,
    val refugeDensityMm2: Double = 20_000_000.0,  // 每处藏身点覆盖的建筑面积，单位 mm²（= 20㎡）
    val minClearanceMm: Double = 250.0,           // 落点最小净空，见 §4.6
    val refugeEscapeMm: Double = 1500.0,          // 冲突点周围多远内有藏身处算"有退路"，见 §7.3
    val exposedWeight: Double = 2.0,              // 无退路冲突段的权重倍数，见 §7.3
    val resourceOnFlowMm: Double = 300.0,         // 资源点离人流动线多近算"挡在路上"，见 §7.3
    val evidence: Evidence = Evidence.E3_DEFAULT  // 阈值本身的证据等级，见 §9.1
)
```

`evidence` 字段的存在理由：**跳跃阈值不是测出来的，是工程默认值**。所以任何"能跳过去吗"的结论，其可信度上限就被这一项锁在 E3。用户用零食引导实测校准后，构造一份 `evidence = E2_OBSERVED`（三次观察）或 `E1_MEASURED`（尺量跳高）的 `JumpParams`，结论等级才会跟着提升。这是 §9.1 传播规则能真正生效的前提。

### 2.1 体型预设

```kotlin
fun JumpParams.of(preset: BodyPreset): JumpParams = when (preset) {
    ADULT  -> JumpParams(maxUp = 900.0, maxDown = 1800.0, maxFlat = 1500.0,
                         upGap = 600.0, downGap = 1000.0)
    KITTEN -> JumpParams(maxUp = 500.0, maxDown = 1000.0, maxFlat =  800.0,
                         upGap = 350.0, downGap =  600.0)
    SENIOR -> JumpParams(maxUp = 400.0, maxDown =  600.0, maxFlat =  600.0,
                         upGap = 300.0, downGap =  400.0)
}
```

---

## 3. 几何工具

```kotlin
/** 两多边形最短水平距离；相交或接触返回 0 */
fun polygonDistance(a: List<Vec2>, b: List<Vec2>): Double

/** 点在多边形内（含边界） */
fun contains(poly: List<Vec2>, p: Vec2): Boolean

/** 多边形面积，mm² */
fun area(poly: List<Vec2>): Double

/**
 * 仅供 P02b 的 A* 动线使用（本轮 P02 不实现；P02 只需要 §3.2 的 Grid + 可达性）。
 * 与 buildGrid 的区别：rasterize 把家具也算作障碍，dilate 再按猫身宽膨胀。
 */
fun rasterize(model: RoomModel, cellMm: Double = 50.0): Grid
fun dilate(grid: Grid, radiusMm: Double): Grid
```

**`polygonDistance` 必须用边到边的真实最短距离，不能用质心距离。**
反例：L 形沙发与贴墙的书架，质心距离 1.4m，实际间隙只有 0.3m。用质心会漏掉可跳的边，用质心也会在多边形重叠时算出正数。

### 3.1 采样与角度（v1.7 补入）

§9.4 的柜门判定需要按轮廓采样，不是按质心：

```kotlin
/** 两点直线距离（§7、§9.4 反复用到，P01 若未导出请补） */
fun distance(a: Vec2, b: Vec2): Double
fun midpoint(a: Vec2, b: Vec2): Vec2

/** 点到折线的最短距离（§7.2 热区与"资源是否压在人流线上"都用它） */
fun distanceToPolyline(p: Vec2, line: List<Vec2>): Double

/** 沿多边形各边等距采样（含顶点），步长 stepMm。用于把"轮廓与扇形相交"化归成点判定 */
fun samplePolygon(poly: List<Vec2>, stepMm: Double): List<Vec2>

/** from 指向 to 的方位角，度。0 = +x，逆时针为正，返回 0..360 */
fun angleOf(from: Vec2, to: Vec2): Double

/** 线段等距采样（含两端点），步长 stepMm。用于"路径有没有经过某个分区"这类判定 */
fun sampleSegment(from: Vec2, to: Vec2, stepMm: Double): List<Vec2>
```

### 3.2 栅格与墙体（v1.7 补入，P02 落地）

维度四要回答"猫从这里能不能走到那里"，这**不能用直线距离**——隔一堵墙 500mm 的猫窝会被算成"有退路"，而那正是维度四乘 1 倍还是 2 倍的分界（§7.2）。

```kotlin
data class Grid(
    val cellMm: Double,
    val cols: Int, val rows: Int,
    val originX: Double, val originZ: Double,
    val free: BooleanArray            // 可通行格
) {
    fun indexOf(p: Vec2): Int         // 格心落点 floor((p.x-originX)/cellMm)；**包围盒外返回 -1**（§7.2 契约第 2 条）
    fun cellCenter(i: Int): Vec2
}

/** 铺格 + 标墙。房间包围盒外一律视为不可通行。originX/originZ 取包围盒左下角 */
fun buildGrid(model: RoomModel, cellMm: Double = 50.0): Grid

/** 从 start 出发、路径长度预算内的可达格（4 邻域 BFS，每步记 cellMm）。start 在格心 */
fun reachableWithinMm(grid: Grid, start: Vec2, budgetMm: Double): BooleanArray

/**
 * 人流热区（v1.9 补签名）。**接收 grid 而不是 cellMm** —— 从结构上保证它与
 * buildGrid 同尺寸同原点，见 §7.2 栅格契约第 1 条。
 * 规则：格心到折线的最短距离 ≤ corridorWidthMm/2，且投影点落在折线段内（不做圆端帽），
 * 且该 HumanFlow.tripsPerHour > 2。多条流线取并集。
 */
fun buildHotZoneGrid(flows: List<HumanFlow>, grid: Grid): BooleanArray
```

**墙的定义（唯一真相）**：

| 规则 | 说明 |
|---|---|
| 格心落在**任一** `Zone` 多边形内 → 候选可通行 | 分区是铺满的，光靠它判会让 BFS 直接穿墙 |
| `Zone` 的每条边按 `cellMm` 采样，采样点所在格标为**墙** | 墙长在分区的公共边上，不在"格子在不在房间内"上 |
| 采样点到某扇门的 `center` 距离 ≤ `widthMm / 2` → **不标墙** | 这就是门洞。`Door` 只有中心与宽度，没有朝向，用圆开洞是最省事的等价写法（200 厚的墙上误差可忽略） |
| **家具不标墙** | 猫能跳上沙发、钻进柜底。把家具当墙，会把"一步就能躲进沙发底"判成无退路——那是把维度四写反了 |

**为什么不用 `Zone` 的归属来判连通**：分区之间的边界是墙，但 `zones` 是铺满平面的，两个相邻分区在坐标上"贴"在一起。任何基于"点属于哪个 zone"的判定都会认为它们直接相通。**必须显式把边界线当障碍。**

**开放边界（无门套、无墙）怎么表达**：用一扇**宽度等于该段边界长度**的 `Door`。厨房是开放式的，就在 Z1 与 Z2 的公共边上放 `Door(center = 边界中点, widthMm = 边界长度)`。这样两件事同时成立：墙网格上出现一个完整开口，`escapeCount` 也把它算作一条逃逸路径。**不要为此新增字段，也不要让 BFS 猜"这里没有墙"。**

**`zones` 必须铺满房间、相邻分区共用边界坐标**。分区之间留缝会在网格上留出一条"免费通道"，让猫穿过墙缝——这种错误不会让任何测试变红，只会让所有房间都显得比实际安全。

`rasterize` / `dilate`（§3）服务于 P02b 的 A\\* 动线，本轮不实现。

---

## 4. 维度一：垂直领地（25 分）

### 4.1 有向边判定

```kotlin
fun edgeExists(from: Platform, to: Platform, p: JumpParams): Boolean {
    val dy = to.yMm - from.yMm          // 正 = 向上
    val gap = polygonDistance(from.footprint, to.footprint)

    return when {
        dy > p.levelBandMm  -> dy <= p.maxUpMm    && gap <= p.maxUpGapMm
        dy < -p.levelBandMm -> (-dy) <= p.maxDownMm && gap <= p.maxDownGapMm
        else                -> gap <= p.maxFlatGapMm
    }
}
```

**这个 `when` 的三个分支必须互斥且覆盖全部情况。** 尤其第二个分支必须由 `dy < -levelBandMm` 守卫——写成无守卫的 `dy <= maxDown` 会让向上的大高差落进下落分支（见 §10 T-04）。

### 4.2 地面作为节点（**虚拟节点，不是 `Platform`**）

```kotlin
fun groundTo(p: Platform, params: JumpParams): Boolean {
    // 猫站在地面上，紧邻平台正下方，水平间隙视为 0
    return p.yMm <= params.maxUpMm
}

fun platformToGround(p: Platform, params: JumpParams): Boolean {
    return p.yMm <= params.maxDownMm
}
```

**硬约定（v1.5 补入）：地面是可达性 BFS 的虚拟种子，不得出现在 `model.platforms` 里。**

```kotlin
fun computeVertical(model: RoomModel, params: JumpParams): VerticalResult {
    require(model.platforms.none { it.id == "ground" }) {
        "ground must not be modelled as a Platform — see §4.2"
    }
    ...
}
```

这条不是洁癖，是因为地面一旦进了 `platforms`，会同时破坏两个指标：

| 量 | 地面不在 `platforms` | 地面在 `platforms` |
|---|---|---|
| `A_total` | 家具台面之和（本例 2.42㎡） | 2.42 + 14.72 = **17.14㎡** |
| `R_trip` | 0.53（真实） | **0.93**（几乎所有东西都"可达"） |
| `Cov = A_total / floorArea` | 0.164（有信息量） | **> 1.0**，`min(cov/0.08, 1)` 永远取满 |

结果是：**一个"窗台孤立无援"的房子会算出 17/25，而正确结果是 12.7/25。** 更荒谬的是——房子越大，地面面积越大，分数越高。`Cov` 这个指标则直接报废，因为它测的本该是"立体空间是平面的几成"。

`require` 让这个建模错误在第一次跑测试时就炸，而不是在报告里表现为一个"看起来还不错的分数"。见 §10 T-14。

### 4.3 可往返面积（核心）

```kotlin
data class VerticalResult(
    val score: Double,              // 0..25，已 clamp
    val aTotalMm2: Double,
    val aTripMm2: Double,
    val roundTripRatio: Double,     // R_trip
    val networkCohesion: Double,    // C_net
    val coverageRatio: Double,      // Cov
    val tripIds: Set<String>,              // A_trip 内的平台 id，供 §9 三问使用
    val unreachableHighPlatformIds: List<String>,
    val unsafePlatformIds: List<String>,
    /** 净空不足、被排除的平台，见 §4.6 */
    val clearanceBlockedIds: List<String> = emptyList(),
    /** 净空未标注的平台，报告上提示"待现场确认"，不扣分 */
    val unverifiedClearanceIds: List<String> = emptyList(),
    val evidence: Evidence
)

/** 五维通用返回；score = null 表示证据不足，不是 0 分 */
data class DimensionResult(
    val score: Double?,
    val evidence: Evidence,
    val issues: List<Issue> = emptyList(),
    val message: String? = null
)

/** deduction = null 表示"这条已计入某个比例，不单独扣分"（见 §7.2），不是 0 分 */
data class Issue(val text: String, val deduction: Double?, val evidence: Evidence)

fun computeVertical(model: RoomModel, params: JumpParams): VerticalResult {

    // 1. 过滤：不可落脚 / 不安全 / 净空不足 / 高度未知 的平台完全不参与计算
    //    净空为 null（未标注）时不排除——不能因为"没量过"就把平台判死，见 §4.6
    //    evidence == E4 时必须排除：E4 平台的 yMm 是占位值（0.0），不是"高 0"，留着会
    //    污染 A_total 的分母、并让它在边判定里冒充一块地面平台。这是 §9.1 传播规则
    //    在几何层的体现——不知道就说不知道，不要拿占位值去算。
    val usable = model.platforms.filter {
        it.walkable && it.safe &&
            it.evidence != Evidence.E4_UNKNOWN &&
            (it.clearanceMm == null || it.clearanceMm >= params.minClearanceMm)
    }
    val n = usable.size

    if (n == 0) return VerticalResult(
        score = 0.0, aTotalMm2 = 0.0, aTripMm2 = 0.0,
        roundTripRatio = 0.0, networkCohesion = 0.0, coverageRatio = 0.0,
        tripIds = emptySet(),
        unreachableHighPlatformIds = emptyList(),
        unsafePlatformIds = model.platforms.filter { !it.safe }.map { it.id },
        // 早退分支也必须带上净空信息，否则"全屋平台都被净空卡死"会表现为
        // 一个没有任何解释的 0 分（见 §10 T-12）
        clearanceBlockedIds = model.platforms.filter {
            it.clearanceMm != null && it.clearanceMm < params.minClearanceMm
        }.map { it.id },
        unverifiedClearanceIds = model.platforms.filter {
            it.walkable && it.safe && it.clearanceMm == null
        }.map { it.id },
        evidence = Evidence.E1_MEASURED
    )

    // 2. 建有向邻接表
    val adj  = Array(n) { mutableListOf<Int>() }
    val radj = Array(n) { mutableListOf<Int>() }
    for (i in 0 until n) for (j in 0 until n) {
        if (i == j) continue
        if (edgeExists(usable[i], usable[j], params)) {
            adj[i].add(j)
            radj[j].add(i)
        }
    }

    // 3. 双向可达性 BFS（种子来自地面）
    val reachUp   = BooleanArray(n) { groundTo(usable[it], params) }
    val reachDown = BooleanArray(n) { platformToGround(usable[it], params) }
    bfs(adj,  reachUp)      // 从地面能上到的所有平台
    bfs(radj, reachDown)    // 能回到地面的所有平台

    // 4. 求交
    val trip = (0 until n).filter { reachUp[it] && reachDown[it] }
    val tripIdSet = trip.mapTo(mutableSetOf()) { usable[it].id }

    val aTotal = usable.sumOf { area(it.footprint) }
    val aTrip  = trip.sumOf { area(usable[it].footprint) }

    val rTrip = if (aTotal > 0) aTrip / aTotal else 0.0

    // 5. 连贯度：A_trip 内的无向连通分量
    val cNet = if (aTrip <= 0) 0.0 else {
        val tripIdx = trip.toSet()
        val undirected = Array(n) { i ->
            (adj[i] + radj[i]).distinct().filter { it in tripIdx }
        }
        largestComponentArea(trip, undirected, usable) / aTrip
    }

    val cov = if (model.floorAreaMm2 > 0) aTotal / model.floorAreaMm2 else 0.0

    var raw = 25.0 * (
        0.45 * rTrip +
        0.20 * cNet +
        0.35 * minOf(cov / params.coverTargetRatio, 1.0)
    )

    // 6. 扣分红线
    val unreachableHigh = usable.filter { it.yMm > 1200.0 && it.id !in tripIdSet }
    if (unreachableHigh.isNotEmpty()) raw -= 4.0
    if (aTotal > 0 && rTrip < 0.2) raw -= 3.0

    val sill = usable.firstOrNull { it.note == "window_sill" }
    if (sill != null && sill.id !in tripIdSet) raw -= 3.0
    if (model.platforms.any { !it.safe }) raw -= 4.0

    // 7. 净空不足（§4.6）：每处 −2，上限 −4
    val clearanceBlocked = model.platforms.filter {
        it.clearanceMm != null && it.clearanceMm < params.minClearanceMm
    }
    raw -= minOf(clearanceBlocked.size * 2.0, 4.0)

    return VerticalResult(
        score = raw.coerceIn(0.0, 25.0),
        aTotalMm2 = aTotal,
        aTripMm2 = aTrip,
        roundTripRatio = rTrip,
        networkCohesion = cNet,
        coverageRatio = cov,
        tripIds = tripIdSet,
        unreachableHighPlatformIds = unreachableHigh.map { it.id },
        unsafePlatformIds = model.platforms.filter { !it.safe }.map { it.id },
        clearanceBlockedIds = clearanceBlocked.map { it.id },
        unverifiedClearanceIds = model.platforms.filter {
            it.walkable && it.safe && it.clearanceMm == null
        }.map { it.id },
        evidence = Evidence.E1_MEASURED
    )
}
```

**证据等级（v1.7 统一口径）**：本节的 `evidence` 也应取 `combine(*(usable.map { it.evidence } + params.evidence).toTypedArray())`，而不是写死 `E1_MEASURED`。样板间的家具尺寸是 E3 典型值，若维度一冒充 E1，整份报告的"按默认参数推定"就成了假话。五个维度用同一把尺子（§9.1）。

### 4.4 为什么不能用并查集

并查集求的是**无向**连通分量。它无法区分：

- 两个高柜并排、彼此可达、但**地面上的猫够不到它们**
- 两个高柜并排、且通过一组踏板**可以从地面爬上去**

这两种情况的 `A_trip` 天差地别，但并查集给出的连通块完全一样。**方向信息在 union 操作发生的瞬间就丢失了。**

`A_trip` 必须由「正向可达 ∩ 反向可达」得到。这是本维度唯一的正确做法。

### 4.5 边界情况

| 情况 | 处理 |
|---|---|
| 平台完全重叠（同一柜子上放了一块板） | `gap = 0`，`dy` 决定分支，去重后取较高者 |
| 平台悬空且下方无支撑 | 不特殊处理，`gap` 自然大于阈值 |
| 所有平台都 `safe = false` | `usable` 为空 → 分数 0 + 安全警告 |
| `floorAreaMm2 = 0`（数据缺失） | `Cov = 0`，并标记该维度 `E4` |
| 平台数 > 60 | 记录性能告警，`O(K²)` 在 60 时仍可接受（3600 次多边形距离） |

### 4.6 落点遮挡（净空）

**问题**：一块平台几何上可达，上方却被吊柜、搁板或窗帘盒压住，猫落不进去——或者落进去站不起来。这是 catification 改造最常见的翻车方式：量了高度、没量净空。

**数据来源**：`Platform.clearanceMm` = 平台面到正上方最近障碍的垂直净空。

**判定**：

| 情况 | 处理 | 理由 |
|---|---|---|
| `clearanceMm >= minClearanceMm`（250mm） | 正常参与 | 猫可正常落脚 |
| `clearanceMm < minClearanceMm` | **从 `usable` 中排除**，进 `clearanceBlockedIds`，`Issue −2 / 处`（上限 −4） | 物理上落不下去，等价于不存在 |
| `clearanceMm == null` | **保留**，进 `unverifiedClearanceIds`，不扣分 | 没量过不等于不能用，见下 |

**为什么 `null` 不降维度的证据等级**：若把"有一块平台没量净空"传播成整个维度 E4，一个没量净空的房间会让 25 分全部作废——这恰恰摧毁了报告的分辨力。净空是**单平台的可用性前提**，不是评分的输入参数，所以它只影响那一个平台，报告上挂一条"待现场确认净空（N 处）"。

**与 `safe` 的区别**：`safe = false` 是"能落脚但不该落"（未防护窗外的空调外机），要触发安全警告；净空不足是"根本落不进去"，是物理约束，不涉及安全警示。

**验收安排**：

| 轮次 | 内容 |
|---|---|
| **P01（本轮）** | 只加 `clearanceMm` 字段与 `usable` 过滤条件，`Fixtures` 中一律传 `null`，不写断言 |
| **P02** | 落地扣分规则与 `clearanceBlockedIds`，跑 T-12（体外传入 `clearanceMm`） |
| **P04** | 从 GLB 样板间或空间网格**自动求净空**并验收（此轮才有体积几何可用） |

**净空自动求解留给 P04 的原因**：本规格的全部几何是 2D 平面多边形 + 单一 `yMm`，没有体积，算不出上方有没有东西。样板间 GLB 接进来之后，才能对平台 footprint 做竖直射线求最近命中面。**在 P01/P02 里试图算净空，只能靠编。**


---

## 5. 维度二：资源分离（20 分）

```kotlin
fun computeResources(model: RoomModel, params: JumpParams): DimensionResult {
    var score = 20.0
    val issues = mutableListOf<Issue>()

    val f = model.resources.filter { it.type == FOOD }
    val w = model.resources.filter { it.type == WATER }
    val l = model.resources.filter { it.type == LITTER }

    // 同房间
    if (f.any { fa -> l.any { la -> fa.zoneId == la.zoneId } }) {
        score -= 6.0
        issues += Issue("食盆与砂盆在同一房间", 6.0, Evidence.E1_MEASURED)
    }

    // 最近距离
    val minFL = minPairDistance(f, l)
    if (minFL != null && minFL.distance < params.foodLitterMinMm) {
        score -= 4.0
        issues += Issue("食砂距离 ${minFL.distance}mm < ${params.foodLitterMinMm}mm",
                        4.0, Evidence.E1_MEASURED)
    }
    val minFW = minPairDistance(f, w)
    if (minFW != null && minFW.distance < params.foodWaterMinMm) {
        score -= 3.0
    }

    // 死胡同见 §6，噪音与多猫见 §5.1、§8
    ...
    return DimensionResult(
        score = score.coerceIn(0.0, 20.0),
        // 不是写死的 E1：资源点自己是 E3，整维结论就只能到 E3（§9.1 传播规则）
        // 三个集合全空时 combine() 没有参数，直接给 E4——"一个资源点都没标"不是满分
        // v1.8：阈值参数也是输入。资源点全实测（E1）不代表"1500mm 够不够"这个判定有实测依据
        evidence = if ((f + w + l).isEmpty()) Evidence.E4_UNKNOWN
                   else combine(*(f + w + l).map { it.evidence }.toTypedArray(), params.evidence),
        issues = issues
    )
}
```

> **证据等级不要写死。** 旧版这里返回 `Evidence.E1_MEASURED`，等于把"用户估的位置"包装成"实测"——这正是 A01 审计抓出来的那一类错误（结论比输入更可信）。传 `combine(...)`，让最低的那一级说话。

`minPairDistance` 对两个集合做全配对，返回最小欧氏距离。集合规模 ≤ 4，无需优化。

**报告的文案必须带实际距离，不能只写"不足"（v1.8 明确）**：第四幕要做的是"改之前 1200、改之后 2100"，`Δscore` 靠数字说话。只写"食砂距离不足 1500mm"，用户不知道自己是差 100 还是差 1000，也就判断不了改造成本。`Issue.text` 里要出现 `minFL.distance` 的整数值——为此 `minPairDistance` 不只要返回距离，还要返回是哪一对，文案才写得出"砂盆 → 食盆"。**这一条不是文案洁癖，是病例 B（7 分）唯一的证据。**

> 已知近似：距离是**直线**。砂盆在卫生间、食盆在门外时，直线可能穿墙给出比真实路线更小的值，从而多扣一次 −4。方向保守（多提醒），P02b 有可通行距离后再替换。**不要在这一轮改成寻路。**

### 5.1 多猫：砂盆数量（v1.7 补入）

```kotlin
val need = model.cat.count                 // 每只猫至少一个
val have = l.size
if (have < need) {
    val missing = need - have
    score -= minOf(missing * 4.0, 8.0)
    issues += Issue("砂盆 $have 个，家里 $need 只猫", 4.0 * missing, Evidence.E2_OBSERVED)
}
```

**硬线取 N，不取 N+1。** 行业口径是"猫数 + 1 个砂盆"，但那是**建议**，不是硬错：两只猫两个盆不会被任何兽医判为虐待，一只猫一个盆在现实里也极常见。**把它写成扣分项会直接改掉 T-05 的期望值**（1 猫 1 盆另有食砂距离 −6，若再按 N+1 扣 −4，T-05 就从 14.0 变成 10.0）。所以：

| 规则 | 处置 |
|---|---|
| 砂盆 < 猫数 | **扣分**，−4 / 个缺口，上限 −8 |
| 砂盆 = 猫数（缺 N+1 的余量） | 不扣分，只在报告里写一条建议文案 |

多猫家庭（样本里 10㎡ 三只、五只、七只都出现过）的**独立领地**问题不在本文档范围内——§13 待定问题 3 已经明确"比赛版只算资源点数量，不算社交"。

### 5.2 跨房间处方必须过门状态校验（v1.7 补入）

**这是 bug 级缺口，不是锦上添花。** 病例 B 的头号处方是"砂盆搬到卫生间"。如果那扇门平时关着，处方等于没说——而报告仍会显示「7 → 17，已达标」。这是产品最容易翻车的地方：**用户照着做了，猫根本进不去。**

```kotlin
fun validatePrescription(model: RoomModel, p: Prescription): List<PrescriptionBlocker>

fun applyPrescription(model: RoomModel, p: Prescription): RoomModel   // 纯函数，返回新模型
```

**判定顺序**（逐条累加，不短路——用户要看到全部问题）：

| # | 检查 | Blocker |
|---|---|---|
| 1 | 目标点落在任一 `Zone` 多边形内 | `OutOfRoom` |
| 2 | 目标点不落在任何 `walkable` 平台的 footprint 内（`contains`，含边界） | `OverlapsPlatform(id)` |
| 3 | 若目标 `zoneId` 与原位置不同：该 zone 至少要有一扇 `widthMm >= 200 && normallyOpen` 的门 | `ClosedDoor(zoneId)` |

第 3 条被触发时，报告不能只说"不行"，要给两条出路：**「保持这扇门常开」或「在门上开一个猫门」**——这正是适猫化讨论里最真实的摩擦点，也是产品显出"懂猫"的地方。

`applyPrescription` 只做数据替换，不重算分数；调用方拿它去跑五维，差值是处方效果（Δscore）。**这就是第四幕"动手术"的全部机制。**

**第 2 条的判定函数（v1.9 修正）**：用 `interiorsOverlap(a, b)`，**不是** `polygonDistance(a,b) == 0`，也**不是**"顶点包含"。

```kotlin
/**
 * 两个多边形是否有**共同的内部面积**。
 * 相交（edges cross）→ true；扫描线上内部区间重叠 → true；仅边贴边 / 点触边 → false。
 */
fun interiorsOverlap(a: List<Vec2>, b: List<Vec2>): Boolean
```

三种写法的对错，用两个用例一次分清：

| 场景 | `polygonDistance == 0` | 顶点包含（v1.8 的写法） | `interiorsOverlap` |
|---|---|---|---|
| 踏板贴着沙发边（间隙 0） | ❌ 判成重叠，**最优摆位被拒** | ✓ | ✓ |
| 踏板压进沙发 200mm | ✓ | ✓ | ✓ |
| 长条横穿长条（十字，四角都不在对方内） | ✓ | ❌ **漏判** | ✓ |

**"贴着"必须放行**：`jumpAllowed` 明确允许 `gap = 0`，处方的一半用途就是把踏板搭在家具边沿上。**"接触"不是错误，"重叠"才是。**

**源点找不到时不许抛异常（v1.9）**：

```kotlin
data class SourceNotFound(val type: ResourceType) : PrescriptionBlocker
data class SourceAmbiguous(val type: ResourceType, val count: Int) : PrescriptionBlocker
```

`validatePrescription` 的契约是**返回清单、不抛异常**。找不到源点时立即返回该 blocker 并停止后续检查（没有源点，位置与门都无从谈起）。只有 `applyPrescription` 可以抛 `IllegalArgumentException`——那是调用方绕过了校验，属于程序错误。

### 5.3 `Issue.deduction` 的三态约定（v1.9 新增）

`Issue` 同时承载四类信息，`deduction` 的取值决定报告层怎么渲染：

| `deduction` | 含义 | 例子 | 报告上的样子 |
|---|---|---|---|
| `> 0` | **扣分项** | "食盆与砂盆在同一房间" −6 | 红条，带分数 |
| `== 0.0` | **合格读数** | "食砂距离 2010 mm，建议 ≥ 1500 mm" | 绿条 / 折叠区，**证明这项查过了** |
| `null` | **建议或观察任务** | "可增设一个备用砂盆" / "确认 W1 是否可开启" | 灰条，无可点击的定位 |

**为什么合格项也要输出**：这是"体检报告"不是"错误日志"。用户需要看到"这项我查了、你是达标的"，否则报告上只剩一堆红条，分不清"没问题"和"没检查"。**但合格项必须与扣分项在数据上分开**——`0.0` 与 `null` 就是这个分界，**不许把合格项写成 `null`**（那会让它和建议混在一起，UI 无法区分）。

**`sumOf { it.deduction ?: 0.0 }` 对三态都安全**：`0.0` 加 0，`null` 加 0。所以这个约定不改变任何分数。

---

## 6. 维度三：藏身与逃逸（20 分）

```kotlin
data class Refuge(
    val id: String,
    val pos: Vec2,
    val zoneId: String,
    val hasCeiling: Boolean,
    val enclosedSides: Int,       // 0..3
    val sightOcclusion: Double,   // 0..1
    /** v1.8：藏身点这三个判定字段是**输入**，必须有证据等级。
     *  用户凭"我觉得柜子底下猫能钻"标的（E4），与亲眼见过猫躲进去（E2）不是一回事。
     *  缺这个字段时维度三只能硬编码 E2，等于把猜测包装成观察——§9.1 铁律要防的正是这个。 */
    val evidence: Evidence = Evidence.E2_OBSERVED
)

fun isRefuge(r: Refuge) = r.hasCeiling && r.enclosedSides >= 2 && r.sightOcclusion >= 0.5

/** 逃逸路径数 = 该藏身点所在区域，宽 ≥ 200mm 且**常开**的门洞数量（v1.7：常闭门不算路） */
fun escapeCount(r: Refuge, model: RoomModel): Int =
    model.zones.first { it.id == r.zoneId }
        .doors.count { it.widthMm >= 200.0 && it.normallyOpen }
```

| 条件 | 扣分 |
|---|---|
| `escapeCount == 0` | −5 / 处 |
| `escapeCount == 1` | −2 / 处 |
| 存在「只有 1 条逃逸路径的分区」（`escapeCount == 1` 的分区） | −3 / 处（上限 −6） |
| `藏身点数 < ceil(floorArea / refugeDensityMm2)` | −4 |
| `refugesChecked && 藏身点总数 == 0` | 整体判 D，`score = 0` |

> `escapeCount == 1` 时同时吃 −2 与 −3，合计 −5，与"完全没出口"同重。这是故意的：**只有一个出口的房间和没有出口的房间，对猫来说都是死地**（唯一的出口一旦被人堵上就完了）。这条也解释了 T-06 的 −9 是怎么来的（−2 −3 −4）。

**证据怎么合（v1.8 明确）**：

```kotlin
// 合格藏身点的证据里，最不可信的那一个决定整维上限；阈值参数同样是输入
evidence = combine(params.evidence, *shelters.map { it.evidence }.toTypedArray())
```

**不允许写死 `E2_OBSERVED`。** v1.7 因为 `Refuge` 没有 `evidence` 字段，实现只能硬编码 E2——而 E2 看起来"谦虚"，实际上把一个凭想象标的柜底（E4）说成了"主人观察"。**结论永远不能比输入更可信**，写死 E1 和写死 E2 是同一个错。

**数据不足时整体降级（v1.7 明确判据）**：

| `refuges` | `refugesChecked` | 结果 |
|---|---|---|
| 空 | `false` | `score = null, evidence = E4`，「待观察」+ 观察任务。**不是 0 分，也不是满分** |
| 空 | `true` | 用户已清点、确认一个都没有 → 整体判 D，`score = 0` |
| 非空 | 任意 | 正常按上表扣分 |

这个布尔字段是必要的：**"没标注"和"标注了、确实没有"是两件事**，混在一起会让"数据缺失"看起来像"房间极差"。报告上一个是橙色的「待观察」，另一个是实打实的 0 分——它们在评审眼里完全不是一回事。

---

## 7. 维度四：人猫冲突（20 分）

### 7.1 猫的动线生成

**日常循环（固定顺序，5 段）**：

```
REST → FOOD → WATER → LITTER → 最高的 A_trip 平台（巡视） → REST
```

每段用 A\* 在膨胀后的栅格上求解。若某段不可达，跳过该段并记录一条 `Issue("砂盆当前不可达")`。

**跳跃段**：若起终点高度差 > `levelBandMm`，路径不是折线而是抛物线。抛物线仅用于**渲染**，A\* 仍在平面上求解。

### 7.2 冲突占比（含退路加权）

**热区定义（v1.7 明确，唯一真相）**：格心到折线的**最短距离** ≤ `corridorWidthMm / 2`，**且投影点落在折线段内**（即不做圆端帽），并且该 `HumanFlow.tripsPerHour > 2`。

"不做圆端帽"这一条是测试可复现的前提：带圆端帽时，一条 2000mm 长的人流线会让热区长度变成 2500mm，T-15 的"恰好一半"就永远对不上。也符合直觉——人不会在走廊尽头多站 500mm。

```kotlin
fun computeConflict(
    model: RoomModel,
    catPath: List<Vec2>,
    refuges: List<Refuge>,          // 见 §6，可与维度三共用
    params: JumpParams,
    cellMm: Double = 50.0
): DimensionResult {
    // v1.10：人流一条都没标、且没确认"我家确实没有动线"→ 这是"没测"，不是"没有冲突"。
    // 与维度三的 refugesChecked 同一原则：没问过的事不许包装成满分。
    // 反例：新用户第一次打开应用，报告会显示"人猫冲突 20/20"——比扣分更骗人。
    if (model.humanFlows.isEmpty() && !model.flowsChecked) {
        return DimensionResult(
            score = null,
            evidence = Evidence.E4_UNKNOWN,
            message = "还没标出家人的日常动线，这一维暂时算不了"
        )
    }
    val grid = buildGrid(model, cellMm)                    // §3.2，墙在分区公共边上
    val hot  = buildHotZoneGrid(model.humanFlows, grid)    // 同一个 grid，见 §3.2 契约
    var hotLen = 0.0
    var totalLen = 0.0
    var exposedLen = 0.0
    val issues = mutableListOf<Issue>()

    // v1.10：连续的无退路段合并成**一条** Issue，不逐段刷屏。
    // 一条 4m 的过道逐段写会产出 20 条几乎相同的文案，第四幕靠 Issue 定位就没法用了。
    var runStart: Vec2? = null      // 当前连续无退路段的起点
    var runLen = 0.0
    fun flushRun(at: Vec2) {
        val start = runStart ?: return
        issues += Issue(
            text = "猫从 (${start.x.toInt()}, ${start.z.toInt()}) 到 (${at.x.toInt()}, ${at.z.toInt()}) " +
                   "要走 ${runLen.toInt()} mm 的人流热区，沿途**走过去** ${params.refugeEscapeMm.toInt()} mm 内没有可躲处",
            deduction = null,       // 已计入 ratio，不重复扣
            evidence = Evidence.E1_MEASURED
        )
        runStart = null
        runLen = 0.0
    }

    for (i in 0 until catPath.size - 1) {
        val segLen = distance(catPath[i], catPath[i + 1])
        totalLen += segLen
        val mid = midpoint(catPath[i], catPath[i + 1])
        val cell = grid.indexOf(mid)
        if (cell < 0) { flushRun(at = catPath[i]); continue }  // 出界：连续性断了
        if (!hot[cell]) continue                               // 冷区：不参与加权，也不打断区间

        // 关键：经过人流热区时，附近有没有能立刻躲进去的地方
        // 复用 §6 的 isRefuge() —— 必须是真正的藏身处（有顶 + 至少两侧围合 + 视线遮挡 ≥ 0.5），
        // 不是"随便一个墙角"。两个维度共用同一把尺子，结论才能互相解释。
        //
        // v1.7：退路必须按**可通行连通性**判，不是直线距离。
        // 直线距离会让"隔一堵墙 500mm 的猫窝"算成有退路，而那正是 ×1 与 ×2 的分界。
        // 两步走：先用直线距离筛候选（省 BFS），再对候选逐个跑可达性。
        val candidates = refuges
            .filter { isRefuge(it) && distance(it.pos, mid) <= params.refugeEscapeMm }
        // v1.9：BFS 每段只跑一次，候选只在结果里查表。
        // 原来写在 any{} 里面，等于每个候选都重算一遍 —— 结果对，但白跑 N 倍。
        val reach = if (candidates.isEmpty()) null
                    else reachableWithinMm(grid, mid, params.refugeEscapeMm)
        val sheltered = reach != null && candidates.any { reach[grid.indexOf(it.pos)] }

        if (sheltered) {
            hotLen += segLen                 // 有人流，但有退路
            flushRun(at = catPath[i])        // 区间止于本段起点
        } else {
            hotLen += segLen * params.exposedWeight
            exposedLen += segLen             // 有人流，且无路可退
            if (runStart == null) runStart = catPath[i]
            runLen += segLen
        }
    }
    flushRun(at = catPath.last())

    val ratio = if (totalLen > 0) (hotLen / totalLen).coerceAtMost(1.0) else 0.0
    var score = 20.0 * (1.0 - ratio)

    if (resourceOnHumanFlow(model, params)) score -= 4.0
    if (litterPathCrossesKitchenOrEntry(model)) score -= 3.0

    return DimensionResult(score = score.coerceIn(0.0, 20.0),
                           // 人流位置可实测，但 tripsPerHour 是用户估的（E2），
                           // 阈值又是工程默认（E3）——整维不可能高于最低那一级
                           evidence = combine(*(model.humanFlows.map { it.evidence } + params.evidence)
                                                .toTypedArray()),
                           issues = issues)
}
```

**栅格契约（v1.9 明确，这三条错了不会让测试变红，只会让所有房间都显得更安全）**：

1. **`hot` 与 `grid` 必须同参数**：`buildHotZoneGrid(model.humanFlows, cellMm)` 与 `buildGrid(model, cellMm)` 都用同一个 `cellMm`，且 `originX/originZ` 都取房间包围盒的左下角。两者尺寸不一致时 `indexOf` 会算出偏移一位的下标，**不报错、不越界，只是判错格**。最省的做法是让 `buildHotZoneGrid` 直接接收 `grid: Grid`，从结构上消掉这个可能。
2. **`indexOf` 越界时必须返回 `-1`，调用方必须判**：

```kotlin
/** 格心落点；点在包围盒外返回 -1 —— 不许 clamp 到最近的格 */
fun Grid.indexOf(p: Vec2): Int
```

`catPath` 是调用方给的，P02b 换成 A\* 之前它可能就是一条穿过墙外的直线。任何一个没判 `-1` 的下标访问都会抛 `ArrayIndexOutOfBounds` 或者（更糟）读到相邻行的格。**`hot[-1]` 在 Kotlin 里会抛异常，这是好事；`reach[-1]` 也一样。但别用 `coerceIn` 把它"修"成一个合法下标。**

3. **`mid` 落在不可通行格（墙格）时的语义**：仍按"无退路"处理（`reach` 从墙格出发 BFS 只会得到它自己）。方向保守——宁可说"这里没退路"，不要说"有"。T-15 的合成直线在空房间里没有墙，碰不到这条；P02b 接入真实路径后才会遇到。

**两个附加扣分项的定义（v1.7 补入，此前只有调用没定义）**：

```kotlin
/** 猫的食/水/砂盆摆在人的必经线上 —— 三个 300mm 内的判定合成一条 */
fun resourceOnHumanFlow(model: RoomModel, params: JumpParams): Boolean =
    model.resources.any { rp ->
        model.humanFlows.any { flow ->
            distanceToPolyline(rp.pos, flow.polyline) < params.resourceOnFlowMm   // E3，v1.10 从硬编码提出来
        }
    }

/** 猫从休息点到砂盆，路上是否要穿过厨房或玄关 */
fun litterPathCrossesKitchenOrEntry(model: RoomModel): Boolean {
    val litters = model.resources.filter { it.type == ResourceType.LITTER }
    val rests   = model.resources.filter { it.type == ResourceType.REST }
    if (litters.isEmpty() || rests.isEmpty()) return false
    val bad = model.zones.filter { it.role == ZoneRole.KITCHEN || it.role == ZoneRole.ENTRY }
    if (bad.isEmpty()) return false
    return rests.any { rp ->
        val l = litters.minBy { distance(it.pos, rp.pos) }
        sampleSegment(rp.pos, l.pos, 100.0).any { p -> bad.any { contains(it.polygon, p) } }
    }
}
```

这两条用**直线采样**近似路径，不做寻路：直线穿过厨房而真实路线绕开了的情况是存在的，所以它会**多报**（把一段其实没问题的路判成要穿厨房）。方向是保守的——宁可多说一句"建议挪一下砂盆"，也不会漏掉一条真要穿厨房的路。真正的可通行距离等 P02b 有了 A\* 再替换。

### 7.3 为什么冲突要乘退路，而不是简单计人流量

**这一条来自用户的直接反馈**：*"猫怕被堵在没有安全感的地方，最怕被堵在人多的地方。"*

原公式只数"动线有多少比例压在人流热区上"，等于假设**人流的伤害是线性的**。但它其实取决于猫有没有退路：

| 场景 | 实际体验 | 原公式 | 现公式 |
|---|---|---|---|
| 走廊中央，两侧是墙 | 人被堵在通道里，猫只能贴墙僵住 | 与下者同分 | ×2 |
| 茶几旁，一步就能钻到沙发底 | 惊一下，但随时能撤 | 与上者同分 | ×1 |

这和维度三（藏身与逃逸）不重复，两者是**乘积关系而非并列关系**：

- 维度三问：**整个家有足够的退路吗**（全局密度、死胡同数量）
- 维度四问：**最危险的那几段路上，退路在哪**（局部、逐段）

一个家可以"藏身点总数达标"却仍然在一条没有出口的过道上失分——因为达标靠的是卧室里的三个柜底，而客厅那条路一个都没有。**这正是"平均值掩盖局部灾难"的典型，也是体检类工具最该抓的东西。**

**参数**（E3，可在 UI 覆盖）：

| 参数 | 默认 | 含义 |
|---|---|---|
| `refugeEscapeMm` | 1500 | 冲突点上多远内有可用藏身处，算"有退路"。1.5m 约等于猫在 0.3 秒内能到达的距离 |
| `exposedWeight` | 2.0 | 无退路时的权重倍数。**上限受 `ratio` clamp 到 1.0 约束**，不会出现负分 |
| `resourceOnFlowMm` | 300 | 资源点离人流动线多近算"摆在人必经线上"（−4 分）。**v1.10 从函数体里的硬编码提出来** |

**为什么是 2.0 而不是 3.0**：`ratio` 超过 1 就 clamp，权重越大越容易出现"整条动线都在热区"直接归零，那样维度四就只剩 0 和 20 两个值，失去区分度。2.0 让"部分暴露"仍能被读出程度。

**证据等级**：人流位置 E1、`tripsPerHour` E2（用户估）、`refugeEscapeMm` E3。

---

## 8. 维度五：感知负荷（15 分）

```kotlin
fun computeSensory(model: RoomModel, params: JumpParams): DimensionResult {
    // 若用户未标注任何 noise 源 → 整维 E4
    if (model.sources.none { it.type == SourceType.NOISE }) {
        return DimensionResult(score = null, evidence = Evidence.E4_UNKNOWN,
                               message = "请标注家中的洗衣机、冰箱、门铃位置")
    }

    var score = 15.0
    val noiseSources = model.sources.filter { it.type == SourceType.NOISE }

    // 每个资源点只判一次。休息点权重高于其它资源点。
    // 注意：不能写成 restPoints + model.resources —— 休息点本身就在 resources 里，
    // 相加会让同一个猫窝被计两次，一台洗衣机就扣满 6 分上限。
    val restDeduct  = 3.0
    val otherDeduct = 1.5
    val capDeduct   = 6.0

    var noiseDeduction = 0.0
    val issues = mutableListOf<Issue>()
    for (rp in model.resources) {                       // 只遍历一次，天然按点去重
        val near = noiseSources.firstOrNull {
            distance(it.pos, rp.pos) < params.noiseRadiusMm
        } ?: continue
        val d = if (rp.type == ResourceType.REST) restDeduct else otherDeduct
        noiseDeduction += d
        issues += Issue(
            text = "${near.label} 距 ${rp.type} 过近（< ${params.noiseRadiusMm.toInt()} mm）",
            deduction = d,
            evidence = combine(near.evidence, Evidence.E3_DEFAULT)   // 半径是 E3
        )
    }
    noiseDeduction = minOf(noiseDeduction, capDeduct)
    score -= noiseDeduction
    ...
    return DimensionResult(score = score.coerceIn(0.0, 15.0),
                           // 噪声源位置是用户标的，半径是 E3（或用户校准后的等级）—— 整维不低于它
                           evidence = combine(*(noiseSources.map { it.evidence } + params.evidence)
                                                .toTypedArray()),
                           issues = issues)
}
```

**为什么休息点权重是 3.0、其它资源点 1.5**：噪声对睡眠的伤害远大于对进食的伤害，猫会因此放弃那个窝——这是"藏身点消失"的真实成因。1.5 是工程默认值（E3），与其余阈值同级，可被用户覆盖。

**这条公式原先是错的**：旧写法 `for (rp in restPoints + model.resources)` 把休息点在一个列表里出现两次，一个猫窝靠近一台洗衣机就 `3 + 3 = 6`，直接扣满上限。现已改为单次遍历，**重复计分在结构上不可能发生**——这比"记得减去一次"更可靠。

**6 分上限只作用于总分，不作用于 `Issue` 列表。** 受影响的点超过 4 个时，`issues` 逐条列出（每条都可点开定位），但扣分停在 6。报告上要能看出"整整一片区域都吵"，而不是只显示扣了 6 分就没了线索。

对应用例见 §10 T-11。

### 8.1 强光与气味本轮不采集（v1.8 明确）

`SourceType` 保留 `STRONG_LIGHT` / `ODOR` 两个枚举值，但 **P03 的 UI 不提供这两类输入**，`computeSensory` 也只读 `NOISE`。

理由：光与气味要算得有意义，需要朝向、玻璃类型、日照时长或通风路径——这些数据采集成本高，而它们对 15 分的贡献远小于噪声（猫对突发噪声的应激是可观察、可复现的；"西晒"对猫的影响在样本里没有一致说法）。

**为什么不实现但保留枚举**：删掉枚举，将来加回来要改数据格式和 P04 的 JSON；保留枚举、UI 不暴露，改动收敛在一处。**但绝不能让用户标了强光却静默忽略**——用户标了就该有反馈，宁可不在界面上给这个选项。这是"未实现"与"假装实现"的分界。

---

## 9. 证据等级引擎

### 9.1 传播规则

```kotlin
val Evidence.rank: Int get() = when (this) {
    E1_MEASURED -> 0
    E2_OBSERVED -> 1
    E3_DEFAULT  -> 2
    E4_UNKNOWN  -> 3
}

/** 结论等级 = 全部输入中最低的一级 */
fun combine(vararg e: Evidence): Evidence = e.maxBy { it.rank }
```

### 9.2 第一问：窗台能否往返

```kotlin
data class Answer(val text: String, val evidence: Evidence, val observationTask: String?)

fun q1WindowRoundTrip(model: RoomModel, v: VerticalResult, params: JumpParams): Answer {
    val sill = model.platforms.firstOrNull { it.note == "window_sill" }
        ?: return Answer("待观察", Evidence.E4_UNKNOWN, "请在空间中标注窗台位置")

    // ① 先判证据缺失，再判可达性。
    //    窗台存在但高度未知时，tripIds 里必然没有它——若先算 ok 就会输出
    //    「不能往返」+「待观察」这种自相矛盾的组合，且 observationTask 为空。
    if (sill.evidence == Evidence.E4_UNKNOWN) {
        return Answer("待观察", Evidence.E4_UNKNOWN, "请测量窗台离地高度与进深")
    }

    // ② 可达性判定
    val ok = sill.id in v.tripIds

    // ③ 结论等级 = 窗台证据等级 ⊕ 阈值证据等级
    val e = combine(sill.evidence, params.evidence)

    // ④ 文案随等级变化：E3 必须显式声明"按参数推定"，不能说得像事实
    val text = when {
        e == Evidence.E3_DEFAULT && ok  -> "按当前参数，预计可往返"
        e == Evidence.E3_DEFAULT && !ok -> "按当前参数，预计不能往返"
        ok                              -> "能往返"
        else                            -> "不能往返"
    }

    return Answer(
        text = text,
        evidence = e,
        observationTask = if (e == Evidence.E3_DEFAULT)
            "结论基于未校准的跳跃阈值；可用零食引导观察三天，看猫是否主动上窗台" else null
    )
}
```

**三条硬规则**：

1. **先处理 `E4`，后判可达性。** `E4` 平台上不存在"能/不能"这个问题，因为算不出来。在 E4 状态下输出任何确定性文案都是错的。
2. **`E4` 时 `text` 必须是「待观察」，且 `observationTask` 非空。**
3. **`E3` 状态下文案必须带「按当前参数，预计」前缀。** 理由：这句话会被养猫人当作结论转发给家人，语气的确定性必须和证据强度匹配。`E1`/`E2` 时才允许直接说「能往返」。

**对应用例见 §10 T-07**（共四例：E1+E3、无窗台、**已标注但高度未测量**、阈值已校准）。

### 9.3 第二问：最大单步（按实际路线）

```kotlin
/** 路线节点，按猫实际经过的顺序排列。首节点为地面，platformId = "ground"。 */
data class RouteNode(
    val platformId: String,
    val yMm: Double,
    val evidence: Evidence
)

data class Step(val fromId: String, val toId: String, val deltaMm: Double)  // deltaMm = to.y - from.y

fun q2MaxSingleStep(route: List<RouteNode>, params: JumpParams): Answer {
    // ① 路线不足两节点，没有"一步"可言
    if (route.size < 2) {
        return Answer("待观察", Evidence.E4_UNKNOWN, "请先生成一条从地面出发的动线")
    }

    // ② 只取相邻节点。不是全平台两两组合。
    val steps = route.zipWithNext { a, b -> Step(a.platformId, b.platformId, b.yMm - a.yMm) }
    val worst = steps.maxBy { abs(it.deltaMm) }

    val e = combine(params.evidence, *route.map { it.evidence }.toTypedArray())
    val rise = worst.deltaMm
    val limit = if (rise >= 0) params.maxUpMm else params.maxDownMm
    val fails = abs(rise) > limit

    val text = if (fails) {
        "最大单步 ${abs(rise).toInt()} mm（${worst.fromId} → ${worst.toId}），" +
            "超出当前阈值 ${limit.toInt()} mm，这一步会失败"
    } else {
        "最大单步高差 ${abs(rise).toInt()} mm（${worst.fromId} → ${worst.toId}）"
    }

    return Answer(
        text = text,
        evidence = e,
        observationTask = if (e == Evidence.E3_DEFAULT)
            "结论基于未校准的跳跃阈值；可用零食引导观察三天，看猫是否主动上窗台" else null
    )
}
```

**为什么必须按实际路线、而不是「`A_trip` 内所有平台对」**：

1. **全平台对会报出猫根本不经过的一跳。** 柜顶到吊柜顶也许高差 1400mm，但猫的动线里没这一段——报"最大单步 1400"，用户看着自己的窗台却找不到问题在哪。
2. **这个数字的唯一用途是在剖面上被指出来。** 方案文档第四幕那张剖面图标着「高差 420 ← 全程最大单步」，它必须对应路线上真实存在的那一段，否则图与数对不上，一眼就被看穿。
3. **它是"处方是否成立"的判据。** 改造后路线接通了，但如果路径上有一段 920mm 的跨度，猫其实过不去——这时 `q2` 必须报"会失败"，而不是因为整体可往返就报成功。

`route` 的首节点固定为地面：`RouteNode("ground", 0.0, Evidence.E1_MEASURED)`——地面高度永远已知，这是整条动线里唯一不需要测量的锚点。

**第二问与第一问的关系**：Q1 回答"能不能到"，Q2 回答"哪一跳最危险"。两者都可能同时为真——**能到，但路径上有一段非常勉强**，这正是改造方案需要再调的地方。

### 9.4 第三问：柜门还能否完全打开（P03 实现，本轮只定模型）

> **规格缺口补入（v1.4）。** 此前第三问只存在于方案文档的产品描述里，算法规格中没有数据模型与判定规则，导致实测数据无处安放。本节补齐。

**为什么这一问要算，而不是只让用户自己看**：因为改造动作往往发生在门前那块地上——一条踏板、一个猫窝。用户看着"还有空隙"就放下了，实际门已经开不到 90°。**算法的作用是在他放下之前就告诉他。**

```kotlin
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

enum class DoorStatus { FULL, TIGHT, BLOCKED, NOT_APPLICABLE }

data class DoorResult(
    val clearOpeningDeg: Double,      // 最大可开角度
    val status: DoorStatus,
    val blockerId: String?,           // 第一个挡住它的对象
    val evidence: Evidence,
    val observationTask: String?
)

data class DoorParams(
    val fullOpenDeg: Double = 90.0,   // ≥ 此值视为"够用"
    val usableDeg: Double = 60.0      // < 此值视为"基本打不开"
)
```

**判定**：

```kotlin
fun doorOpening(door: CabinetDoor, model: RoomModel, p: DoorParams): DoorResult {
    if (door.side == SwingSide.UP_OVER)
        return DoorResult(180.0, DoorStatus.NOT_APPLICABLE, null, door.evidence, null)

    // 扫掠扇形：圆心 hinge，半径 leafWidthMm。
    // v1.8 修正：用**短弧**的有符号转角表示扇区，不能用 min/max 取角度区间。
    // 反例：closedDir = 350°、openDir = 80°（跨零的右侧开门），min/max 得到 [80°, 350°]，
    // 正好把真实扇区 [350°, 440°] 取成了它的补集——门开 90° 里所有障碍都被判"在扇区外"。
    val sweep = ((door.openDirDeg - door.closedDirDeg) % 360.0 + 540.0) % 360.0 - 180.0
    // sweep > 0：逆时针开门（常见的向上/向左）；sweep < 0：顺时针

    // 障碍候选：所有可站平台 + 所有资源点（踏板、猫窝、食盆都在其中）。带各自的证据等级。
    val obstacles: List<Triple<String, List<Vec2>, Evidence>> =
        model.platforms.filter { it.walkable }.map { Triple(it.id, it.footprint, it.evidence) } +
        model.resources.map { Triple("res:${it.type}@${it.zoneId}", listOf(it.pos), it.evidence) }

    var openDeg = abs(sweep)        // 无遮挡时能开到 openDir
    var blocker: String? = null
    var hitEvidence = door.evidence

    for ((id, poly, sourceEvidence) in obstacles) {
        for (pt in samplePolygon(poly, stepMm = 20.0)) {      // 轮廓按 20mm 采样
            val r = distance(pt, door.hinge)
            if (r > door.leafWidthMm) continue               // 在扫掠半径外，门扫不到
            val bearing = angleOf(door.hinge, pt) - door.closedDirDeg
            // 归一到"沿开门方向的转角"：0 = 仍在关闭位置，|sweep| = 完全打开
            val delta = if (sweep >= 0) bearing else -bearing
            val reach = ((delta % 360.0) + 360.0) % 360.0
            if (reach < openDeg) {                           // 门转到这个角就撞上了
                openDeg = reach
                blocker = id
                hitEvidence = combine(door.evidence, sourceEvidence)
            }
        }
    }

    val status = when {
        blocker == null                          -> DoorStatus.FULL
        openDeg >= p.fullOpenDeg                 -> DoorStatus.FULL
        openDeg >= p.usableDeg                   -> DoorStatus.TIGHT
        else                                     -> DoorStatus.BLOCKED
    }

    return DoorResult(
        clearOpeningDeg = openDeg,
        status = status,
        blockerId = if (status == DoorStatus.FULL) null else blocker,
        // v1.8：障碍物自己的证据也是输入。原来是 combine(door.evidence, E1) 恒等于 door.evidence
        evidence = if (blocker == null) door.evidence else combine(door.evidence, hitEvidence),
        observationTask = if (blocker != null && hitEvidence == Evidence.E4_UNKNOWN)
            "请核对挡住这扇门的物体位置" else null
    )
}
```

**三条硬规则**：

1. **输出的是角度，不是"能/不能"。** 「能开到 73°」比「不能全开」有用得多——73° 其实还能取东西，用户不需要改。只有落到 `BLOCKED` 才需要动作。这也是这个功能的分寸所在。
2. **`blockerId` 必须指出是谁挡的。** 只说"门打不开"，用户找不到原因。要能说"是你新放的那条踏板"。
3. **`UP_OVER`（上翻门）直接跳过。** 它不占地面，算进来会产生假警报。`NOT_APPLICABLE` 在报告上不显示这一行。

**与改造闭环的关系**：这是唯一一个**会否决改造方案**的维度。用户把踏板拖到门前，`doorOpening` 从 `FULL` 掉到 `BLOCKED`，界面必须立刻反馈"这条踏板会让柜门开不到 40°"。**没有这个反馈，产品就会引导用户做出一个毁掉自己柜子的改造。**

### 9.5 报告上的呈现

| 等级 | 徽章 | 颜色 |
|---|---|---|
| E1 | 实测 | `#2E7D8F` |
| E2 | 主人观察 · 样本 1 次 | `#6B6B66` |
| E3 | 默认参数（可改） | 虚线框 `#8A8A83` |
| E4 | 待观察 | `#C08A2E` + 任务按钮 |

### 9.6 未封窗安全警告（v1.7 新增，不参与评分）

在中国高层住宅里，猫坠楼是头号意外。`Platform.safe = false` 只覆盖了"窗外空调外机当落脚点"这一种，**没覆盖"窗能开、且没有纱窗"**——那是绝大多数坠楼的真实成因。

```kotlin
/** 不参与任何维度评分，只产出警告；与"柜门被堵死"同级 */
fun windowWarnings(model: RoomModel): List<Issue>
```

| 条件 | 输出 |
|---|---|
| `openable && !hasScreen && evidence != E4` | **安全警告**（红色，置顶）：「${id} 可开启且无纱窗/防护网，建议加装」 |
| `evidence == E4` | 观察任务：「确认 ${id} 是否可开启、有无纱窗」，**不报警** |
| `!openable` 或 `hasScreen` | 无输出 |

**为什么必须不参与评分**：它是**人身安全**问题，不是"这家人猫相处得好不好"的问题。把它折进 100 分里，会让"坠楼风险"和"猫爬架少一层"在同一个数字里相抵——那是评测体系里最不能犯的错。同理，`safe = false` 也是先弹警告、再在维度一里扣分，两件事分开。

**E4 默认值的理由**：`WindowOpening` 的 `evidence` 默认 `E4_UNKNOWN`。没看过就不能断言"没封窗"——否则每个用户一进门就被四条红色警告糊脸，产品立刻失去可信度。

---

## 10. 单元测试

**这十六条必须全部通过才能进入 UI 开发。** 其中 T-03（并查集与单级踏板）、T-04（上跳方向）、T-07（E4 不输出确定答案）、T-11（噪声重复计分）、T-13（柜门按扫掠扇形而非中心点判定）、T-14（地面不得建成平台）、T-15（冲突段按退路加权）七条锁死的是规格评审中确认的真实错误，**任何一条被"优化"掉，整套评分就在骗人**。

| 轮次 | 落地的测试 |
|---|---|
| **P01（已完成）** | T-01、T-02、T-03、T-04、T-07、T-08、T-09、T-10、T-14 |
| **P02 · M1（无栅格）** | T-05、T-06、T-11、T-12、T-13 |
| **P02 · M2（栅格）** | T-15 |

**T-15 是 v1.6 新增、P02 落地**：维度四在 P01 里完全没有实现，所以它没有回归保护。P02 必须一次写到位——`computeConflict` 一旦按旧的线性公式落地，后面所有关于"猫被堵在过道上"的演示都是错的，而它的分数看起来完全正常。

M1 / M2 分开验收的理由：M1 的错误是公式错，M2 的错误是**几何错（墙在哪、格怎么铺）**，两类错误的排查方式完全不同。混在一轮里，`:core:test` 一红就分不清是哪一类。

### T-01 空房间

```kotlin
@Test fun `empty room scores zero on vertical`() {
    val m = room(5.0, 5.0, platforms = emptyList())
    val r = computeVertical(m, ADULT_PARAMS)
    assertEquals(0.0, r.score, 1e-6)
    assertEquals(0.0, r.roundTripRatio, 1e-6)
}
```

### T-02 单柜 85cm

```
房间 5000×5000 = 25㎡
柜子 1200×500 = 0.6㎡ @ y=850
```
- `A_total = 0.6㎡`，`A_trip = 0.6㎡`（850 ≤ 900 上得去，850 ≤ 1800 下得来）
- `R_trip = 1.0`，`C_net = 1.0`
- `Cov = 0.6 / 25 = 0.024` → `0.024 / 0.08 = 0.3`
- `raw = 25 × (0.45×1.0 + 0.20×1.0 + 0.35×0.3) = 25 × 0.755 = 18.875`
- 无扣分

```kotlin
@Test fun `single 850mm cabinet`() {
    val r = computeVertical(oneCabinet(850.0), ADULT_PARAMS)
    assertEquals(18.875, r.score, 1e-3)
    assertEquals(1.0, r.roundTripRatio, 1e-6)
}
```

### T-03 两个 2m 高柜并排 → **并查集回归 + 改造连通性**

本组共三个用例，共用同一套几何。**三例必须一起通过**，只过第一个说明不了任何事。

**固定几何（全部 mm，房间 5000×5000）**：

| 平台 | footprint | y | 说明 |
|---|---|---|---|
| `cab_1` | x∈[1000,2200], z∈[1000,1500] | 2000 | 1200×500 = 0.6㎡ |
| `cab_2` | x∈[2200,3400], z∈[1000,1500] | 2000 | 与 `cab_1` 足迹相接，gap = 0 |
| `step_a` | x∈[1000,1600], z∈[1600,1900] | 600 | 600×300 = 0.18㎡，离 `cab_1` 100mm（z 向） |
| `step_b` | x∈[1000,1600], z∈[1900,2200] | 1300 | 600×300 = 0.18㎡，与 `step_a` 相接，离 `cab_1` 400mm |

#### 用例 1：没有踏板

- 两柜彼此可达（Δy=0, gap=0），但地面够不到（2000 > 900），下落也回不到地面（2000 > 1800）
- 并查集会给出「一个 1.2㎡ 的大连通块」→ `R_trip` 虚高；正确结果 `A_trip = 0`
- `Cov = 1.2 / 25 = 0.048` → `0.048 / 0.08 = 0.6`
- `raw = 25 × (0 + 0 + 0.35×0.6) = 5.25`
- 扣分：`存在 y>1200 且不在 A_trip` → −4；`A_total>0 且 R_trip<0.2` → −3
- `5.25 − 7 = −1.75` → **clamp 到 0**

```kotlin
@Test fun `two adjacent 2m cabinets are not reachable from ground`() {
    val r = computeVertical(twoAdjacentCabinets(), ADULT_PARAMS)
    assertEquals(0.0, r.roundTripRatio, 1e-6)
    assertEquals(0.0, r.aTripMm2, 1e-6)
    assertEquals(0.0, r.score, 1e-6)          // clamp 后
    assertEquals(listOf("cab_1", "cab_2"), r.unreachableHighPlatformIds)
}
```

#### 用例 2：只加一块 600mm 踏板 → **柜顶仍然不可达**

这是原文档写错的地方。`step_a` 到 `cab_1` 的 Δy = 2000 − 600 = **1400 > 900**，够不到。
旧断言 `roundTripRatio > 0.0` 会被 `step_a` 自己满足（它 600mm，上下都通），于是**高柜依旧不可达却测试通过**。

而且这个用例恰好暴露一个真实的非对称性：`cab_1 → step_a` 的边是**存在**的（下落 Δy = −1400，1400 ≤ 1800，gap 100 ≤ 1000），所以 `cab_1 ∈ Reach_down` 但 `cab_1 ∉ Reach_up`。
**只要求"某一方向可达"的实现会把它算进去**，交集才不会。

```kotlin
@Test fun `a single low step reaches nothing but itself`() {
    val r = computeVertical(twoAdjacentCabinets() + stepA(), ADULT_PARAMS)

    // 踏板自己可往返
    assertEquals(setOf("step_a"), r.tripIds)

    // 柜顶不可达 —— 这才是本用例的目的
    assertFalse("cab_1" in r.tripIds)
    assertFalse("cab_2" in r.tripIds)
    assertEquals(listOf("cab_1", "cab_2"), r.unreachableHighPlatformIds)

    // 但 cab_1 落在 Reach_down 里：落差 1400 ≤ 1800，跳得下来、上不去
    // （实现无法直接读到 reachDown，此处只断言结果：不在 trip 内）
    assertTrue(r.roundTripRatio < 0.2)        // 0.18/1.38 ≈ 0.1304 → 触发 −3
}
```

#### 用例 3：600mm + 1300mm 两级踏板 → **柜顶接通**

`地面 → 600 → 1300 → 2000`，每级 Δy 均为 700 ≤ 900，水平间隙均 ≤ 600。
四块平台全部进入 `A_trip`：

- `A_total = 0.6×2 + 0.18×2 = 1.56㎡`，`A_trip = 1.56㎡` → `R_trip = 1.0`
- 连通块为单一分量 → `C_net = 1.0`
- `Cov = 1.56 / 25 = 0.0624` → `0.0624 / 0.08 = 0.78`
- `raw = 25 × (0.45 + 0.20 + 0.35×0.78) = 25 × 0.923 = 23.075`
- 无扣分（`unreachableHigh` 为空、`R_trip` 不低、无窗台、全 safe）→ `score = 23.075`

```kotlin
@Test fun `two steps of 600 and 1300 connect both cabinet tops`() {
    val r = computeVertical(twoAdjacentCabinets() + stepA() + stepB(), ADULT_PARAMS)

    assertEquals(setOf("cab_1", "cab_2", "step_a", "step_b"), r.tripIds)
    assertEquals(1.0, r.roundTripRatio, 1e-6)
    assertEquals(1.0, r.networkCohesion, 1e-6)
    assertEquals(23.075, r.score, 1e-3)
    assertTrue(r.unreachableHighPlatformIds.isEmpty())
}
```

**这三例的价值不在数值，在于它们把"改造是否真的接通了目标"变成了可断言的事实。** 处方功能本质上就是自动搜索一组能通过用例 3 的踏板组合——如果用例 3 不可靠，整个"改造前后对比"就是编的。

### T-04 上跳方向误判 → **公式符号回归**

```
起点平台 y=850，目标平台 y=2850，Δy = +2000
```

- **旧公式（错误）**：`dy ≤ maxDown` → `−2000 ≤ 1800` 成立 → 误判为合法下落
- **新公式**：`dy > levelBand` → 走 `up` 分支 → `2000 ≤ 900` 不成立 → **无边**

```kotlin
@Test fun `a 2m upward jump must not pass the down branch`() {
    val a = platform("a", y = 850.0)
    val b = platform("b", y = 2850.0)
    assertFalse(edgeExists(a, b, ADULT_PARAMS),
        "2m 上跳不能被 down 分支放行")
    assertFalse(edgeExists(b, a, ADULT_PARAMS),
        "2m 下落超过 maxDown 也不应放行")
}
```

### T-05 资源分离

```
食 (1000,1000) 与 砂 (1200,3000) 同房间，距离 2000
```

- 同房间 −6 → 14
- 距离 2000 ≥ 1500，不扣
- `score = 14.0`

```kotlin
@Test fun `food and litter in same room`() {
    assertEquals(14.0, computeResources(m, ADULT_PARAMS).score.unwrap(), 1e-6)
}
```

> `DimensionResult.score` 是 `Double?`（§4.3：null = 证据不足，不是 0 分），所以断言必须走 `unwrap()`。旧版这里写成 `.score` 会编译不过——**这不是笔误，是 §4.3 的返回类型决定的**，不要为了让它编译过去而把 `score` 改成非空。

再加一个水碗 `(1000,1600)`，F–W 距离 600 < 1000 → −3 → `11.0`

**多猫不改变 T-05**：本例 1 只猫、1 个砂盆，满足"砂盆 ≥ 猫数"（§5.1）；N+1 只是建议文案，不扣分。

### T-06 死胡同

```
储藏间 1.8×2.0，一个 800mm 门洞，内含猫窝（逃逸路径 = 1）
全屋 25㎡，只有这 1 个藏身点（需 ≥ 2 个）
```

- 逃逸路径 1 → −2
- 死胡同 → −3
- 藏身点密度不足 → −4
- `20 − 9 = 11.0`

### T-07 证据等级传播

```kotlin
@Test fun `E1 measurement plus E3 default yields E3 conclusion`() {
    val a = q1WindowRoundTrip(modelWithSill(875.0, Evidence.E1_MEASURED), v, ADULT_PARAMS)
    assertEquals(Evidence.E3_DEFAULT, a.evidence)
    assertEquals("按当前参数，预计可往返", a.text)      // 不是"能往返"
    assertNotNull(a.observationTask)
}

@Test fun `unknown sill yields E4 and never a yes-no answer`() {
    val a = q1WindowRoundTrip(modelWithoutSill(), v, ADULT_PARAMS)
    assertEquals(Evidence.E4_UNKNOWN, a.evidence)
    assertEquals("待观察", a.text)
    assertNotNull(a.observationTask)
}

/** 窗台已标注、但高度还没量：不能被判成"不能往返" */
@Test fun `marked but unmeasured sill yields E4 not a negative answer`() {
    val a = q1WindowRoundTrip(
        modelWithSill(yMm = 0.0, evidence = Evidence.E4_UNKNOWN), v, ADULT_PARAMS
    )
    assertEquals(Evidence.E4_UNKNOWN, a.evidence)
    assertEquals("待观察", a.text)
    assertFalse(a.text.contains("不能"))
    assertNotNull(a.observationTask)
}

/** 校准后的阈值可以把结论抬到 E2，文案也随之变得确定 */
@Test fun `calibrated jump params raise the conclusion to E2`() {
    val calibrated = ADULT_PARAMS.copy(evidence = Evidence.E2_OBSERVED)
    val a = q1WindowRoundTrip(modelWithSill(875.0, Evidence.E1_MEASURED), v, calibrated)
    assertEquals(Evidence.E2_OBSERVED, a.evidence)
    assertEquals("能往返", a.text)
    assertNull(a.observationTask)
}
```

### T-08 不安全平台

```kotlin
@Test fun `unsafe platform is excluded but still flagged`() {
    val r = computeVertical(room + acUnitOutsideWindow(), ADULT_PARAMS)
    assertEquals(0.0, r.aTotalMm2, 1e-6)          // 不计入面积
    assertTrue("ac_unit" in r.unsafePlatformIds)  // 但要有安全警告
}
```

### T-09 边界抖动

```kotlin
@Test fun `threshold comparison is stable at exactly 900`() {
    assertTrue(edgeExists(platform("a", 0.0), platform("b", 900.0), ADULT_PARAMS))
    assertFalse(edgeExists(platform("a", 0.0), platform("b", 901.0), ADULT_PARAMS))
}
```

### T-10 圆整

```kotlin
@Test fun `final score rounds to one decimal`() {
    assertEquals(18.9, round1(18.875))
}
```

### T-11 噪声去重 → **重复计分回归**

一个猫窝靠近一台洗衣机，只能扣 3 分。若按 `restPoints + model.resources` 遍历，同一个窝出现两次，一台洗衣机就扣满 6 分上限——**家电稍有噪音，整维就归零，报告会失去分辨力**。

```kotlin
@Test fun `one nest near one washing machine deducts exactly 3`() {
    val m = model(
        resources = listOf(rest("nest", pos = Vec2(1000.0, 1000.0))),
        sources  = listOf(noise("washer", pos = Vec2(1500.0, 1000.0)))   // 距离 500 < 2000
    )
    val r = computeSensory(m, ADULT_PARAMS)
    assertEquals(12.0, r.score.unwrap(), 1e-6)      // 15 − 3，不是 15 − 6
    assertEquals(1, r.issues.count { "washer" in it.text })
}

@Test fun `nest plus bowl near one noise source deducts four point five`() {
    // 同一噪声源同时覆盖一个窝（3.0）与一个食盆（1.5）
    assertEquals(10.5, computeSensory(m2, ADULT_PARAMS).score.unwrap(), 1e-6)
}

@Test fun `deduction is capped at six`() {
    // 一个窝 + 一个食盆 + 一个水碗，全部落在同一噪声半径内 → 3 + 1.5 + 1.5 = 6，恰好等于上限
    // 再加一个砂盆仍在半径内 → 仍为 6，不得变成 7.5
    assertEquals(9.0, computeSensory(m3, ADULT_PARAMS).score.unwrap(), 1e-6)
}
```

### T-12 落点净空 → **P02 验收**

> **本轮（P01）不实现判定，只保证 `clearanceMm` 字段存在、`Fixtures` 一律传 `null`、且 T-01～T-04 的结果不受影响。** 净空规则在 P02 落地，GLB 自动求净空在 P04 验收（§4.6）。

```kotlin
@Test fun `a platform with insufficient headroom is excluded from usable`() {
    // 柜面 850mm 可达，但上方吊柜只留 180mm 净空 → 猫落不进去
    val r = computeVertical(
        oneCabinet(850.0) + platform("hob", y = 850.0, clearanceMm = 180.0), ADULT_PARAMS
    )
    assertTrue("hob" in r.clearanceBlockedIds)
    assertEquals(600000.0, r.aTotalMm2, 1e-6)       // 只有柜子计入，hob 被排除
    assertTrue("hob" !in r.tripIds)
}

@Test fun `unmeasured headroom keeps the platform and only raises a hint`() {
    val r = computeVertical(oneCabinet(850.0), ADULT_PARAMS)   // clearanceMm = null
    assertTrue(r.clearanceBlockedIds.isEmpty())
    assertTrue("cab_1" in r.unverifiedClearanceIds)
    assertEquals(18.875, r.score, 1e-3)             // 分数与 T-02 完全一致，不被未测量拖累
}

@Test fun `all platforms blocked by headroom still reports why`() {
    val r = computeVertical(oneCabinet(850.0, clearanceMm = 120.0), ADULT_PARAMS)
    assertEquals(0.0, r.score, 1e-6)
    assertEquals(listOf("cab_1"), r.clearanceBlockedIds)   // 早退分支也要给解释
}
```

`Fixtures.oneCabinet` 的签名定为 `oneCabinet(y: Double, clearanceMm: Double? = null)`。

### T-13 柜门开合 → **P02 验收（v1.4 新增；v1.7 重写坐标）**

> **v1.4 的坐标算不通，已重算。** 原文写「踏板角落在 (2350, 850)，距转轴 460 > 450」，但 `(2350−2000, 850−600)` 的模长是 **430.1**，小于扇宽 450 —— 它其实扫得到，断言与注释自相矛盾。第二、三、五例同病。下表是逐点核算后的坐标，**照抄，不要再改**。

**固定装置**：转轴 `(2000, 600)`、`leafWidthMm = 450`、`closedDirDeg = 0`（+x）、`openDirDeg = 90`（+z）。扇区 = 四分之一圆盘，θ∈[0°, 90°]，r ≤ 450。

`modelWithStepAt(center)`：踏板 id `step_1`，footprint **600（x）× 300（z）居中于 center**，`yMm = 400`。

| 用例 | 踏板中心 | 侵入扇区的最近点 | 20mm 采样复算 | 期望 |
|---|---|---|---|---|
| 1 无遮挡 | — | — | `90.0°` | `FULL`、`blockerId = null` |
| 2 擦到外缘 | `(2450, 1158)` | 底边 `(2170, 1008)` | **`67.38°`** | `TIGHT`、`60..89.9`、`step_1` |
| 3 压在门前 | `(2200, 800)` | 底边 `(2440, 650)` | **`6.48°`** | `BLOCKED`、`< 60`、`step_1` |
| 4 上翻门 | 同用例 3 | — | — | `NOT_APPLICABLE`、`blockerId = null` |
| 5 半径外 | `(2000, 1250)` | 最近点 `(2000, 1100)`，r = **500** | 无命中 | `FULL`、`blockerId = null` |

```kotlin
@Test fun `empty floor in front of a door yields full opening`() {
    val r = doorOpening(wardrobeDoor(), modelWithoutObstacles(), DOOR_PARAMS)
    assertEquals(90.0, r.clearOpeningDeg, 1e-6)
    assertEquals(DoorStatus.FULL, r.status)
    assertNull(r.blockerId)
}

/** 踏板的一角侵入扇区 → 开不到 90，但还够用 */
@Test fun `a step intruding into the arc reports how far the door opens`() {
    val r = doorOpening(wardrobeDoor(), modelWithStepAt(Vec2(2450.0, 1158.0)), DOOR_PARAMS)
    assertEquals(DoorStatus.TIGHT, r.status)
    assertTrue(r.clearOpeningDeg in 60.0..89.9)
    assertEquals("step_1", r.blockerId)          // 必须指出是谁挡的
}

/** 踏板直接压在门前 → 基本打不开，改造方案必须被否决 */
@Test fun `a step directly in front of the door blocks it and names the culprit`() {
    val r = doorOpening(wardrobeDoor(), modelWithStepAt(Vec2(2200.0, 800.0)), DOOR_PARAMS)
    assertEquals(DoorStatus.BLOCKED, r.status)
    assertTrue(r.clearOpeningDeg < 60.0)
    assertEquals("step_1", r.blockerId)
}

/** 上翻门不占地面，不得产生假警报 */
@Test fun `an up-over door is not applicable and never flagged`() {
    val r = doorOpening(wardrobeDoor().copy(side = SwingSide.UP_OVER),
                        modelWithStepAt(Vec2(2200.0, 800.0)), DOOR_PARAMS)
    assertEquals(DoorStatus.NOT_APPLICABLE, r.status)
    assertNull(r.blockerId)                      // 门口就算堵死了也不报
}

/** 半径外的东西不算遮挡 —— 防止把"附近有家具"误判成"门被挡" */
@Test fun `an obstacle beyond the leaf radius does not affect the door`() {
    val r = doorOpening(wardrobeDoor(), modelWithStepAt(Vec2(2000.0, 1250.0)), DOOR_PARAMS)
    assertEquals(DoorStatus.FULL, r.status)
    assertNull(r.blockerId)
}
```

`wardrobeDoor()` = `CabinetDoor(id = "wardrobe", hinge = Vec2(2000.0, 600.0), leafWidthMm = 450.0, closedDirDeg = 0.0, openDirDeg = 90.0)`。测试代码里的 `closedDir` / `openDir` 是规格的简写，**以 §9.4 的 `closedDirDeg` / `openDirDeg` 为准**（与 P01 里 `JumpParams(maxUp=…)` 的处理相同）。

> **T-13 第二例是最关键的一例**：踏板确实在门前，但只擦到一个角。如果实现只判断"踏板中心是否在门扇矩形内"，这一例会错判成 `FULL`，进而导致用户放下去之后门只能开到 71° 而产品说没问题。**判定必须基于门扇扫过的扇形与障碍轮廓的几何相交，不是中心点包含。**

### T-14 地面不得建成 Platform → **建模陷阱回归（v1.5 新增）**

```kotlin
@Test fun `a model containing a ground platform is rejected loudly`() {
    assertThrows<IllegalArgumentException> {
        computeVertical(
            model(platforms = listOf(groundSlab(), sofa())), ADULT_PARAMS
        )
    }
}

@Test fun `ground presence would change the answer if it were allowed`() {
    // 这条不是断言"应该不同"，而是把陷阱的代价钉在文档里：
    // 走同一个 fixture，地面进不进 platforms，分数差 4.5 分以上
    val furnitureOnly = computeVertical(model(platforms = listOf(sofa(), sill())), ADULT_PARAMS)
    assertTrue(furnitureOnly.score < 15.0)          // 真实的低分
    assertEquals(14720000.0, furnitureOnly.floorAreaMm2, 1.0)  // 地面在 floorArea 里，不在 platforms 里
}
```

> `Fixtures.kt` 里**不要**提供任何名为 `ground()` 的 `Platform` 构造器。想要表达地面，用 `RoomModel.floorAreaMm2`。这个函数一旦存在，就一定会有人调用它。

### T-15 冲突段按退路加权 → **维度四回归（v1.6 新增；v1.10 定型为六例）**

**六个用例共用同一套装置**（v1.10 以 `Fixtures.kt` 的实际实现为准，v1.7 的 `z=300`、每段 `50mm` 是旧版，已作废）：

| 项 | 值 |
|---|---|
| 房间 | **4000 × 4000**（单 zone `open`），四周周长标墙，`floorAreaMm2 = 16_000_000` |
| 猫路径 | `(0, 1000) → (4000, 1000)`，总长 **4000**，每 **200mm** 一段 = **20 段**，中点 x = 100, 300, …, 3900 |
| 人流动线 | 折线 `(0, 1000) → (2000, 1000)`，`corridorWidthMm = 1000`，`tripsPerHour = 6` |
| 热区实际范围 | 按"无圆端帽"定义，中点 x = 100…1900 的 **10 段**；x = 2100 起 `t > 1` 出热区 |
| 格 | `cellMm = 50`，80 × 80 = 6400 格，`origin = (0, 0)` |
| `refugeEscapeMm` | 1500（= 30 格） |
| `exposedWeight` | 2.0 |

```kotlin
// 本例的藏身点必须过 isRefuge()：hasCeiling = true, enclosedSides = 2, sightOcclusion = 0.6
private fun refugeAt(x: Double, z: Double) =
    refuge().copy(pos = Vec2(x, z), zoneId = "open")

/** 例 1：同一条走廊，靠近猫窝的几米有退路，另一头没有 —— ratio 0.8 */
@Test fun `a shelter within walking distance shelters only the near segments`() {
    val r = computeConflict(mWithHotPath(), straightPath(4000.0),
        listOf(refugeAt(1000.0, 2200.0)), ADULT_PARAMS)
    assertEquals(4.0, r.score.unwrap(), 1e-6)   // 4 段 ×1 + 6 段 ×2 = 3200，ratio 0.8
}

/** 例 2：一个藏身点都没有 */
@Test fun `conflict segment without any shelter counts double`() {
    val r = computeConflict(mWithHotPath(), straightPath(4000.0), emptyList(), ADULT_PARAMS)
    assertEquals(0.0, r.score.unwrap(), 1e-6)   // ratio 1.0 → clamp
}

/** 例 3：藏身点存在，但直线就超出预算 */
@Test fun `a shelter beyond the escape radius does not count as an exit`() {
    val r = computeConflict(mWithHotPath(), straightPath(4000.0),
        listOf(refugeAt(1000.0, 2600.0)), ADULT_PARAMS)   // 直线 1600 > 1500
    assertEquals(0.0, r.score.unwrap(), 1e-6)
}

/** 例 4：藏身点必须满足 isRefuge()，一个空角落不算 */
@Test fun `a spot that fails isRefuge does not count as an exit`() {
    val r = computeConflict(mWithHotPath(), straightPath(4000.0),
        listOf(openCorner().copy(pos = Vec2(1000.0, 1500.0), zoneId = "open")),  // 直线仅 500
        ADULT_PARAMS)
    assertEquals(0.0, r.score.unwrap(), 1e-6)
}

/** 例 5：看着不隔墙，但唯一的门在 3.9m 外 —— 绕过去要 3.9m */
@Test fun `a shelter behind a distant door is not an exit`() {
    val r = computeConflict(mWithHotPath(wall = true), straightPath(4000.0),
        listOf(refugeAt(1000.0, 2400.0).copy(zoneId = "upper")), ADULT_PARAMS)
    assertEquals(0.0, r.score.unwrap(), 1e-6)
}

/** 例 6：过道边上 50mm 就是猫窝 —— 十段全有退路，拿下本维度的实际上界 */
@Test fun `a shelter beside every segment keeps the warm half at single weight`() {
    val r = computeConflict(mWithHotPath(), straightPath(4000.0),
        listOf(refugeAt(1000.0, 1550.0)), ADULT_PARAMS)
    assertEquals(10.0, r.score.unwrap(), 1e-6)  // 10 段 ×1 = 2000，ratio 0.5
}
```

**例 1 的逐段判定**（`S` = 有退路，`x` = 无）：

```text
100:x  300:x  500:x  700:S  900:S  1100:S  1300:S  1500:x  1700:x  1900:x
```

藏身点格 `(20, 44)`，段中点格在行 20。四邻域格距 = `|20 − col| + 24`，预算 30 格 → 需 `|20 − col| ≤ 6` → 中点 x ∈ [700, 1300]，**恰好四段**。这是"局部退路"的真实写照：**同一条走廊上，离窝近的三米安全，离窝远的两米是死路。**

**例 6 的边界余量已实测**：藏身点 z ∈ [1450, 1625] 全部得 10.0，z = 1650 才掉到 8.00（最远的 x=100 与 x=1900 两段超预算）。取 1550 上下各留 75mm 余量，不是卡边界的脆值。z = 1550 在热区（z ∈ [500, 1500]）外 50mm，物理上就是"过道边上的柜底"。

**八个陷阱，每个对应一例**：

| 错误实现 | 会在哪一例暴露 | 后果 |
|---|---|---|
| 永远返回 0 | **例 6**（应 10.0） | 四例期望 0.0，空实现能过四例 |
| 永远返回 20（忽略热区） | 例 1 / 2 / 3 / 6 | 所有人猫冲突都满分 |
| 忘记乘 `exposedWeight` | 例 2（应 0.0，会得 10.0） | 整条死路被算成"半安全" |
| 退路取**直线距离**而非可通行距离 | **例 1**（应 4.0，会得 10.0）、例 5（应 0.0，会得 10.0） | 猫明明要绕 2.1m |
| 有藏身点就算有退路，不判预算 | 例 3 | 家里随便有个柜底，整条过道都"安全"了 |
| 不判 `isRefuge()` | 例 4 | 一个空墙角也算退路 |
| `ratio` 分母误用热区长度而非路径总长 | 例 1（3200/2000 → clamp 1.0 → 0.0） | 有退路的房间也被清零 |
| 热区算成圆端帽（`t` 不判范围） | 例 1（热区变 12 段，ratio 偏移） | 过道尽头凭空多出 500mm 热区 |

> **例 1 的 4.0 不是"碰巧"，是"改对了才成立"。** v1.7 把它写成 10.0 时退路还按直线距离判——十段全部落在 1500mm 内（x=100 处直线正好 1500.0，卡边界）。v1.9 改成连通性后实际距离是 `|x−1000| + 1200`，中间四段才够得着。**规格改了公式却忘了重算断言，这个 10.0 一直悬在那里，直到 Codex 按新公式跑出 4.0 才暴露。** 详见 `audit/P02-M2-review.md` §1.3。

---

## 11. 总分聚合与评级（v1.7 新增）

```kotlin
enum class Grade { A, B, C, D }

data class TotalResult(
    /** 100 制总分。**只有五维全部算出时才非 null** */
    val total: Double?,
    /** 已评估部分的得分与满分，用于 incomplete 时的显示 */
    val scoreOnEvaluated: Double,
    val evaluatedMax: Double,
    val complete: Boolean,
    /** E4 的维度名，按 1..5 顺序 */
    val missing: List<String>,
    val grade: Grade?
)

fun aggregate(
    d1: VerticalResult, d2: DimensionResult, d3: DimensionResult,
    d4: DimensionResult, d5: DimensionResult
): TotalResult
```

| 维度 | 满分 |
|---|---|
| 一 垂直领地 | 25 |
| 二 资源分离 | 20 |
| 三 藏身与逃逸 | 20 |
| 四 人猫冲突 | 20 |
| 五 感知负荷 | 15 |
| **合计** | **100** |

**规则**：

1. 每个维度的 `score` 先 clamp 到 `[0, 满分]` 再加总（各维度内部已经 clamp，这里是第二道闸）。
2. `complete = 五维 score 全部非 null`。
3. `total = Σ score`（仅 complete 时），`grade` 用 **`round1(total)`** 与阈值比较，**保证显示的数字和等级永远一致**——否则 `84.96` 会显示成 85.0 却判 B，评审一定会问。
4. **不完整时 `total = null`、`grade = null`**，只给 `scoreOnEvaluated / evaluatedMax`（例如「62.0 / 80」）与 `missing`。

**为什么不按剩余维度归一化成 100 分**：归一化等于**奖励缺数据**——一个把维度三标成"待观察"的家会立刻少掉 20 分里最容易丢的那部分，分数反而变好看。这是体检类工具最致命的激励反向。**缺就是缺，报告上写清楚缺哪一项。**

**评级**（工程定义，`方案文档.md` 附录 C 同源）：

| 等级 | 总分 |
|---|---|
| A | ≥ 85 |
| B | 70 – 84.9 |
| C | 55 – 69.9 |
| D | < 55 |

---

## 12. 性能预算

| 环节 | 目标 | 上限 |
|---|---|---|
| 五维全量计算 | < 20ms | 80ms |
| 栅格构建（25㎡ @ 5cm） | < 5ms | 20ms |
| 单次 A\* | < 3ms | 15ms |
| 完整动线（5 段） | < 15ms | 60ms |
| 单次拖拽后的全量重算 | < 35ms | 100ms |

**拖拽时的重算策略**：只重算受影响的部分——被拖动家具覆盖的栅格、与它相邻的跳跃边、动线 5 段中的相关段。不要全量重算。

**降级**：若单帧 > 100ms，把栅格从 5cm 放宽到 10cm（精度损失可接受，视觉上看不出来）。

---

## 13. 待定问题

| # | 问题 | 影响 | 建议 |
|---|---|---|---|
| 1 | 藏身点的 `hasCeiling` 在纯平面数据里拿不到 | 维度三无法算 | 样板间预置属性；真机模式用空间网格高度判定 |
| 2 | 抛物线跳跃段的视觉时长 | 影响节奏 | 固定 500ms，距离只影响弧高 |
| 3 | 多猫家庭是否要算"猫之间的矛盾" | 超出范围 | 比赛版只算资源点数量，不算社交 |
| 4 | 处方生成的 Δscore 用全量重算还是增量 | 性能 | 先全量（O(K²) 很小），不够再优化 |
| 5 | 评级 A–D 的分界线是否要随猫的体型变 | 一致性 | 不变。分级是房间的，不是猫的 |

---

*对应方案文档：`docs/方案文档.md` v1.1 §4 / §5。*
