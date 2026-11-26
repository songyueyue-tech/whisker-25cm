package com.whisker25cm.core.report

import com.whisker25cm.core.metrics.Issue
import com.whisker25cm.core.model.*

fun windowWarnings(model: RoomModel): List<Issue> = model.windows.mapNotNull { window ->
    when {
        window.evidence == Evidence.E4_UNKNOWN -> Issue("确认 ${window.id} 是否可开启、有无纱窗", null, window.evidence)
        window.openable && !window.hasScreen -> Issue("${window.id} 可开启且无纱窗/防护网，建议加装", null, window.evidence)
        else -> null
    }
}
