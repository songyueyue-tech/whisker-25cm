# METRICS · 五维指标实现规格

**Whisker 25 ｜ 算法层规格 v1.3 ｜ 对应方案文档 v1.2 §4**

> 本文档是**实现规格**，不是设计说明。目标是让任何一个人（或 AI 编程助手）照着它敲代码，不需要再做判断。
> 所有公式、阈值、取舍都写死。改动需同步更新本文档与单元测试。

**修订记录**

| 版本 | 变更 |
|---|---|
| v1.0 | 初版 |
| v1.1 | 有向图求 `A_trip`（弃并查集）、下落公式补方向守卫、证据分级 E1–E4 |
| v1.2 | T-03 拆三例（新增"单级踏板不连通"）、`q1` 先判 E4、`JumpParams.evidence`、噪声重复计分修复 |
| **v1.3** | **Q2 改为按实际路线连续节点计算（§9.3）、新增落点遮挡净空 §4.6 与 T-12（P02 落地）、补 `clearanceMm` / `minClearanceMm`** |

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
    val refugeDensitySqm: Double = 20_000_000.0,  // mm²，即 20㎡
    val minClearanceMm: Double = 250.0,           // 落点最小净空，见 §4.6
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

/** 栅格化为 5cm 网格，返回 BoolArray + 索引换算 */
fun rasterize(model: RoomModel, cellMm: Double = 50.0): Grid

/** 障碍按 bodyWidthMm 膨胀（对不可通行区域做形态学膨胀） */
fun dilate(grid: Grid, radiusMm: Double): Grid
```

**`polygonDistance` 必须用边到边的真实最短距离，不能用质心距离。**
反例：L 形沙发与贴墙的书架，质心距离 1.4m，实际间隙只有 0.3m。用质心会漏掉可跳的边，用质心也会在多边形重叠时算出正数。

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

### 4.2 地面作为节点

```kotlin
fun groundTo(p: Platform, params: JumpParams): Boolean {
    // 猫站在地面上，紧邻平台正下方，水平间隙视为 0
    return p.yMm <= params.maxUpMm
}

fun platformToGround(p: Platform, params: JumpParams): Boolean {
    return p.yMm <= params.maxDownMm
}
```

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

data class Issue(val text: String, val deduction: Double, val evidence: Evidence)

fun computeVertical(model: RoomModel, params: JumpParams): VerticalResult {

    // 1. 过滤：不可落脚 / 不安全 / 净空不足 的平台完全不参与计算
    //    净空为 null（未标注）时不排除——不能因为"没量过"就把平台判死，见 §4.6
    val usable = model.platforms.filter {
        it.walkable && it.safe && (it.clearanceMm == null || it.clearanceMm >= params.minClearanceMm)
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

    // 死胡同 / 噪音 / 多猫 见 §7、§8
    ...
    return DimensionResult(
        score = score.coerceIn(0.0, 20.0),
        evidence = Evidence.E1_MEASURED,
        issues = issues
    )
}
```

`minPairDistance` 对两个集合做全配对，返回最小欧氏距离。集合规模 ≤ 4，无需优化。

---

## 6. 维度三：藏身与逃逸（20 分）

```kotlin
data class Refuge(
    val id: String,
    val pos: Vec2,
    val zoneId: String,
    val hasCeiling: Boolean,
    val enclosedSides: Int,       // 0..3
    val sightOcclusion: Double    // 0..1
)

fun isRefuge(r: Refuge) = r.hasCeiling && r.enclosedSides >= 2 && r.sightOcclusion >= 0.5

/** 逃逸路径数 = 该藏身点所在区域，宽度 ≥ 200mm 的门洞数量 */
fun escapeCount(r: Refuge, model: RoomModel): Int =
    model.zones.first { it.id == r.zoneId }.doors.count { it.widthMm >= 200.0 }
```

| 条件 | 扣分 |
|---|---|
| `escapeCount == 0` | −5 / 处 |
| `escapeCount == 1` | −2 / 处 |
| 存在「只有 1 个门洞的区域」 | −3 / 处（上限 −6） |
| `藏身点数 < ceil(floorArea / refugeDensitySqm)` | −4 |
| 藏身点总数 == 0 | 整体判 D，`score = 0` |

**数据不足时整体降级**：若 `Refuge` 列表为空且 `hasCeiling` 全部未知，该维度返回 `score = null, evidence = E4`，报告显示「待观察」。**不允许当作 0 分处理**，也不允许当作满分。

---

## 7. 维度四：人猫冲突（20 分）

### 7.1 猫的动线生成

**日常循环（固定顺序，5 段）**：

```
REST → FOOD → WATER → LITTER → 最高的 A_trip 平台（巡视） → REST
```

每段用 A\* 在膨胀后的栅格上求解。若某段不可达，跳过该段并记录一条 `Issue("砂盆当前不可达")`。

**跳跃段**：若起终点高度差 > `levelBandMm`，路径不是折线而是抛物线。抛物线仅用于**渲染**，A\* 仍在平面上求解。

### 7.2 冲突占比

```kotlin
fun computeConflict(model: RoomModel, catPath: List<Vec2>, cellMm: Double = 50.0): DimensionResult {
    val hot = buildHotZoneGrid(model.humanFlows, cellMm)   // BoolArray，tripsPerHour > 2
    var hotLen = 0.0
    var totalLen = 0.0
    for (i in 0 until catPath.size - 1) {
        val segLen = distance(catPath[i], catPath[i + 1])
        totalLen += segLen
        val mid = midpoint(catPath[i], catPath[i + 1])
        if (hot[gridIndex(mid)]) hotLen += segLen
    }
    val ratio = if (totalLen > 0) hotLen / totalLen else 0.0
    var score = 20.0 * (1.0 - ratio)

    // 额外扣分
    if (resourceOnHumanFlow(model)) score -= 4.0
    if (litterPathCrossesKitchenOrEntry(model)) score -= 3.0

    return DimensionResult(score = score.coerceIn(0.0, 20.0),
                           evidence = Evidence.E1_MEASURED,
                           issues = issues)
}
```

**阈值 2 次/小时是 E3 默认值**，用户可在 UI 中按房间覆盖（E2）。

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
                           evidence = Evidence.E2_OBSERVED,
                           issues = issues)
}
```

**为什么休息点权重是 3.0、其它资源点 1.5**：噪声对睡眠的伤害远大于对进食的伤害，猫会因此放弃那个窝——这是"藏身点消失"的真实成因。1.5 是工程默认值（E3），与其余阈值同级，可被用户覆盖。

**这条公式原先是错的**：旧写法 `for (rp in restPoints + model.resources)` 把休息点在一个列表里出现两次，一个猫窝靠近一台洗衣机就 `3 + 3 = 6`，直接扣满上限。现已改为单次遍历，**重复计分在结构上不可能发生**——这比"记得减去一次"更可靠。

**6 分上限只作用于总分，不作用于 `Issue` 列表。** 受影响的点超过 4 个时，`issues` 逐条列出（每条都可点开定位），但扣分停在 6。报告上要能看出"整整一片区域都吵"，而不是只显示扣了 6 分就没了线索。

对应用例见 §10 T-11。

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

### 9.4 报告上的呈现

| 等级 | 徽章 | 颜色 |
|---|---|---|
| E1 | 实测 | `#2E7D8F` |
| E2 | 主人观察 · 样本 1 次 | `#6B6B66` |
| E3 | 默认参数（可改） | 虚线框 `#8A8A83` |
| E4 | 待观察 | `#C08A2E` + 任务按钮 |

---

## 10. 单元测试

**这十二条必须全部通过才能进入 UI 开发。** 其中 T-03（并查集与单级踏板）、T-04（上跳方向）、T-07（E4 不输出确定答案）、T-11（噪声重复计分）四条锁死的是规格评审中确认的真实错误，**任何一条被"优化"掉，整套评分就在骗人**。

**按轮次划分**：P01 要求 T-01、T-02、T-03、T-04、T-07、T-08、T-09、T-10；T-05、T-06、T-11、T-12 属 P02 范围。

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
    assertEquals(14.0, computeResources(m, ADULT_PARAMS).score, 1e-6)
}
```

再加一个水碗 `(1000,1600)`，F–W 距离 600 < 1000 → −3 → `11.0`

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

---

## 11. 性能预算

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

## 12. 待定问题

| # | 问题 | 影响 | 建议 |
|---|---|---|---|
| 1 | 藏身点的 `hasCeiling` 在纯平面数据里拿不到 | 维度三无法算 | 样板间预置属性；真机模式用空间网格高度判定 |
| 2 | 抛物线跳跃段的视觉时长 | 影响节奏 | 固定 500ms，距离只影响弧高 |
| 3 | 多猫家庭是否要算"猫之间的矛盾" | 超出范围 | 比赛版只算资源点数量，不算社交 |
| 4 | 处方生成的 Δscore 用全量重算还是增量 | 性能 | 先全量（O(K²) 很小），不够再优化 |
| 5 | 评级 A–D 的分界线是否要随猫的体型变 | 一致性 | 不变。分级是房间的，不是猫的 |

---

*对应方案文档：`docs/方案文档.md` v1.1 §4 / §5。*
