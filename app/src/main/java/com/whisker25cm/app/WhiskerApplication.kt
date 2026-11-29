package com.whisker25cm.app

import android.app.Application
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.ui.foundation.content.Source
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.loadFrom
import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.Form
import com.pico.spatial.ui.foundation.dsl.Placement
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import com.pico.spatial.ui.foundation.dsl.WindowContainerSize
import com.pico.spatial.ui.foundation.dsl.launch
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.resize.VolumeBasePanelType
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity
import kotlinx.coroutines.CancellationException

private const val ROOM_WINDOW = "living-room"

class LaunchActivity : SpatialLaunchActivity()

class WhiskerApplication : Application() {
    private var selection by mutableStateOf(Selection())

    override fun onCreate() {
        super.onCreate()
        launch(::windows)
    }

    private fun windows(scope: SpatialAppScope) = with(scope) {
        DefaultWindowContainer {
            val navigator = LocalSpatialNavigator.current
            ControlPanel(
                selection = selection.mode,
                onOpenRoom = { navigator.openWindowContainer(ROOM_WINDOW) },
                onSelect = { selection = Selection(it, selection.replay + 1) },
            )
        }
        WindowContainer(
            id = ROOM_WINDOW,
            form = Form.Volumetric,
            defaultSize = WindowContainerSize(0.94f, 0.56f, 0.72f, LengthUnit.Meters),
            defaultVolumeBasePanelType = VolumeBasePanelType.None,
            placement = { containers.firstOrNull { it.id == "Default" }?.let { Placement.right(it) } ?: Placement.none() },
        ) {
            Showroom(selection)
        }
    }
}

private enum class Mode(val title: String, val asset: String) {
    Before("改造前", "room-before.glb"),
    Up("上行动线", "room-up.glb"),
    Down("下行动线", "room-down.glb"),
}

private data class Selection(val mode: Mode = Mode.Before, val replay: Int = 0)

@Composable
private fun Showroom(selection: Selection) {
    key(selection) {
        var failed by remember { mutableStateOf(false) }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            SpatialView(modifier = Modifier.fillMaxSize()) { content, _ ->
                try {
                    val room = Entity.loadFrom(Source.assets(selection.mode.asset))
                    content.addEntity(room)
                    room.getAnimationResources().firstOrNull()?.let { room.playAnimation(it) }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Log.e("Whisker", "Could not open ${selection.mode.asset}", error)
                    failed = true
                }
            }
            if (failed) Label("模型加载失败，请重新选择动线。", 18, cream)
        }
    }
}

private val ink = Color(0xFF17231F)
private val cream = Color(0xFFF3EFE2)
private val muted = Color(0xFFB2C2B5)
private val green = Color(0xFFA2E5C1)
private val orange = Color(0xFFFFAD8E)
private val card = Color(0xFF24342B)

@Composable
private fun ControlPanel(selection: Mode, onOpenRoom: () -> Unit, onSelect: (Mode) -> Unit) {
    val before = selection == Mode.Before
    val accent = if (before) orange else green
    Column(
        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp)).background(ink)
            .verticalScroll(rememberScrollState()).padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Label("胡须 25cm", 15, green, FontWeight.SemiBold)
            Label("给猫一条立体动线", 34, cream, FontWeight.SemiBold)
            Label("示例客厅  ·  地面、窗台与柜顶", 17, muted)
        }
        Action("打开 3D 客厅", true, Modifier.fillMaxWidth(), onOpenRoom)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (mode in Mode.entries) {
                Action(mode.title, selection == mode, Modifier.weight(1f)) { onSelect(mode) }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(card).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            if (before) {
                Label("两处动线断点", 21, accent, FontWeight.SemiBold)
                Label("地面 → 窗台  ·  缺少中间落脚点", 17, cream)
                Label("窗台 → 柜顶  ·  缺少高处过渡", 17, cream)
                Label("橙色虚线标出需要补接的跨度。", 15, muted)
            } else {
                Label(if (selection == Mode.Up) "从地面到柜顶" else "从柜顶回到地面", 21, accent, FontWeight.SemiBold)
                Label("窗台下增加独立矮凳和低踏板。", 17, cream)
                Label("窗台与柜顶之间补一块高踏板。", 17, cream)
                Label("绿色实线显示拟议路线，猫形标记沿线移动。", 15, muted)
            }
        }
        if (!before) {
            Action("重播", false, onClick = { onSelect(selection) })
        }
        Label("示例路线按预设几何条件生成。实际改造前需现场复核。", 14, muted)
    }
}

@Composable
private fun Action(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier.heightIn(min = 48.dp).clip(shape).background(if (selected) green else card)
            .border(1.dp, if (selected) green else Color(0xFF43574A), shape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Label(label, 16, if (selected) ink else cream, FontWeight.SemiBold)
    }
}

@Composable
private fun Label(label: String, size: Int, color: Color, weight: FontWeight = FontWeight.Normal) {
    BasicText(label, style = TextStyle(color = color, fontSize = size.sp, lineHeight = (size + 6).sp, fontWeight = weight))
}
