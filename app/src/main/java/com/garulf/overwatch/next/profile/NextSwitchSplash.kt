package com.garulf.overwatch.next.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.ui.NextScreen
import com.garulf.overwatch.ui.theme.LocalAccent

private val RING = 56.dp
private const val RING_WEIGHT = 0.17f
private const val ARC = 90f

/** Overwatch's mark as a turning ring. With no [angle] it stands still. */
@Composable
internal fun NextSwitchSplash(text: String, angle: (() -> Float)?, modifier: Modifier, textModifier: Modifier) {
    NextScreen {
        val tokens = LocalNextTokens.current
        val accent = LocalAccent.current
        Column(
            modifier.fillMaxSize().background(tokens.room),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Spacer(
                Modifier.size(RING).padding(RING * RING_WEIGHT / 2).drawBehind {
                    val ring = Stroke(RING.toPx() * RING_WEIGHT, cap = StrokeCap.Round)
                    drawCircle(if (angle == null) accent else tokens.line, style = ring)
                    if (angle != null) drawArc(accent, angle(), ARC, false, style = ring)
                },
            )
            BasicText(text, style = NextType.row.copy(color = tokens.screen), modifier = textModifier.padding(top = 22.dp))
        }
    }
}
