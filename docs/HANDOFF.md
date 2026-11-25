# HANDOFF · 规格交接

**状态：规格已完成，待 Codex 实现 P01。**
最后更新：2026-11-25 · 提交截止 2026-12-19 09:00（剩 24 天）

| 文档 | 版本 | 角色 |
|---|---|---|
| `docs/方案文档.md` | v1.2 | 产品与设计总纲（参赛用） |
| `docs/METRICS.md` | **v1.3** | **算法唯一真相**：公式、阈值、数据模型、11+1 条单元测试 |
| `docs/prompts/P01-核心算法层.md` | rev2 | 本轮交给 Codex 的完整指令 |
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
| **P01（当前）** | `:core` 骨架 + 几何 + 垂直领地 + 证据引擎 + Q1/Q2 | `:core:test` 全绿；`:app` 零改动 |
| P02 | 其余四维 + 总分聚合 + 处方候选 | T-05、T-06、T-11、**T-12** |
| P03 | 多窗口：沙盘 + 报告 + 剖面的窗口职责划分 | 三个窗口各有不可替代职责，跨窗口联动 |
| P04 | 样板间 GLB 接入 `:core`；**落点净空自动求解** | 真实户型跑出分数；净空由几何求得而非编造 |
| P05 | 猫眼视角、跨窗口拖放改造、复检动画、猫耳模式 | 3 分钟演示脚本可一次录完 |

### 落点净空的归属（明确回答）

| 阶段 | 内容 |
|---|---|
| **P01** | 只加 `Platform.clearanceMm` 与 `JumpParams.minClearanceMm` 字段、`usable` 过滤条件；`Fixtures` 一律传 `null`；**不写 T-12 断言** |
| **P02** | 落地扣分规则与 `clearanceBlockedIds`，跑 **T-12**（体外传入净空） |
| **P04** | **正式验收**：从 GLB / 空间网格自动求净空 |

**为什么验收放在 P04**：整套几何是「2D 平面多边形 + 单一 `yMm`」，没有体积，P01/P02 阶段算不出上方有没有东西。在拿到样板间三维几何之前做这件事，只能靠猜——而靠猜的净空会直接改变 `A_trip`，把分数污染掉。

## 5. 已知技术债

| # | 位置 | 问题 | 清理轮次 |
|---|---|---|---|
| 1 | `tools/showroom.mjs` `profile.rise = 0.45` | 用 `Math.abs(Δy) > rise`，**对称**阈值，表达不了"上跳 900 / 下落 1800" | P04 替换为 `JumpParams` |
| 2 | `tools/showroom.mjs` `reach = 0.95` | 用**中心点欧氏距离**，不是多边形边到边距离；L 形家具会失真 | P04 |
| 3 | `tools/showroom.mjs` `links` + BFS | 拓扑无向，与 `METRICS` §4.4 明令禁止的"并查集思路"同类 | P04 |
| 4 | Spatial Mesh / Spatial ML | **只能在 PICO OS 6 真机上跑，模拟器不支持**；真机调试需入围后开放 | 保持内置样板间为主路径 |
| 5 | 猫的形象 | 不做骨骼动画实体猫（恐怖谷 + 吃工期），用光带 + 脚印 + 剪影 | 不做 |

## 6. 待用户确认的外部信息

中国区官网 FAQ 只明确两项硬性提交物：**GitHub 仓库**（私有需分享 Deploy Key）与**说明文档**。以下仍未确认，需登录「提交作品」入口看表单字段：

- 演示视频是否必交、时长上限
- 是否需要提交 APK 或安装说明
- 「说明文档」的模板与格式要求

**不要引用海外 Devpost 的条款**（$50,000、YouTube ≤3 分钟、圣何塞决赛）——那是另一场比赛。

## 7. 一句话给 Codex

> 先读 `docs/METRICS.md` 的 §4 和 §10，再动第一行代码。测试断言是规格，不是建议；跑不通就改实现，不要改断言。
