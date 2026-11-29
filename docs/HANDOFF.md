# HANDOFF · 规格交接

**状态：P01 验收 ｜ P02 全部收尾（`:core` **83 项全绿**，提交 `95369b2`）｜ **APK 已产出**（29,233,869 字节）｜ 多窗口应用壳已写好但**未提交**（约 1000 行）｜ 新增 `EDITOR.md` v1.0 ｜ P03 提示词已出**
最后更新：2026-11-29 · 提交截止 2026-12-19 09:00（剩 **20 天**）

> **下一步只要一件事**：把 `docs/prompts/P03-多窗口与五维接入.md` 交给 Codex。它的 **0 步**是先把那 1000 行跑测试 + 跑构建再提交——**不要跳过**，那批代码从未编译验证过。
>
> **P02 的终局**：83 项全绿，M2 的六例复算表见 `audit/P02-M2-review.md` §1。唯一的红（`ConflictTest.nearby` 期望 10.0）已裁决为**规格错**：v1.9 把退路从直线距离改成可通行连通性，我没回头重算 §10 的断言，实际应为 4.0。
>
> **P03 的环境风险已消除**：`local.properties` 已补（`sdk.dir` 指向 Android SDK，被 `.gitignore` 覆盖）；Build-Tools 35.0.0 自动装好；PICO 依赖全部解析通过；`WhiskerApplication.kt:78` 的 `Placement?` 已用 `Placement.none()` 兜底修掉。**构建链通了，APK 出得来。**
>
> **这一轮最重要的一件事**：诊断窗口目前只显示「可往返落点 1/3」，**12.6 这个分数在界面上从来没出现过**。产品叫「体检仪」，卖点是「给分 → 改造 → 再给分」，现在没有分。根因是缺 `RoomPlan → RoomModel` 换算，`aggregate()` 拿不到输入——这是 P03 提示词的主任务 A。
>
> **`aggregate()` 会返回 `total = null`，这是对的，不是 bug。** 样板间 A 只标了垂直领地，其余四维缺数据 → 各自 E4 → 不给总分。界面必须显示「已评 25 分维度 · 另有 75 分待标注」，**不许把 12.6 当总分，也不许按比例放大凑 100**（`EDITOR.md` §4 有两条禁令）。
>
> **本机没有 JDK**：`JAVA_HOME` 未设、`java` 不在 PATH，我这边跑不了 `:core:test` 也跑不了 `:app:assembleDebug`。所有构建与测试数字来自 Codex 自报 + 我的静态复核与独立复算（M1 18 条、补丁 12 条、M2 六例，全部对得上）。**"跑绿"这件事只有 Codex 一边的证据**——复审时逐条复算是目前唯一能交叉验证的环节，别省。
>
> **`ASSUMPTIONS.md` 欠了 11 条**：v1.7 的六条（多猫取 N 不取 N+1、热区不做圆端帽、冲突 ×2 权重、处方必过门状态、未封窗不入分、聚合不归一化）+ v1.10 的两条（`flowsChecked`、Issue 区间合并）+ 本轮的三条（窗台 60mm 偏差、`diagnose()` 双实现、`platforms` 全 E3）。A02 审计前补齐。

### P01 实现交接

- 本地基线 `d1e3173`，实现 `23ff0da`。在仓库根目录运行 `git show --stat 23ff0da` 可查看完整文件清单。
- 入口：`core/src/main/kotlin/com/whisker25cm/core/` 下的 `model/{Model,Params}.kt`、`geom/Polygon.kt`、`metrics/{Vertical,Evidence}.kt`、`report/Questions.kt`。测试目录包含 Fixtures、VerticalTest、PolygonTest、QuestionsTest、RoundingTest。
- 验收环境为 Windows、Gradle 8.10.2、JDK 21.0.5。未安装新 JDK，当前 PowerShell 需将 JAVA_HOME 指到现有 PyCharm 安装中的 jbr。Gradle 缓存位于工作区 pico-tools/gradle-cache。
- `git status --short app/` 输出为空。算法的取舍、复算和未覆盖项见 [impl-notes.md](impl-notes.md)。
- 原始环境报错已恢复：`ERROR: JAVA_HOME is not set and no 'java' command could be found in your PATH.` 沙箱内另遇 `Could not connect to the Gradle daemon.`，离线缓存曾缺 `kotlin-compiler-embeddable-2.0.0.jar`。使用现有 JDK 并允许 Gradle 本地通信和下载后通过。

完整工程执行 `.\gradlew.bat :core:test --console=plain` 的结果：

```text
> Task :core:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :core:compileKotlin
> Task :core:processResources NO-SOURCE
> Task :core:processTestResources NO-SOURCE
> Task :core:compileJava NO-SOURCE
> Task :core:classes UP-TO-DATE
> Task :core:compileTestKotlin
> Task :core:compileTestJava NO-SOURCE
> Task :core:testClasses UP-TO-DATE
> Task :core:test

BUILD SUCCESSFUL in 1m 32s
3 actionable tasks: 3 executed
```

JUnit XML 汇总：几何 4、垂直领地 11、问答 7、舍入 1。共 23 项通过，失败、错误、跳过均为 0。Gradle 的 Kotlin 插件重复加载提示已记入实现说明。


### 病例几何已冻结（2026-11-26）

A01 审计要求"带原点的平面图冻结摆位"。已交付：

| 文件 | 内容 |
|---|---|
| `docs/showroom/case-a-window-section.svg` | 立面 1:50 + 剖面 A-A 1:20。标出窗台**有效净深 340**、沙发→窗台**1200 缺口**、处方踏板**投影 350**、柜顶**1650 被连带** |
| `docs/showroom/case-bc-plan.svg` | 平面。12+1 件家具外轮廓 + 有效落脚面 + 猫爬架四层 + 资源点 + 两条动线 + **Step 1 / Step 2 改造后位置** |
| `docs/showroom/坐标表.md` | 同一份数据导出的坐标表。**Codex 写 `Fixtures` 照这一份，不要去量图上像素** |

三份文件由 `tools/draw-cases.mjs` 一次生成，该脚本每次运行都会断言：家具不穿模、不越墙、资源点不压家具、改造后位置合法、动线不穿实心家具、所有元素在画布内。

**A01 审计逼出的两个几何错已修**：资源点越墙（砂盆 500 深、中心离墙 100）、**砂盆压在餐桌矩形内**（猫的厕所原来摆在饭桌底下）。

> 上一轮我在 `家具清单.md` 里给的坐标全部作废，以 `坐标表.md` 为准。

### 验收结论（WorkBuddy 侧，2026-11-26）

静态审查通过，**两处必须补的增量**（不需要重跑 P01，改完再跑一次 `:core:test` 即可）：

| # | 缺什么 | 为什么 |
|---|---|---|
| 1 | **T-14 地面守卫** | `computeVertical` 开头没有 `require(model.platforms.none { it.id == "ground" })`。`Fixtures.kt` 也不得提供 `ground()` / `floor()` 形式的 `Platform` 构造器。地面一旦进 `platforms`，`A_total` 会把 14.72㎡ 算进去，`R_trip` 从 0.53 虚高到 0.93，`Cov` 超过 1.0 让第三项永远满分——**而不会有任何一条既有测试变红**（METRICS §4.2 / T-14） |
| 2 | E4 排除应指向规格 | `usable` 里 `evidence != Evidence.E4_UNKNOWN` 是 Codex 自主加的，**判断正确**（E4 平台的 `yMm` 是占位 0.0，会污染面积与边判定），但规格 §4.2 没写。已补入 v1.5，实现处需加注释指向 §4.2 与 §9.1，避免下次重写时漏掉 |

已核查无误的部分：`A_trip = up intersect down`（双向交集，非并查集）；`jumpAllowed` 三分支由 `dy > levelBand` / `dy < -levelBand` / `else` 互斥覆盖；T-03 第二例明确断言 `cab_1`、`cab_2` 均不在 `tripIds`（没有退化成只查 `roundTripRatio > 0`）。

> 以上为静态审查结论。**WorkBuddy 侧无法在本机执行 `./gradlew :core:test`**——bash 环境里没有 JDK，`JAVA_HOME` 也未设置。Codex 报告的 23 项通过来自它的运行环境。若要在本机独立复现，在 Android Studio 的 Terminal（自带 JBR）里跑，或先把 `JAVA_HOME` 指向任一 JDK 17+。


| 文档 | 版本 | 角色 |
|---|---|---|
| `docs/方案文档.md` | v1.2 | 产品与设计总纲（参赛用） |
| `docs/METRICS.md` | **v1.10** | **算法唯一真相**：公式、阈值、数据模型、**15 条**单元测试（T-15 已定型为六例）、总分聚合 §11。v1.9 = 补丁复审回写；**v1.10 = M2 复审回写**（T-15 例 1 期望 10.0→4.0、新增第六例、`flowsChecked`、Issue 区间合并、`resourceOnFlowMm`、§10 装置与代码对齐） |
| `docs/EDITOR.md` | **v1.0** | **编辑器层规格**：`RoomPlan → RoomModel` 映射表（逐字段含证据等级）、`total = null` 的两条禁令、`diagnose()` 与 `computeVertical()` 的重复为何保留及如何钉住、窗台 60mm 偏差 |
| `docs/SHOWROOM.md` | v1.0 | **样板间数据规格**：三个病例定义、家具典型值、一份 JSON 两处消费 |
| `docs/showroom/家具清单.md` | v1.1 | **用户只需核对两列数字**（台面高、长×深）。**坐标已作废旧值，以 `坐标表.md` 为准** |
| `docs/showroom/case-a-window-section.svg` | v1.0 | **病例 A 立面 1:50 + 剖面 A-A 1:20**（冻结几何，可直接进 PPT） |
| `docs/showroom/case-bc-plan.svg` | v1.0 | **病例 B/C 平面**（同一套几何，C 的三件标「仅 C」） |
| `docs/showroom/坐标表.md` | v1.0 | **由图纸同一份数据自动导出**，Codex 照此写 `Fixtures` |
| `tools/draw-cases.mjs` | v1.0 | 几何数据 + SVG 渲染 + 穿模/越界/版式自检（**唯一手改入口**） |
| `docs/audit/A01-report.md` | — | Codex 审计原文（8 组矛盾） |
| `docs/audit/A01-处置.md` | v1.0 | **8 组矛盾的逐条处置**：5 修 / 3 延后，含我自己又抓出的 2 个几何错 |
| `docs/ASSUMPTIONS.md` | v1.1 | **假设审计清单**：53 条假设（VA 13 / GA 10 / CA 8 / PA 9 / TA 6 / DA 7），标注依据 / 错了的后果 / 谁能验 |
| `docs/RESEARCH.md` | v2.0 | **外部证据库**：两批材料（门户/机构 R-A·R-B + 12 篇小红书一手笔记 R-C）、六个新缺口、战略判断 |
| `docs/SURVEY.md` | v1.0 | 窗墙实测任务书：`F-REAL-01` 的数据来源，**不阻塞样板间** |
| `docs/prompts/P01-核心算法层.md` | rev3 | P01 已完成（提交 `23ff0da`） |
| `docs/prompts/P02-其余四维与聚合.md` | rev1 | P02 提示词（METRICS v1.7）。**M1 已完成，提交 `3f40adf`** |
| `docs/audit/P02-M1-review.md` | v1.0 | **M1 复审**：2 个处方 bug、3 个规格缺口、18 条断言复算表、零篡改断言 |
| `docs/prompts/P02-M1-补丁.md` | rev1 | **已完成，提交 `e5ff684`，70 项绿** |
| `docs/prompts/P02-M2-栅格与聚合.md` | rev1 | **已完成，提交 `dba6afc`**（82 项中 81 绿）；含构建第 0 步 |
| `docs/audit/P02-M2-review.md` | v1.0 | **M2 复审**：六例复算表、T-15 例 1 裁决（规格错非代码错）、4 个缺口、`:app` 报错诊断、构建环境结论 |
| `docs/prompts/P03-起步与M2收尾.md` | rev1 | **已完成，提交 `95369b2`**：`:core` 83 项绿 + APK 29.2MB |
| `docs/prompts/P03-多窗口与五维接入.md` | rev1 | **下一轮**：0 步提交并验证 1000 行 ｜ A 接五维 ｜ B 钉两套可达性 ｜ C 剖面窗口 |
| `docs/prompts/A01-假设审计.md` | v1.0 | 已完成（见 `audit/A01-report.md`） |
| `docs/CODEX-协作协议.md` | v1.0 | 分工、六段式提示词结构、回传四件套 |

**冲突时的优先级**：`METRICS.md` > 本文件 > `方案文档.md` > 提示词。提示词只描述"这一轮做什么"，不承载规格数值。

---

## 1. 仓库现状（交接时实测）

- `rootProject.name` = **`Whisker25cm`**
- Gradle 模块：**只有 `:app`**（`settings.gradle.kts` 中 `include(":app")`）
- `:app` 已跑通：AGP 8.8.2 / Kotlin 2.0.0 / Compose / PICO Spatial SDK **6.2.8**，`compileSdk = minSdk = targetSdk = 35`，`arm64-v8a`
- 应用结构：`WhiskerApplication` 内 `launch(::windows)`，两个 WindowContainer —— 默认控制面板 + 体积窗口 `living-room`（`Form.Volumetric`，94×56×72cm）
- 资产：`room-before.glb` / `room-up.glb` / `room-down.glb`
- 工具：`tools/showroom.mjs`（手写拓扑与阈值）、`tools/build-showroom.mjs`（生成 GLB，`node tools/build-showroom.mjs`）
- Git：初始提交 `fd1312c`；`README.md` 已修改未提交；`app/`、`gradle/`、`settings.gradle.kts`、`tools/` 等尚未 `git add`

> 交接动作：**先 `git add -A && git commit` 把现有可运行状态固化**，再让 Codex 动 `settings.gradle.kts`。否则 P01 改坏了没有回退点。

## 2. 本轮范围

**做**：新增 `:core` 纯 JVM 模块 —— 几何工具 + 维度一「垂直领地」+ 证据传播 + 第一问 / 第二问。

**不做**：界面、其余四维、GLB 读取、落点净空的判定。

**不动**：`:app` 的一切。验收时用 `git status --short app/` 输出为空来证明。

### 三个容易混淆的层次（别混为一谈）

| 层 | 选择 | 理由 | 变过吗 |
|---|---|---|---|
| 技术栈 | Kotlin + Compose + PICO Spatial SDK | 多窗口是原生能力（评分硬门槛）、不必学 3D 引擎、界面对 Compose 友好 | **从未变过** |
| 设备限制对策 | 内置样板间为主路径 + 真机扫描为增强 | `Spatial Mesh` / `Spatial ML` 只能上 PICO OS 6 真机，模拟器不支持。**这跟用什么语言无关**，换 Unity 也一样 | **从未变过** |
| 模块划分 | 算法层独立成 `:core`（纯 JVM） | 让评分逻辑不需要设备、不需要模拟器就能被验证 | 上一轮从"独立 JVM 工程"改为"仓库内新增 `:core` 模块"，**因为工程已经存在** |

第三条只改形式，不改实质：`:core` 依然零 Android 依赖，依然用 `:core:test` 验证。边界要说清——省掉的是**设备与模拟器**，不是 Android SDK（Gradle 配置阶段仍会评估 `:app`）。

## 3. Codex 的验收线

```
./gradlew :core:test        # 全绿
```

P01 要求通过的测试：T-01、T-02、T-03（**三例**）、T-04、T-07（**四例**）、T-08、T-09、T-10，外加 `verticalTraceForSingleCabinet` 与 Q2 路线用例。

跑完请回传四样：文件树、测试输出末 30 行、`impl-notes.md` 的偏离清单、任何原始报错。

## 4. 轮次与验收归属

| 轮次 | 内容 | 验收标准 |
|---|---|---|
| **P01（已完成）** | `:core` 骨架 + 几何 + 垂直领地 + 证据引擎 + Q1/Q2 | `:core:test` 全绿；`:app` 零改动 |
| **P02-M1（已完成）** | 维度二 / 三 / 五 + 净空扣分 + 第三问柜门 + 处方校验 + 未封窗警告 | 58 项绿；`audit/P02-M1-review.md` |
| **P02-M1 补丁（已完成）** | 处方 2 个 bug + `interiorsOverlap` + `Refuge.evidence` + 证据对齐 | **70 项绿**（58 + 12）；提交 `e5ff684` |
| **P02-M2（已完成）** | 栅格与墙体 + 维度四（退路按连通性）+ 总分聚合与评级 | **82 项中 81 绿**；唯一红的 `nearby` 是规格期望值错，已裁决为 4.0；提交 `dba6afc` |
| **P03-起步（已完成）** | **A**：`:core` 收尾 4 处 → 83 项<br>**B**：修 `Placement?` → `assembleDebug` 产出 APK | 83 项全绿；APK 29,233,869 字节；提交 `95369b2` |
| **多窗口壳（已完成，未提交）** | 4 窗口：主控 + 器材库 + 诊断 + 立体预览；运行时从 `plan` 生成 GLB；报告导 PNG；`core/editor` 编辑模型 | 样板间坐标与冻结图纸逐个一致（已核） |
| **P03（下一轮）** | **0** 提交并验证 1000 行<br>**A** `toModel()` + 五维接进诊断窗口（含 `total = null` 的正确显示）<br>**B** 钉住 `diagnose()` 与 `computeVertical()` 一致<br>**C** 剖面窗口（高差 × 间隙的联合判读） | 12.6 / null / 25.0 写进回归测试；五个窗口各有不可替代职责；跨窗口同源刷新 |
| P02b | **A\* 猫动线生成** + 处方候选搜索（**已判定可省**，见下） | 维度四本轮 E4，用不到路径 |
| P04 | `data/showroom-{a,b,c}.json` 接入 `:core`；补齐病例 A 的四维标注；落点净空自动求解；接入 `F-REAL-01` | 三个病例跑出**完整**总分与评级；模型与算法同一数据源 |
| P05 | 猫眼视角、跨窗口拖放改造、复检动画、猫耳模式 | 3 分钟演示脚本可一次录完 |

**P02 为什么拆 M1 / M2**：M1 的错误是公式错，M2 的错误是几何错（墙在哪、格怎么铺），排查方式完全不同。混在一轮里，`:core:test` 一红就分不清是哪一类。M1 全绿再进 M2。

**P02b 是否必要（留给用户拍板）**：`computeConflict` 只接收调用方给的 `catPath`，所以本轮不需要 A\*。两条路：

| 方案 | 代价 | 风险 |
|---|---|---|
| 写 A\*（5 段日常循环实时求解） | 一轮工期 + 栅格性能调优 | 演示时"猫的路线实时重算"是真加分项 |
| **预置折线**（在 `draw-cases.mjs` 里手画三条猫动线，进 JSON） | 近乎零 | 拖放改造后路线不会自己变，"实时"变"重算分数" |

倾向先预置、留出 A\* 的时间给 P03 的多窗口——多窗口是评分硬门槛，动线不是。

> **P04 之前不要动 `tools/showroom.mjs`。** 它现有数据（窗台 875、沙发 420）与 `SHOWROOM.md` 病例 A（窗台 1050）不一致，这是预期的：P04 用 JSON 重新生成 GLB 后自动一致。现在改它，会让 P01 期间还在引用的三个 GLB 失效。

### 落点净空的归属（明确回答）

| 阶段 | 内容 |
|---|---|
| **P01** | 只加 `Platform.clearanceMm` 与 `JumpParams.minClearanceMm` 字段、`usable` 过滤条件；`Fixtures` 一律传 `null`；**不写 T-12 断言** |
| **P02** | 落地扣分规则与 `clearanceBlockedIds`，跑 **T-12**（体外传入净空） |
| **P04** | **正式验收**：从 GLB / 空间网格自动求净空 |

**为什么验收放在 P04**：整套几何是「2D 平面多边形 + 单一 `yMm`」，没有体积，P01/P02 阶段算不出上方有没有东西。在拿到样板间三维几何之前做这件事，只能靠猜——而靠猜的净空会直接改变 `A_trip`，把分数污染掉。

## 5. 用户侧并行任务（**都不阻塞 Codex**）

两条独立的线，不要混：

| 线 | 文档 | 数据等级 | 何时做 |
|---|---|---|---|
| **样板间**（当前优先） | `docs/SHOWROOM.md` | E3 典型值 | **现在，不用出门** |
| **窗墙实测** | `docs/SURVEY.md` | E1 实测 | 有空时，为 `F-REAL-01` 与视频准备 |

**用户提问过的关键澄清**：找几个户型图**不等于**完成样板间。户型图只给房间轮廓、门洞、窗洞，也就是 `Zone` 和 `Door`；而决定分数的字段——家具台面高、家具轮廓、**两件家具之间的净间隙**、柜门朝向、噪声源、人流线——户型图一个都没有。一栋房子的"病"几乎全长在家具怎么摆上，不长在墙在哪儿上。详见 `SHOWROOM.md` §0。

同时明确：**样板间不需要实测数据**。它是内置病例，E3 合法；报告上显示「按默认参数推定」恰恰是在演示 E3 机制。实测是给用户自己的家用的，两条路径互不依赖。

### 5.1 窗墙实测的增补要点

Codex 提的那组实测要求是必要的，但它给的清单缺了三项、且有一项规格里原本没有字段。完整版见 **`docs/SURVEY.md`**：

| 项 | Codex 的清单 | 处理 |
|---|---|---|
| 窗台高度 / 进深 | 有 | 保留，但增补「**有效落脚深度**」（扣掉窗框、把手后的净深，常只有 8cm 的一半） |
| 踏板可摆位置 | 有 | 保留 |
| 地面落点 | 有 | 保留，增补「窗台外沿 → 落点的水平偏移」 |
| 柜门开合范围 | 有 | **规格原先无字段**，本轮补入 `CabinetDoor` + `doorOpening`（v1.4 §9.4） |
| **坐标系基准** | **缺** | 补入：原点 = 墙左墙角地面点，+x 沿墙向右，+y 向上，+z 进房间，单位 mm |
| **跳跃链中间节点** | **缺** | 补入：D 组。只量窗台和踏板不够——猫通常是从沙发/床/桌子上去的，不量这条链，第一问就只有半个输入 |
| **窗外安全** | **缺** | 补入：C 组。`safe = false` 是唯一一条不看分数直接弹警告的规则，只有现场能判断 |

**交付物**：三图（墙立面 / 平面 / 窗台剖面 1:10）+ 一表（按字段填）+ 8 张带比例尺的照片，放 `docs/survey/`。

## 6. 已知技术债

| # | 位置 | 问题 | 清理轮次 |
|---|---|---|---|
| 1 | `tools/showroom.mjs` `profile.rise = 0.45` | 用 `Math.abs(Δy) > rise`，**对称**阈值，表达不了"上跳 900 / 下落 1800" | P04 替换为 `JumpParams` |
| 2 | `tools/showroom.mjs` `reach = 0.95` | 用**中心点欧氏距离**，不是多边形边到边距离；L 形家具会失真 | P04 |
| 3 | `tools/showroom.mjs` `links` + BFS | 拓扑无向，与 `METRICS` §4.4 明令禁止的"并查集思路"同类 | P04 |
| 4 | Spatial Mesh / Spatial ML | **只能在 PICO OS 6 真机上跑，模拟器不支持**；真机调试需入围后开放 | 保持内置样板间为主路径 |
| 5 | 猫的形象 | 不做骨骼动画实体猫（恐怖谷 + 吃工期），用光带 + 脚印 + 剪影 | 不做 |
| 6 | `assets/room-before.glb` 等三个 GLB | 窗台 875、沙发 420，与 `SHOWROOM.md` 病例 A（窗台 **1050**）不一致 | P04 由 JSON 重新生成后自动一致，**此前不要改 `showroom.mjs`** |
| 7 | `METRICS` §4.3 `coverTargetRatio = 0.08` | **已自算证伪**：8% 门槛低到"一张床+一个沙发"就跨过。病例 A `Cov/0.08 = 2.09`、病例 B `3.45`，**双双 min 到 1.0** → 垂直领地 25 分里 8.75 分白送，`R_trip`/`C_net` 有效权重被放大到 0.64/0.29，且"达标"永远成立。原判断"房间越大越难达标"方向说反了——**房间越小越容易超标，而所有真实住宅都超标** | 先不动。三病例跑完看完整分布，再决定改分母（按家具占地）、改阈值，还是**直接把这一项换成路径冗余度**（技术债 #8 缺一个位置，正好是这里）。动它会连带 T-02 的 18.875 断言 |
| 8 | 规格缺「路径冗余度」指标 | 现行公式只要 `R_trip = 1.0` 就接近满分，**不管高处只有一条路还是五条路**。但"唯一通路断了就全完"是猫最没安全感的状态 | 三个病例跑完后再决定是否加，现在加是拍脑袋 |
| 9 | `Refuge` 只在规格里，不在代码里 | §6 定义了 `Refuge` 与 `isRefuge()`，但 `Model.kt` 里没有这个类，`RoomModel` 也没有 `refuges` 字段。**维度三与维度四都依赖它** | **已关闭**。v1.7 写进 §2，P02-M1 落到 `Model.kt`（`refuges` + `refugesChecked`）；v1.8 补了 `Refuge.evidence`，因为 v1.7 缺这个字段导致维度三只能硬编码 E2 |
| **10** | **`Door(center, widthMm)` 没有"是否常开"状态** | **处方有效性缺陷，bug 级。** 病例 B 的处方是"砂盆移到卫生间"——**若那扇门平时关着，处方等于没说**，而报告会显示"7 → 17 已达标"。同时"要不要开猫门"是适猫化讨论里最真实的摩擦点 | **已关闭**。v1.7 写进 §2 + §5.2 + §6；P02-M1 落地 `normallyOpen` + `validatePrescription`；M1 补丁（`e5ff684`）修好 `interiorsOverlap` 与 `sourceFor` 两个 bug，`audit/P02-M1-review.md` §1 已关闭 |
| **11** | 抓挠点 / 家具保护完全缺失 | 养猫人最大的实际损失是沙发被抓烂，而它**纯几何可算**，处方又最便宜。且它属于"人的痛点"，正好补 `PA-08` 那一半 | **P02 明确不做**（见下）。它会改病例 B/C 分数，而分数基线要到 P04 才第一次跑出来——现在插队等于把尺子换了再量 |
| **12** | 多猫：`RoomModel.cat` 是单数 | 砂盆数量是硬错，样本里 3 猫 / 5 猫 / 7 猫极普遍 | **v1.7 已写进 §5.1**，但**硬线取 N 不取 N+1**：`CatProfile.count` 早已存在，缺的是规则。取 N+1 会把 T-05 从 14.0 改成 10.0，且 N+1 是建议不是硬错 |
| **13** | 未封窗没有安全警告；`WindowSafety` 不存在 | 中国高层住宅里猫坠楼是头号意外，而 `safe = false` 只考虑了"窗外空调外机当落脚点"，没考虑"窗能开且无纱窗" | **已关闭**。v1.7 写进 §2 + §9.6；P02-M1 落地。`evidence` 默认 E4：没看过只挂观察任务，不报警 |
| **14** | **退路用欧氏距离，可以穿墙** | `refugeEscapeMm` 只算直线距离。**隔一堵墙 500mm 的猫窝会被算成"有退路"**——而这正是维度四乘 1 倍还是 2 倍的分界 | **已关闭**。v1.9 写进 §7.2，P02-M2 落地为「直线预筛 + 四邻域 BFS」。**代价是我漏改了 §10 的断言**：例 1 的 10.0 是直线公式的产物，v1.10 修正为 4.0（见 `audit/P02-M2-review.md` §1.3） |

**技术债 #11（抓挠点）为什么不在 P02 做**：它本身不难（沙发、门套到最近抓挠点的距离），但它会**直接改病例 B/C 的总分**，而三个病例的完整分数要到 P04 才第一次跑出来。先跑出基线，再决定加不加这一项——否则"改前 62 分、改后 78 分"这两个数字无法归因，路演时说不清是哪条改动起了作用。

**新增技术债 #15（v1.7 派生的数据缺口）**：`坐标表.md` 只登记了入户门与卫生间门，但 §3.2 规定**分区边界一律是墙**。病例 B/C 的 Z2 厨房与 Z1 起居之间是开放式（无门套），若不补一扇"宽度等于该段边界"的 `Door`，网格上就是一道墙、`escapeCount` 也是 0 —— 厨房会被判成死胡同，一次白扣 5 分。**P04 写 `data/showroom-*.json` 时必须补这一扇**，样板间图纸本身不用改。

## 7. 待用户确认的外部信息

中国区官网 FAQ 只明确两项硬性提交物：**GitHub 仓库**（私有需分享 Deploy Key）与**说明文档**。以下仍未确认，需登录「提交作品」入口看表单字段：

- 演示视频是否必交、时长上限
- 是否需要提交 APK 或安装说明
- 「说明文档」的模板与格式要求

**不要引用海外 Devpost 的条款**（$50,000、YouTube ≤3 分钟、圣何塞决赛）——那是另一场比赛。

## 8. 一句话给 Codex

> 先读 `docs/METRICS.md` 的 §4 和 §10，再动第一行代码。测试断言是规格，不是建议；跑不通就改实现，不要改断言。
