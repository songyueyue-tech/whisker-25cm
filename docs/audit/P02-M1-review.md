# P02-M1 复审

**复审对象**：提交 `3f40adf`（Implement P02 M1 scoring, door sweep and prescription checks）
**复审人**：WorkBuddy ｜ **日期**：2026-11-26 ｜ **方式**：静态复核 + 独立复算
**本轮环境限制**：本机无 JDK（`JAVA_HOME` 未设、无 `java`），`:core:test` 无法由我执行。58 项全绿为 Codex 自报，我核对了它的中间量。

---

## 结论摘要

**M1 验收通过，但 `report/Prescriptions.kt` 不可用，需一次定向修复后才能进 M2。**

| 项 | 结果 |
|---|---|
| 产出清单 | 12 个文件全部落地，M2 的 3 个文件确实没碰（符合"只做 M1"） |
| 测试数 | 58 项 = P01 基线 23 + 本轮 35，与自报一致 |
| 断言篡改 | **零**。我独立复算 18 条期望值，全部正确（见 §4） |
| 硬伤 | 2 个，都在处方模块（`Prescriptions.kt`） |
| 规格缺口 | 3 个，其中 2 个是我写的规格本身漏了，不是实现问题 |
| 测试盲区 | 处方模块 6 个用例全部走"合法路径"，两条异常路径一条没测 |

**为什么说处方模块不可用，而其他都通过**：核心评分公式（维度二/三/五、净空、柜门扫掠）逐条对得上规格，数值也对。但处方是第四幕"动手术"的唯一机制——它的两个入口（加踏板、搬资源）各有一个会让它直接失效或崩溃的缺陷，而测试恰好都绕开了这两条路径。

---

## 1. 必修（进 M2 前必须改）

### 1.1 `AddPlatform` 把"贴着"判成"压着"，最优摆位被拒

`Prescriptions.kt:25–28`

```kotlin
val overlaps = if (p is Prescription.AddPlatform)
    polygonDistance(existing.footprint, p.platform.footprint) == 0.0   // ← 这里
else contains(existing.footprint, points.single())
if (overlaps) add(PrescriptionBlocker.OverlapsPlatform(existing.id))
```

`polygonDistance` 返回 `0.0` 有**两种**情况：**相交**（压进去）和**相切**（边贴边）。代码把两种都当成 `OverlapsPlatform`。

后果：处方是用来"在窗台和沙发之间加一条踏板"的。踏板贴着沙发边沿摆放（间隙 0）是最自然的摆法，`jumpAllowed` 也明确允许 `gap <= 600`——**唯独 = 0 会被拒**。用户看到"这条踏板压在家具上"，但它是贴着放的。

`impl-notes` 自己写的是"AddPlatform 在平面检查投影是否**接触**既有可站面"，说明意图是"接触"，写成了"接触即错误"。**描述与代码相反，这是笔误而非设计。**

**正确判定**：真重叠 = 一方的顶点落在另一方轮廓内。

```kotlin
val overlaps = if (p is Prescription.AddPlatform)
    p.platform.footprint.any { contains(existing.footprint, it) } ||
    existing.footprint.any { contains(p.platform.footprint, it) }
else contains(existing.footprint, points.single())
```

**测试盲区**：`PrescriptionTest.addFurnitureAndShelter` 的房里 `platforms` 是空的，永远走不进这个分支。必须补一例"新踏板贴着一件家具"（期望：通过）和一例"新踏板压进家具一半"（期望：`OverlapsPlatform`）。

### 1.2 `sourceFor` 抛异常，穿透了"返回清单"的契约

`Prescriptions.kt:7–8, 30`

```kotlin
private fun RoomModel.sourceFor(p: Prescription.MoveResource): ResourcePoint =
    resources.single { it.type == p.type && (p.from == null || it.pos == p.from) }
```

`single{}` 在**找不到**时抛 `NoSuchElementException`，在**多个匹配**时抛 `IllegalArgumentException`。而 `validatePrescription` 在第 30 行直接调用它。

规格 §5.2 的契约是：**"逐条累加，不短路——用户要看到全部问题"**，返回 `List<PrescriptionBlocker>`。异常穿透返回类型，UI 层拿不到清单，直接崩。

**触发路径很短**：用户在界面上点了"把砂盆从客厅移到卫生间"，之后又拖动了砂盆的位置 → `from` 过期 → 崩。或者家里有两个食盆、用户没指定 `from` → 崩。这两种都不是边界情况。

**修法**：返回可空 + 新增一个 blocker。

```kotlin
// 新增
data class SourceNotFound(val type: ResourceType) : PrescriptionBlocker
data class SourceAmbiguous(val type: ResourceType, val count: Int) : PrescriptionBlocker

private fun RoomModel.sourceFor(p: Prescription.MoveResource): ResourcePoint? {
    val matches = resources.filter { it.type == p.type && (p.from == null || it.pos == p.from) }
    return matches.singleOrNull()
}
```

`validatePrescription` 里先取，为空时按 `matches.size` 决定是 `SourceNotFound` 还是 `SourceAmbiguous`，**不往下继续做门与位置的检查**（没有源点，后续检查都无意义）。

**测试盲区**：`moveOneOfTwoLitterBoxes` 只测了 `from` 精确命中。补两例：`from` 指向一个不存在的点 → `SourceNotFound`；两个食盆且 `from = null` → `SourceAmbiguous`。

### 1.3 报告里丢掉了实际距离，第四幕讲不出"差多少"

`Resources.kt:16–19`

```kotlin
issues += Issue("${label}距离不足 ${limit.toInt()} mm", deduction, ...)
```

规格 §5 的伪代码是 `"食砂距离 ${minFL.distance}mm < ${params.foodLitterMinMm}mm"`——**要带实际值**。

这一条不是洁癖。第四幕要做的事是"改之前 1200、改之后 2100"，`Δscore` 靠数字说话。报告上写"距离不足 1500mm"，用户不知道自己是差 100 还是差 1000，也就判断不了改造成本。**病例 B 的 7 分就是这个场景**（食砂 1200、食水 200），报告上不出现这两个数字，整个病例的说服力掉一半。

**修法**：`checkGap` 返回最近一对的实际距离，写进文案。

```kotlin
fun nearest(foods: List<ResourcePoint>, others: List<ResourcePoint>): Pair<ResourcePoint, ResourcePoint>?
// 全配对取最小，用于文案
```

---

## 2. 规格缺口（我修，不是 Codex 的错）

### 2.1 `Refuge` 没有 `evidence` 字段，维度三把结论写死成 E2

`Refuge.kt:29` → `combine(Evidence.E2_OBSERVED, params.evidence)`

藏身点的三个判定字段（`hasCeiling` / `enclosedSides` / `sightOcclusion`）是**输入**，但它们没有证据等级。于是维度三只能硬编码 E2。

后果：用户凭"我觉得柜子底下猫能钻进去"标了一个藏身点（他一次都没见猫进去过），报告会标成「主人观察 · 样本 1 次」。这正是 §9.1 铁律要防的事——**结论比输入更可信**。A01 抓的是"写死 E1"，这里是"写死 E2"，同一个错，只是数字看起来更谦虚所以更隐蔽。

### 2.2 维度二的证据不含阈值参数

`Resources.kt:9, 25` → `combine(*points.evidence)`，没带 `params.evidence`

`foodLitterMinMm = 1500` 是 E3 工程默认。资源点全实测（E1）时，维度二会报 E1——但"1500mm 够不够"这个判定依据本身只有 E3。

**对比维度一**：`Vertical.kt:115` 已经写成 `combine(params.evidence, *usable.evidence)`，做对了。维度二没做，是因为 P02 提示词只在"五个必须一次写对的点"里点了维度一，没点维度二。**这是我的提示词的漏，不是 Codex 的执行问题。**

### 2.3 强光与气味：模型有枚举，判定里没有

`SourceType` 有 `STRONG_LIGHT` / `ODOR`，`computeSensory` 只处理 `NOISE`。用户标了"下午阳台强光"→ 零反馈，不报错也不提示，等于**数据被静默吃掉**。

Codex 已在 `impl-notes` 如实登记（"未在 v1.7 定义可计算输入，省略号中的其他感知扣分未实现"）。这是规格缺口。

**我的决定**：本轮不做光/气的几何判定（要光追或朝向数据，成本远超收益），但**UI 层不提供这两个输入项**——不给用户标，就不会有"标了没反应"。模型保留枚举，留到 P05 有余量再说。这条要写进 METRICS §8 和 P03 的 UI 约束。

---

## 3. 低优先级偏差（记录，本轮不改）

**净空扣分没排除 `walkable = false` 的平台。**

`Vertical.kt:110` 用 `model.platforms` 全表筛 `clearanceMm < minClearanceMm`，但 `usable` 是滤过 `walkable` 的。一个 `walkable = false` 的装饰搁板如果标了净空 180，会白扣 2 分——它本来就不参与评分。

同一处 `unsafe`（第 104 行）也是全表筛 `!it.safe`，同一个问题。规格 §4.6 的原话是"从 `usable` 中排除"，扣分对象应该是"本来可用、因净空被排除"的那批。

真实影响很小（样板间里没有 `walkable = false` 的家具），但 P04 接 GLB 后会有大量装饰物，那时会显形。**记进待办，不占本轮。**

---

## 4. 独立复算（18 条）

我用代码路径手算，不看 Codex 的注释。

| 用例 | 断言 | 我的推演 | |
|---|---|---|---|
| `Resources.sameRoom` | 14.0 | 同房 −6，食砂距 2010 ≥ 1500 不扣 | ✓ |
| `nearbyWater` | 11.0 | 14 − 3（食水 600 < 1000） | ✓ |
| `twoCatsOneBox` | 16.0 | 异房不扣 −6；缺 1 盆 −4 | ✓ |
| `threeCatsOneBox` | 12.0 | 缺 2 盆 −8（上限） | ✓ |
| `Refuge.oneSmallStoreRoom` | 11.0 | 20 − 2（单出口藏身点）− 3（单出口分区）− 4（密度 ceil(25/20)=2） | ✓ |
| `Sensory.oneNest` | 12.0 | 15 − 3（休息点） | ✓ |
| `Sensory.nestAndBowl` | 10.5 | 15 − 3 − 1.5 | ✓ |
| `Sensory.capped` | 9.0 / 4 issues | 15 − min(6, 7.5)，Issue 不封顶 | ✓ |
| `Clearance.scoredButExcluded` | 16.875 | raw 25×(0.45+0.20+0.35×0.3)=18.875，blocked −2 | ✓ |
| `Clearance.unmeasured` | 18.875 | 同上，净空 null 不扣 | ✓ |
| `Clearance.allBlocked` | 0.0 | usable 空 → raw 0，−2 后 clamp | ✓ |
| `Clearance.cappedAtFour` | 14.875 | 18.875 − min(4, 3×2) | ✓ |
| `Door.tight` | 67.38° | `atan2(408,170)`；x=2190 时 r=450.07 已越界，故最小命中点是 x=2170 | ✓ |
| `Door.blocked` | 6.48° | `atan2(50,440)`；x=2460 时 r>450 越界 | ✓ |
| `Door.full` / `outsideRadius` | 90.0 / FULL | 最近点 500 > 450，全部跳过 | ✓ |
| `Safety.unprotectedWindow` | 有警告、deduction 非空 | openable && !hasScreen | ✓ |
| `Safety.unknownIsObservationOnly` | 只出观察任务 | E4 优先于 openable 判定 | ✓ |
| `Prescription.openDoor` | 空清单 | 目标 zone 有常开门 | ✓ |

**关键一条：`Door.tight` 的 67.38° 与我上一轮改规格时用 20mm 采样脚本算出的数一致**（我算 67.38，规格表写 65.0° 是边到边的手算值）。两个独立方法落到同一个数，这条可以采信。

**没有发现任何"改断言让代码通过"的痕迹。** 铁律二这一轮守住了。

---

## 5. 通过项（逐条对规格）

| 规格 | 实现 | |
|---|---|---|
| §5 维度二五项扣分 | 同房 −6 / 食砂 −4 / 食水 −3 / 缺盆 −4 封顶 8 / N+1 只出建议 | ✓ |
| §5.1 硬线取 N 不取 N+1 | `missing = cat.count - litter.size` | ✓ |
| §5.2 处方三道校验 | 出界 / 压家具 / 门常闭，逐条累加 | ✓（第 1.1、1.2 条除外） |
| §6 藏身点判定 | `isRefuge` 三条件 | ✓ |
| §6 逃逸路径含常闭门排除 | `normallyOpen && width >= 200` | ✓ |
| §6 `escapeCount == 1` 双罚 −5 | 藏身点 −2 + 分区 −3 | ✓（规格明确要求，非重复计分） |
| §6 E4 三态（未清点 / 清点后为空 / 有数据） | `refugesChecked` 分支 | ✓ |
| §8 单次遍历、−3/−1.5、上限 −6 | 一次遍历 `model.resources` | ✓ |
| §8 上限只作用于分数不作用于 Issue | 4 条 Issue、扣 6 | ✓ |
| §4.6 净空三态 | 排除 / −2 封顶 −4 / null 不降级 | ✓ |
| §9.4 柜门五例 | 角度、blockerId、UP_OVER、半径外 | ✓ |
| §9.6 未封窗不参与评分 | `deduction = null` | ✓ |
| T-14 地面虚拟节点 | `require(platforms.none { id == "ground" })` | ✓ |

**一处实现优于规格，规格必须回写**：§9.4 的伪代码用 `from = min(closed, open)` / `to = max(...)`，在 `closedDir = 350°、openDir = 80°`（跨零）时会算出 `[80, 350]` 完全错误的扇区。实现的 `((open − closed) % 360 + 540) % 360 − 180` 取短弧是对的。**如果按规格原样"修正"回去，就会引入一个只在跨零时出现的 bug。** 已在 v1.8 回写。

---

## 6. 下一步

**不单独开一轮修 1.1 / 1.2 / 1.3。** 三处合计不到 60 行，全部在 `Prescriptions.kt` 与 `Resources.kt`，随 M2 一起跑。理由：`Prescriptions.kt` 是纯函数、无栅格依赖，和 M2 的 Grid/Conflict 没有耦合，合并不会增加排查难度；而单独开一轮要走完整的回传流程，成本高于收益。

**但有一个前提**：M2 的 `TotalTest` 一旦把五维聚合成总分，处方模块的 `Δscore` 就会第一次被真正使用。1.1 和 1.2 必须在 `TotalTest` 写之前改完，否则测试会围绕一个错误的处方语义建立基线。

补丁提示词见 `docs/prompts/P02-M1-补丁.md`。
