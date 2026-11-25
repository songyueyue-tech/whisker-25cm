# 胡须 25cm · Whisker 25cm

面向养猫人的 PICO 空间改造应用。在同一个三维客厅里找出猫的动线断点，预览矮凳和踏板的摆放位置，再查看猫从地面通往窗台、柜顶和返回的路线。

## 首版体验

1. 在方案面板点 **打开 3D 客厅**。面板负责切换方案和说明改造原因，独立的体积窗口展示客厅模型。
2. 选择 **改造前**，查看两段橙色虚线。地面到窗台需要中间落脚点，窗台到柜顶需要高处过渡。
3. 选择 **上行动线**，查看矮凳、低踏板、高踏板和连通的绿色路线。猫形标记沿路线移动。
4. 选择 **下行动线**，查看同一组落脚点的反向顺序。可用 **重播** 再看一次。

首版使用一间预设客厅。路线从手工定义的落脚点和相邻关系生成，并按示例的水平距离和高差筛选。窗台与柜顶是示例模型的一部分。真实住宅中的落脚点深度、防滑、窗户防护、固定方式和承重需要现场复核。

## 本地运行

使用 JDK 17 或 21、Android SDK Platform 35，以及 PICO OS 6 模拟器或 PICO Space Pro。项目使用 Kotlin、Compose 和 PICO Spatial SDK 6.2.8。可以通过 Android Studio 打开仓库根目录，或在配置好 `JAVA_HOME` 和 Android SDK 后使用 Gradle Wrapper。

```powershell
.\gradlew.bat :app:assembleDebug
```

在已启动的 PICO 模拟器上安装并打开应用。

```powershell
pico-cli device list
pico-cli app install app/build/outputs/apk/debug/app-debug.apk
pico-cli app launch com.whisker25cm.app
```

示例客厅、改造方案和路线拓扑在 `tools/showroom.mjs`。模型已经放在 `app/src/main/assets`，修改场景后可用 Node.js 重新生成。

```powershell
node tools/build-showroom.mjs
```

项目目标是 [PICO Space Program 2026 中国区的 Spatial 空间应用创作方向](https://spaceprogram-cn.picoxr.com/)。开发环境参考 [PICO 原生空间应用快速上手](https://developer.picoxr.com/document/pico-cli/quickstart-spatial/)和 [PICO Spatial UI 官方示例](https://github.com/Pico-Developer/PICO-Spatial-SDK-Sample-SpatialUI)。
