package com.garulf.overwatch.next.status

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.LocalTextStyle
import com.garulf.overwatch.home.NetworkKind
import com.garulf.overwatch.home.RemoteStatus
import com.garulf.overwatch.home.description
import com.garulf.overwatch.home.rememberMinuteTick
import com.garulf.overwatch.next.home.BarReading
import com.garulf.overwatch.next.home.NoticeBell
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextDark
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.NextTheme
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.ui.NextClock
import com.garulf.overwatch.profile.ui.AvatarTile
import com.garulf.overwatch.status.SystemItem
import com.garulf.overwatch.status.SystemReadings
import com.garulf.overwatch.ui.theme.LocalAccent

private val BAR_HEIGHT = 36.dp
internal val NEXT_STATUS_FADE = 28.dp
private val EDGE = 24.dp
private val ITEM_GAP = 9.dp
private val AVATAR = 22.dp

private val fade = NextDark.room.let { dark ->
    Brush.verticalGradient(
        0f to dark,
        0.4f to dark.copy(alpha = 0.8f),
        0.7f to dark.copy(alpha = 0.35f),
        1f to dark.copy(alpha = 0f),
    )
}

/** A fade covers less than a flat bar, so it starts darker than the [opacity] that would suit one. */
internal fun fadeStrength(opacity: Float): Float = 1f - (1f - opacity) * (1f - opacity)

/** Next's bar over another app: pale on a shade that fades out below it, whatever the colour mode. */
@Composable
internal fun NextStatusFrame(opacity: () -> Float, inset: Dp, accent: Color, content: @Composable RowScope.() -> Unit) {
    CompositionLocalProvider(
        LocalNextTokens provides NextDark,
        LocalAccent provides accent,
        LocalTextStyle provides NextType.typeface,
    ) {
        NextTheme {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(BAR_HEIGHT + NEXT_STATUS_FADE)
                    .drawBehind { drawRect(fade, alpha = fadeStrength(opacity())) },
            ) {
                Row(
                    Modifier.fillMaxWidth().height(BAR_HEIGHT).padding(horizontal = inset + EDGE - ITEM_GAP),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                    content = content,
                )
            }
        }
    }
}

@Composable
internal fun NextStatusItem(item: SystemItem, readings: SystemReadings, modifier: Modifier) {
    val ink = LocalNextTokens.current.screen
    Row(modifier.padding(horizontal = ITEM_GAP), verticalAlignment = Alignment.CenterVertically) {
        when (item) {
            SystemItem.SEARCH -> NextIcon(NextGlyph.SEARCH, ink, description = "Search")
            SystemItem.REMOTE -> readings.remote?.let { Remote(it) }
            SystemItem.UPDATE -> NextIcon(NextGlyph.UPDATE, ink, description = "Update available")
            SystemItem.NOTIFICATIONS -> NoticeBell(readings.unread, ink)
            SystemItem.NETWORK -> Network(readings.network)
            SystemItem.WEATHER -> readings.weather?.let { BarReading(it, ink) }
            SystemItem.CLOCK -> NextClock(rememberMinuteTick().value)
            SystemItem.PROFILE -> readings.profile?.let { AvatarTile(it, AVATAR, shape = CircleShape) }
            SystemItem.MUSIC, SystemItem.SYNC -> Unit
        }
    }
}

@Composable
private fun Remote(remote: RemoteStatus) {
    val tokens = LocalNextTokens.current
    val description = remote.description()
    val text = when {
        !remote.connected -> "Remote off"
        remote.batteryPercent == null -> "Remote"
        else -> "Remote ${remote.batteryPercent}%"
    }
    BasicText(
        text,
        style = NextType.action.copy(color = if (remote.connected) tokens.screen else tokens.dim),
        maxLines = 1,
        modifier = Modifier.clearAndSetSemantics { contentDescription = description },
    )
}

@Composable
private fun Network(kind: NetworkKind) {
    val ink = LocalNextTokens.current.screen
    when (kind) {
        NetworkKind.WIFI -> NextIcon(NextGlyph.WIFI, ink, description = "Wi-Fi")
        NetworkKind.ETHERNET -> NextIcon(NextGlyph.ETHERNET, ink, description = "Ethernet")
        NetworkKind.NONE -> NextIcon(NextGlyph.WARNING, ink, description = "Offline")
    }
}
