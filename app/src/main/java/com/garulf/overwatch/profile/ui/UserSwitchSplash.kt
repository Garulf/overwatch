package com.garulf.overwatch.profile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.home.circle
import com.garulf.overwatch.home.stroke
import com.garulf.overwatch.next.profile.NextSwitchSplash
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.theme.OverwatchColors

private val switchBackground = Brush.verticalGradient(listOf(OverwatchColors.Deep, OverwatchColors.Background))

internal const val SWITCHING_PROFILES = "Switching profiles…"

@Composable
internal fun UserSwitchSplash() {
    BackHandler { }
    val blocked = Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent().changes.forEach { it.consume() }
        }
    }
    val announced = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.progressSemantics()
    val angle = switchAngle()
    if (interfaceStyle() == InterfaceStyle.NEXT) {
        NextSwitchSplash(SWITCHING_PROFILES, angle?.let { turn -> { turn.value } }, blocked, announced)
        return
    }
    Column(
        blocked.fillMaxSize().background(switchBackground).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        SwitchIndicator(angle)
        Spacer(Modifier.height(18.dp))
        Text(
            SWITCHING_PROFILES,
            modifier = announced,
            color = OverwatchColors.Text,
            fontSize = 21.sp,
            lineHeight = 25.5.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun switchAngle(): State<Float>? = if (LocalLowEffects.current) null else rememberInfiniteTransition(label = "switch").animateFloat(
    initialValue = 0f,
    targetValue = 360f,
    animationSpec = infiniteRepeatable(tween(1_200, easing = LinearEasing)),
    label = "switchAngle",
)

@Composable
private fun SwitchIndicator(angle: State<Float>?) {
    val icon = remember {
        val path = circle(12f, 7f, 4f) + "M4 21v-1a8 6 0 0 1 16 0v1"
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .apply { stroke(path, OverwatchColors.Text, width = 2f) }.build()
    }
    Image(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier.size(60.dp).drawBehind {
            val ring = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(OverwatchColors.Card, style = ring)
            drawArc(OverwatchColors.AccentLight, angle?.value ?: 0f, if (angle == null) 360f else 90f, false, style = ring)
        }.padding(15.dp),
    )
}
