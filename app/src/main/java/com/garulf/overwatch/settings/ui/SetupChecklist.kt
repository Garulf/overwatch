package com.garulf.overwatch.settings.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.ui.theme.LocalInk
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.onPage

@Composable
internal fun SetupChecklist(checks: List<SetupCheck>, open: (Setting, String) -> Unit) {
    val ready = checks.count { it.state == Readiness.READY }
    val attention = checks.count { it.state == Readiness.ACTION }
    val progress = if (attention == 1) "1 needs attention" else "$attention need attention"
    SettingRow(
        title = "Review integration health",
        subtitle = "$ready ready  ·  $progress",
        value = "Open",
    ) { open(Setting.CONNECTIONS, "Review integration health") }
    var group: Readiness? = null
    for (check in checks.sortedBy { it.state }) {
        if (group != check.state) {
            SectionHeader(check.state.label, first = group == null)
            group = check.state
        }
        key(check.title) {
            CheckRow(check, check.detail, open)
        }
    }
}

@Composable
internal fun CheckRow(check: SetupCheck, detail: String, open: (Setting, String) -> Unit) {
    SettingRow(
        title = check.title,
        subtitle = detail,
        value = check.action,
        leading = { CheckIndicator(check.state) },
        onClick = { open(check.setting, check.title) },
    )
}

@Composable
private fun CheckIndicator(state: Readiness) {
    val color = when (state) {
        Readiness.READY -> OverwatchColors.StatGreen.onPage()
        Readiness.ACTION -> Color(0xFFFFCF68).onPage()
        Readiness.PENDING -> OverwatchColors.PersonaOnline.onPage()
        Readiness.OPTIONAL, Readiness.LOCKED -> LocalInk.current.icon
    }
    Canvas(Modifier.size(14.dp).semantics { contentDescription = state.label }) {
        val d = size.minDimension
        drawCircle(color.copy(alpha = 0.2f))
        if (state == Readiness.READY) {
            val mid = Offset(d * 0.42f, d * 0.67f)
            drawLine(color, Offset(d * 0.23f, d * 0.48f), mid, d * 0.11f, StrokeCap.Round)
            drawLine(color, mid, Offset(d * 0.76f, d * 0.32f), d * 0.11f, StrokeCap.Round)
        } else {
            drawCircle(color, d * 0.22f)
        }
    }
}
