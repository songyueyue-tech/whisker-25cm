# P01 实现与验收记录

## 1. 规格歧义与处理

- 交接基线为 METRICS v1.3。开发期间更新到 v1.4，§10 的 P01 测试清单相同。
- §4.3 的总分证据按规格返回 E1，缺失房间面积时按 §4.5 返回 E4。问答单独综合阈值与观测证据；未知高度的平台不能作为其他平台的中间踏板。Q1 和 Q2 遇到未知输入均给出观察任务。
- 完全重叠按同一组顺序顶点（可反向、可更换起点）识别，保留最高的可用面；相同高度保留先出现者。部分重叠的平台分别计面积。超过 60 个平台用结果标记提醒调用方。
- Q2 接受调用方给出的路线。只比较相邻节点，取绝对高差最大的一步，并按其方向选择上跳或下落阈值。并列时取先经过的一步。它不生成推荐路线，也不验证所有边的水平间距。
- `rawScore` 是扣分前的加权分，`score` 已扣分并限制在 0–25。面积参数 `refugeDensityMm2` 明示单位，数值沿用 §2。
- E3 观察任务采用记录猫日常自愿上下平台的表述。净空未标注保留平台并返回相应 ID。净空已知且不足时仅过滤，扣分和阻挡清单留给 P02。

## 2. 数值复算

| 用例 | 总面积 / 往返面积（mm²） | 往返比例 / 连贯度 | 覆盖率 | 计算结果 |
|---|---|---|---|---|
| T-02 | 600000 / 600000 | 1 / 1 | 0.024 | 25 × (0.45 + 0.20 + 0.35 × 0.3) = 18.875 |
| T-03 无板 | 1200000 / 0 | 0 / 0 | 0.048 | 5.25 − 4 − 3 = −1.75，最终 0 |
| T-03 一级 | 1380000 / 180000 | 约 0.130435 / 1 | 0.0552 | 两柜均未达到；柜顶到踏板允许下落 1400 mm |
| T-03 两级 | 1560000 / 1560000 | 1 / 1 | 0.0624 | 25 × (0.45 + 0.20 + 0.35 × 0.78) = 23.075 |

## 3. 测试构造器

坐标和高度均为 mm。所有平台使用默认净空 null。`rectangle(x,z,w,d)` 依次产生 (x,z)、(x+w,z)、(x+w,z+d)、(x,z+d)。

| 构造器 | 参数及结果 |
|---|---|
| room | 面积 5000 × 5000，默认无平台、无资源、成年猫 |
| platform / oneCabinet | 原点 (1000,1000)，宽 1200、深 500，高度传入。单柜 ID 为 cab_1 |
| twoAdjacentCabinets | 同上加 cab_2，第二柜原点 (2200,1000)，两个柜顶均高 2000 |
| stepA / stepB | 原点分别为 (1000,1600)、(1000,1900)，均宽 600、深 300，高度分别为 600、1300 |
| modelWithSill | 使用 platform 的矩形，ID 为 sill，标记 window_sill；高度与证据由用例传入 |
| RoomModel.plus | 追加指定平台，复制原始房间数据 |

## 4. 已知未覆盖

- P02 负责净空扣分及 T-12、其余四维与 Q3。P04 接入样板间三维几何并求解实际净空。
- 地面边使用 §4.2 的高度简化，尚不判断椅子挡住地面起跳区或落地区的情形。
- P04 接入时须替换 `tools/showroom.mjs` 的对称高差、中心点距离和无向拓扑。当前应用仍使用原有样板间逻辑。
- 完整工程配置时 Gradle 提示 `The Kotlin Gradle plugin was loaded multiple times in different subprojects`。两个模块按本轮约束分别声明 2.0.0；如后续允许调整根工程，可集中声明插件版本。此次 JVM 验收成功，未构建 APK。

## P02 · M1 实现交接

### 1. 规格取舍与偏离

- 维度一按 P02 §七.7 合并可用面和阈值的证据，地面面积缺失仍返回 E4；METRICS §4.3 伪代码末行仍是 E1。同时补了上次交接要求的虚拟地面守卫和回归测试。
- 食、水、砂均未标注时返回 null/E4。砂盆数等于猫数只给建议；少于猫数按实际扣分封顶 8。藏身点按点扣逃逸分，单出口分区另按区计一次。
- 同类资源有多个时，MoveResource 可传可选的原坐标 from，匹配唯一源点；找不到或不能唯一匹配时拒绝应用。applyPrescription 先检查位置和门状态。AddPlatform 在平面检查投影是否接触既有可站面；AddRefuge 校验目标分区和位置。
- 柜门用闭合方向到开启方向之间的短弧；依据为二维障碍轮廓。E4 窗输出观察任务，以 Issue.evidence 与安全警告区分，两者 deduction 均为 null。
- 感知负荷按 §8 的可执行规则计算噪声；证据取噪声源、资源点与默认半径中最低一级。强光覆盖区、通风状态未在 v1.7 定义可计算输入，省略号中的其他感知扣分未实现。

### 2. 数值与验收

- T-06：25㎡ 需两个藏身点。储藏间一个合格藏身点、一个可通行门，20−2−3−4=11。
- T-13：半径 450，20 mm 采样。擦边首碰相对铰链 (170,408)，atan2(408,170)=67.38°；挡门首碰 (440,50)，atan2(50,440)=6.48°；外侧踏板最近点距铰链 500 mm，开足 90°。
- 使用 JDK 21、Gradle 8.10.2 和本机缓存执行 `.\gradlew.bat :core:test --offline --console=plain`。P01 基线已有 23 项；只扩模型后重跑通过。最终 JUnit XML 为 58 项（新增 35），失败、错误、跳过均为 0。git status --short app/ 输出为空。原始报错：无。以下为末 30 行（本次总输出不足 30 行）。

```text
The Kotlin Gradle plugin was loaded multiple times in different subprojects, which is not supported and may break the build.
This might happen in subprojects that apply the Kotlin plugins with the Gradle 'plugins { ... }' DSL if they specify explicit versions, even if the versions are equal.
Please add the Kotlin plugin to the common parent project or the root project, then remove the versions in the subprojects.
If the parent project does not need the plugin, add 'apply false' to the plugin line.
See: https://docs.gradle.org/current/userguide/plugins.html#sec:subprojects_plugins_dsl
The Kotlin plugin was loaded in the following projects: ':app', ':core'
> Task :core:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :core:processResources NO-SOURCE
> Task :core:processTestResources NO-SOURCE
> Task :core:compileKotlin
> Task :core:compileJava NO-SOURCE
> Task :core:classes UP-TO-DATE
> Task :core:compileTestKotlin
> Task :core:compileTestJava NO-SOURCE
> Task :core:testClasses UP-TO-DATE
> Task :core:test

BUILD SUCCESSFUL in 2s
3 actionable tasks: 3 executed
```

### 3. 测试构造器与文件树

所有坐标和尺寸单位均为 mm。storeRoom 区域从 (0,0) 到 (1800,2000)，门心 (900,0)、宽 800；refuge 在 (600,600)，有顶、两侧围合、遮挡 0.5，openCorner 只取消顶。windowOpenable 的窗段 (0,0) 至 (900,0)，台高 1050。wardrobeDoor 铰链 (2000,600)，门宽 450，方位 0° 至 90°。modelWithStepAt 按中心构造 600×300、高 400 的踏板；modelWithoutObstacles 为空房。resource 接收类型、坐标、房间，证据 E1。oneCabinet 追加可空净空参数。处方测试两个区域各 2000×2000，共用门心 (2000,1000)、宽 700。

```text
core/src/main/kotlin/com/whisker25cm/core/
  model/     Model.kt, Params.kt
  geom/      Polygon.kt, Sampling.kt
  metrics/   DimensionResult.kt, Vertical.kt, Resources.kt, Refuge.kt, Sensory.kt
  report/    Door.kt, Safety.kt, Prescriptions.kt
core/src/test/kotlin/com/whisker25cm/core/
  Fixtures.kt, SamplingTest.kt, ResourcesTest.kt, RefugeTest.kt, SensoryTest.kt
  ClearanceTest.kt, DoorTest.kt, SafetyTest.kt, PrescriptionTest.kt
docs/impl-notes.md
```

### 4. 本轮边界

M2 的栅格、隔墙退路、T-15、总分和评级待下一轮。柜门测试只验证平面侵入；窗墙真实净空与竖向家具碰撞尚未验收。此次运行没有加载 SVG、构建 APK 或测量真实住宅。

## P02-M2 实现与验收（2026-11-29）

### 1. 第 0 步与范围

改算法前先运行 `gradlew.bat :app:assembleDebug --console=plain`。首次 4 秒失败；确认本机平台 android-35 后写入 Git 忽略的 local.properties，指向 C:/Users/Administrator/AppData/Local/Android/Sdk。重试时 Gradle 安装了 SDK Build-Tools 35.0.0，通过依赖检查，随后 Kotlin 编译失败。无本次 APK，app/ 源码和依赖均未修改。两个失败的原始诊断：

```text
Could not determine the dependencies of task ':app:compileDebugJavaWithJavac'.
> SDK location not found. Define a valid SDK location with an ANDROID_HOME environment variable or by setting the sdk.dir path in your project's local properties file at 'C:\work\whisker-25cm\project\local.properties'.
BUILD FAILED in 4s

> Task :app:compileDebugKotlin FAILED
e: file:///C:/work/whisker-25cm/project/app/src/main/java/com/whisker25cm/app/WhiskerApplication.kt:78:27 Argument type mismatch: actual type is 'com.pico.spatial.ui.foundation.dsl.Placement?', but 'com.pico.spatial.ui.foundation.dsl.Placement' was expected.
Execution failed for task ':app:compileDebugKotlin'.
> A failure occurred while executing org.jetbrains.kotlin.compilerRunner.GradleCompilerRunnerWithWorkers$GradleKotlinCompilerWorkAction
   > Compilation error. See log for more details
BUILD FAILED in 1m 25s
28 actionable tasks: 28 executed
```

### 2. 数值、偏离与待决事项

- 以本轮提示词 §5.1 的 z=1000、每段 200 mm 为测试基准；METRICS §10 的旧示例仍写 z=300、每段 50 mm。无遮挡布局和隔墙布局均取 4000×4000，使所有藏身点在房内。
- T-15 例 1 的藏身点 (1000,2200) 到热区中心 (1000,1000) 距离 1200 mm。逐段验证的十个中点横坐标为 100,300,…,1900。按四邻域，最短路长为 1200+|x−1000| mm。仅 700、900、1100、1300 四段满足预算 1500；另六段各计双倍。未加权热区占比 0.5，加权占比 (800+2400)/4000=0.8，得 3.999999999999999。保留原断言 10.0。若希望该例覆盖「每一段都有退路」，建议将该例的藏身点改至 (1000,1500)，实测前需由规格侧确认；或保留现有几何，确认期望 4.0。
- 例 5 的远门绕行不能提供预算内退路，十段均双倍，加权占比 1.0，得 0.0。例 2/3/4 也均为 0。8×8 m 房间在 50 mm 格下为 160×160=25,600 格。
- 缺维度三且其余满分时，total 和 grade 为 null，missing 为 [藏身与逃逸]，只显示 80/80。附加资源扣分按 §7.2 伪代码遍历全部资源；闭门按不可通行处理。合格资源读数使用 0.0，建议仍为 null。

### 3. 文件树与构造器

```text
core/src/main/kotlin/com/whisker25cm/core/
  geom/Grid.kt
  metrics/Conflict.kt, Resources.kt
  report/Total.kt
core/src/test/kotlin/com/whisker25cm/core/
  Fixtures.kt, GridTest.kt, ConflictTest.kt, TotalTest.kt, ResourcesTest.kt
docs/impl-notes.md
```

straightPath 从 (0,1000) 至 (4000,1000)。mWithHotPath 的人流止于 x=2000，宽 1000，频次 6。walledRooms 在 z=2000 共边，门心 (3900,2000)，宽 400。本轮使用合成路径，未实施 A*。

### 4. 测试与原始报错

栅格阶段 73 项通过。冲突阶段 78 项中仅例 1 失败。独立聚合 4 项通过。最终全量 82 项中 81 项通过；原有 70 项全部通过。以下为最终输出末 30 行：

```text
See: https://docs.gradle.org/current/userguide/plugins.html#sec:subprojects_plugins_dsl
The Kotlin plugin was loaded in the following projects: ':app', ':core'
> Task :core:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :core:processResources NO-SOURCE
> Task :core:processTestResources NO-SOURCE
> Task :core:compileKotlin
> Task :core:compileJava NO-SOURCE
> Task :core:classes UP-TO-DATE
> Task :core:compileTestKotlin
> Task :core:compileTestJava NO-SOURCE
> Task :core:testClasses UP-TO-DATE

> Task :core:test FAILED

ConflictTest > nearby FAILED
    java.lang.AssertionError at ConflictTest.kt:16

82 tests completed, 1 failed

FAILURE: Build failed with an exception.

* What went wrong:
Execution failed for task ':core:test'.
> There were failing tests. See the report at: file:///C:/work/whisker-25cm/project/core/build/reports/tests/test/index.html

* Try:
> Run with --scan to get full insights.

BUILD FAILED in 2s
3 actionable tasks: 3 executed
```

## P02-M2 收尾与 P03 起步

### 1. A 段改动

- T-15 例 1 使用原坐标，断言现在为 `assertEquals(4.0, r.score.unwrap(), 1e-6, ...)`。例 6 使用 `result(1550.0)` 并断言 10.0。两例还分别核对连续区间数量和累计无退路长度。
- 人流状态在 `RoomModel` 末尾追加 `val flowsChecked: Boolean = false`，兼容已有位置参数。缺数据时进入 `if (model.humanFlows.isEmpty() && !model.flowsChecked)` 并返回 null/E4。
- 区间在出界或离开热区时执行 `flushRun(a); continue`，找到退路时执行 `flushRun(a)`；无退路时执行 `exposedLen += segment`、记录起点并累加区间长度。路径末尾用 `catPath.lastOrNull()?.let(::flushRun)` 处理空路径。区间文案包含“走过去”。结果的可空字段 `exposedLengthMm` 让报告层可以直接读取长度，其他维度默认 null。
- 资源点阈值使用 `distanceToPolyline(resource.pos, it.polyline) < params.resourceOnFlowMm`。新字段追加在 JumpParams 末尾，默认 300 mm。

### 2. 测试总数与文件树

上轮 82 项中 81 项通过；此次先验收 core，JUnit XML 为 83 项通过，失败、错误、跳过均为 0。原坐标的热区十段中四段可达，3200/4000=0.8，得 4.00；无退路的两个区间合计 1200 mm。新例十段均可达，得 10.00。与审查复算一致。

```text
core/src/main/kotlin/com/whisker25cm/core/
  model/{Model,Params}.kt
  metrics/{Conflict,DimensionResult}.kt
core/src/test/kotlin/com/whisker25cm/core/ConflictTest.kt
app/src/main/java/com/whisker25cm/app/WhiskerApplication.kt
docs/impl-notes.md
```

### 3. B 段 SDK 核查与构建产物

A 全绿后先只读查看 Gradle 缓存。com.pico.spatial.ui:foundation:6.2.8 缓存中只有 AAR 和 POM；采用 Android Studio JBR 的 javap 检查 AAR 对应 classes.jar 的 Placement、Placement$Companion 和 WindowContainerKt，并追踪平台层 SUISpatialContainerManager.registerDefaultWindowContainer。

1. Kotlin 工厂名称为 none、top、bottom、left、right、placement；另有 SDK 内部的默认回调 getter。
2. none() 返回 SDK 的 None 实例，anchor 为 null，orientation 为 None，offset 为 Dp.Unspecified。用于不指定相对放置。
3. 当前 WindowContainer 重载接收可省略的 placement 回调，JVM 为可空 Function1<PlacementContext, Placement>，Kotlin 接收者是 PlacementContext，提供回调时结果须为非空 Placement。另一重载接收 ContainerProperties 配置 lambda。
4. DefaultWindowContainer 将注册委托到 replaceDefaultWindowContainer；注册动作本身不能保证 placement 回调的 containers 列表中始终含有名为 Default 的项。选候选 2，保留 Placement.right(it)，缺省时用 Placement.none()。核查工具的首次尝试发现 PyCharm JBR 没有 javap，改用本机 Android Studio JBR，不涉及应用试编。

产物 `app/build/outputs/apk/debug/app-debug.apk`，29,233,869 字节。已检查 APK 内含 room-before.glb、room-up.glb、room-down.glb。验证范围为编译和打包。

### 4. 原始诊断与验收输出

首次 SDK 定位失败的原文与修复前编译错误另见上一节“第 0 步与范围”。上次修复前的完整 Gradle 失败诊断：

```text
> Task :app:compileDebugKotlin FAILED
e: file:///C:/work/whisker-25cm/project/app/src/main/java/com/whisker25cm/app/WhiskerApplication.kt:78:27 Argument type mismatch: actual type is 'com.pico.spatial.ui.foundation.dsl.Placement?', but 'com.pico.spatial.ui.foundation.dsl.Placement' was expected.

FAILURE: Build failed with an exception.

* What went wrong:
Execution failed for task ':app:compileDebugKotlin'.
> A failure occurred while executing org.jetbrains.kotlin.compilerRunner.GradleCompilerRunnerWithWorkers$GradleKotlinCompilerWorkAction
   > Compilation error. See log for more details

* Try:
> Run with --stacktrace option to get the stack trace.
> Run with --info or --debug option to get more log output.
> Run with --scan to get full insights.
> Get more help at https://help.gradle.org.

BUILD FAILED in 12s
28 actionable tasks: 1 executed, 27 up-to-date
```

本轮两次验收均成功。Gradle 仍提示 Kotlin 插件在多个子项目加载。core 输出末 30 行（实际不足 30 行）：

```text
The Kotlin Gradle plugin was loaded multiple times in different subprojects, which is not supported and may break the build.
This might happen in subprojects that apply the Kotlin plugins with the Gradle 'plugins { ... }' DSL if they specify explicit versions, even if the versions are equal.
Please add the Kotlin plugin to the common parent project or the root project, then remove the versions in the subprojects.
If the parent project does not need the plugin, add 'apply false' to the plugin line.
See: https://docs.gradle.org/current/userguide/plugins.html#sec:subprojects_plugins_dsl
The Kotlin plugin was loaded in the following projects: ':app', ':core'
> Task :core:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :core:processResources NO-SOURCE
> Task :core:processTestResources NO-SOURCE
> Task :core:compileKotlin
> Task :core:compileJava NO-SOURCE
> Task :core:classes UP-TO-DATE
> Task :core:compileTestKotlin
> Task :core:compileTestJava NO-SOURCE
> Task :core:testClasses UP-TO-DATE
> Task :core:test

BUILD SUCCESSFUL in 9s
3 actionable tasks: 3 executed
```

assembleDebug 输出末 20 行：

```text
> Task :app:mergeExtDexDebug UP-TO-DATE
> Task :app:mergeLibDexDebug UP-TO-DATE
> Task :app:mergeDebugJniLibFolders UP-TO-DATE
> Task :app:mergeDebugNativeLibs UP-TO-DATE
> Task :app:stripDebugDebugSymbols UP-TO-DATE
> Task :app:validateSigningDebug UP-TO-DATE
> Task :app:writeDebugAppMetadata UP-TO-DATE
> Task :app:writeDebugSigningConfigVersions UP-TO-DATE
> Task :app:compileDebugKotlin
> Task :app:compileDebugJavaWithJavac NO-SOURCE
> Task :app:processDebugJavaRes
> Task :app:dexBuilderDebug
> Task :app:mergeProjectDexDebug
> Task :app:mergeDebugJavaResource
> Task :app:packageDebug
> Task :app:createDebugApkListingFileRedirect
> Task :app:assembleDebug

BUILD SUCCESSFUL in 9s
34 actionable tasks: 7 executed, 27 up-to-date
```
