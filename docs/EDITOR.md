# 编辑器 ↔ 算法：映射契约

**Whisker 25 ｜ 编辑器层规格 v1.0 ｜ 配合 METRICS v1.10 使用**

---

## 0. 一句话

编辑器只维护**看得见的几何**，算法只吃 `RoomModel`。中间那层换算必须写在**一个**函数里。

---

## 1. 为什么现在要写这份文档

P03 已经把应用跑起来了，但出现了两份算同一件事的代码：

- `core/editor/RoomPlan.kt` 里的 `diagnose()`：自己写了「上跳可达 → BFS 求往返」
- `core/metrics/Vertical.kt` 里的 `computeVertical()`：规格版本，含净空、`safe`、窗台、覆盖率四条扣分红线

`diagnose()` 复用了 metrics 的 `groundTo` / `platformToGround` / `edgeExists`（这点是对的），但连通性那一段是自己写的。**两套真相今天分数一样，只要 METRICS 再改一次就会分叉**，而且分叉后没有任何东西会红。

这份文档的第二个目的：把 `RoomPlan` 换算成 `RoomModel` 的规则固定下来，**尤其是每一条数据的证据等级从哪来**。A01 审计抓出的第一类错误就是「把用户估的位置包装成实测」，而换算层是最容易再犯一次的地方。

---

## 2. 三层职责

| 层 | 文件 | 负责 | 明确不负责 |
|---|---|---|---|
| 编辑层 | `core/editor/` | 构件的位置与尺寸、拖墙改房间、点选命中哪个面 | 任何分数、任何阈值、任何"能不能跳"的结论 |
| 模型层 | `core/model/` | 算法输入的全部事实，外加每条事实的证据等级 | 界面状态、图形、价格 |
| 算法层 | `core/metrics/`、`core/report/` | 打分与聚合 | 数据从哪来 |

**判据**：如果一个数字会出现在报告里，它必须由算法层算出来；如果它只出现在画面上，才可以由编辑层算。

---

## 3. `RoomPlan → RoomModel` 映射表

唯一入口：

```kotlin
fun RoomPlan.toModel(params: JumpParams): RoomModel
```

放在 `core/editor/`，纯函数，不碰 Android。

| `RoomModel` 字段 | 从 `RoomPlan` 取什么 | `evidence` | 理由 |
|---|---|---|---|
| `id` | `"showroom-a"` | — | 病例 A 的固定标识 |
| `floorAreaMm2` | `room.width * room.depth` | — | 矩形房间，无需多边形面积 |
| `zones` | 单个 `Zone("living", 房间矩形四个角, doors = emptyList(), role = LIVING)` | — | 样板间 A 是单区病例。**门洞为空**，见 §4 后果 |
| `platforms` | `parts.map { it.platform(clearance) }` | **`E3_DEFAULT`** | 尺寸来自器材目录、净空来自几何推算，都不是现场实测。用 E1 会把「目录参数」谎称成「量过的」 |
| `resources` | **空** | — | 本轮不建模，见 §5 |
| `sources` | **空** | — | 同上 |
| `humanFlows` | **空** | — | 同上 |
| `cat` | `CatProfile(preset, count = 1, E3_DEFAULT)` | **E3_DEFAULT** | 体型档位是用户选的，猫的实际数量没问过 |
| `refuges` | **空** | — | 见 §5 |
| `refugesChecked` | `false` | — | 没清点过 |
| `windows` | 窗台构件 → 一条 `WindowOpening(id="back-window", zoneId="living", from=(1450,0), to=(3150,0), sillYMm=1050, openable=true, hasScreen=false)` | **`E4_UNKNOWN`** | **关键**：`hasScreen = false` 是假设，不是观察。给 E4 时 §9.6 只挂观察任务、不报警；给 E1 就会对着一扇装了纱窗的窗喊「猫会坠楼」 |
| `cabinetDoors` | **空** | — | 见 §5 |
| `flowsChecked` | `false` | — | 没标过动线 |

**净空 `clearanceMm` 怎么来**：`InstalledPart.platform()` 现在接收调用方算好的净空。算法是「取这件构件正上方、footprint 有重叠的构件里最低的那个底面」，没有遮挡则用 `room.height`。这与 METRICS §4.6 是同一件事，**但阈值判定（`minClearanceMm`）留在算法层，编辑层只给几何值**。

---

## 4. 空列表 + `checked = false` 会得到什么

`aggregate()` 的结果应该是：

```
total          = null                     ← 有维度没算，不给总分
scoreOnEvaluated = 12.6                   ← 垂直领地实际得分
evaluatedMax     = 25                     ← 已评维度的满分
complete       = false
missing        = [资源分离, 藏身与逃逸, 人猫冲突, 感知负荷]
grade          = null
```

**这是正确结果，不是 bug。** 界面必须照实显示，两条禁令：

1. **不许把 12.6 当总分展示。** 一个 4.6×3.2m 的房间，12.6/100 和 12.6/25 是两个完全不同的结论，后者其实说明「垂直领地只拿到一半」。
2. **不许把已评维度按比例放大凑 100。** `12.6 × 4 = 50.4` 这种换算没有任何依据，等于替用户编了一个他没测过的数。

推荐呈现（一行字 + 一条进度条）：

```
垂直领地 12.6 / 25　　另有 4 项待标注（75 分）
```

**这行字本身就是产品主张。** 市面上没有第二个宠物空间工具会在拿不到数据时写「待标注」而不是给个好看的分数——这正是 E1–E4 证据分级唯一能被评委看见的地方。

---

## 5. 为什么这轮故意不填资源、动线、藏身点

两条理由，都不涉及工期：

**一、病例 A 的定义就是「垂直领地病例」。** 它的规格（`SHOWROOM.md`）只算了垂直领地 12.6，其余四维从来没算过。现在临时编一份砂盆位置、一条人流动线、三个藏身点，得到的四个数字**没有任何依据**，而评委会问「你这个 7 分怎么来的」。要填，就得像病例 B 那样先有完整标注表和复算过程——那是 P04 的活。

**二、先让「证据不足就说证据不足」在界面上真跑一次。** 这条规则写在 METRICS 里是抽象的，跑出来才知道文案合不合适、进度条会不会让人误以为程序坏了。

---

## 6. `diagnose()` 与 `computeVertical()` 的关系

`diagnose()` **保留**，但定位降级为「画图用的逐跳几何」：

- 它要输出每一条 `Jump` 的起点、终点、`allowed`，沙盘才能画绿线和橙虚线；
- `computeVertical()` 只给汇总（`tripIds` / `aTotal` / 三个比例），画不出单条跳跃。

所以这是一次**有意的重复，不是疏忽**。但必须钉住，两条硬约束：

**约束一 — 结论必须一致。** 同一份 `RoomPlan`、同一套 `params`：

```kotlin
plan.diagnose(params).roundTripIds        == plan.toModel(params).let { computeVertical(it, params) }.tripIds
```

**必须写成测试**，至少两个状态：`RoomPlan.showroom()` 和 `showroom().bridgeExample()`。这条测试红了，说明两套实现已经分叉，此时**以 `computeVertical` 为准**去改 `diagnose`。

**约束二 — 阈值不许写字面量。** `diagnose()` 里任何距离、高差、净空判断都必须从 `params` 取。已知要查的两处：

| 位置 | 现在 | 应该是 |
|---|---|---|
| 地面起跳点的退让距离 | 字面量 `300.0` | 提到 `JumpParams`（与 `resourceOnFlowMm` 同样的处理），或写进注释说明为何是常量 |
| `part.top > params.levelBandMm` | 已用参数 ✓ | — |

---

## 7. 已知偏差：窗台比图纸靠墙 60mm

`Part.WINDOW` 的 `depth = 340` 是**有效落脚面**（已扣掉 60mm 窗框）。图纸 `坐标表.md` 把它画在 z ∈ [60, 400]，而 `showroom()` 写的是 `z = 0.0` → 落在 z ∈ [0, 340]。

**影响**：整块板朝墙里偏 60mm，「窗台到沙发」的间隙从 1200 变成 1260。

**为什么不改**：两处间隙都远大于 `maxFlatGapMm = 600`，病例 A 的所有结论（12.6、−4、−3、`R_trip 0.5208`）一个都不变；`fitted()` 对 `Surface.BACK` 强制 `z = 0`，要改得给 `InstalledPart` 加一个「贴墙内退」字段，属于结构性改动。

**什么时候改**：P04 把病例接成 JSON 数据源时一次对齐——那时 `RoomPlan` 的数据本来就要从配置文件读，加一个 `insetMm` 字段是顺手的事。

**在那之前**：这条写进 `ASSUMPTIONS.md`，编号待 A02 分配。**不要让应用里的立体预览和图纸看起来不一样却没人知道为什么。**

---

## 8. 本轮不做

| 不做 | 为什么 |
|---|---|
| 总分与评级（`total` 给值） | 缺四项标注，见 §5 |
| 处方候选搜索 | `applyPrescription` 只做「给定处方能否成立」，候选是 P04 |
| A\* 猫动线生成 | 维度四本轮 E4，用不到路径 |
| 多房间 / 多分区编辑 | 样板间 A 是单区；多区是病例 B/C 的事 |
| 猫眼视角、跨窗口拖放 | P05 |
