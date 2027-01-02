package com.garulf.overwatch.next.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.home.ToastContent
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.NextMotion
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.RectShadow
import com.garulf.overwatch.ui.shadowPainter

internal const val NEXT_NOTICE_TAG = "next-notice"

private val BELOW_CLOCK = 80.dp
private val NOTICE_WIDTH = 300.dp
private val NOTICE_HEIGHT = 64.dp
private val NOTICE_SHAPE = RoundedCornerShape(14.dp)
private val ICON_SIZE = 36.dp
private val ICON_SHAPE = RoundedCornerShape(8.dp)
private val SLIDE = 12.dp
private const val DISC_ALPHA = 0.12f
private val NoticeShadow = RectShadow(Color.Black.copy(alpha = 0.35f), blurRadius = 14.dp)

/** A fading layer cuts off whatever is drawn outside it, so the shadow gets this much room inside. */
private val SHADOW_ROOM = 32.dp

/** A toast in the top right corner, under the clock. */
@Composable
internal fun NextNotice(visible: Boolean, content: ToastContent, modifier: Modifier = Modifier) {
    val instant = LocalLowEffects.current
    val slide = with(LocalDensity.current) { SLIDE.roundToPx() }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(NextMotion.notice(instant)) + slideInHorizontally(NextMotion.notice(instant)) { slide },
            exit = fadeOut(NextMotion.notice(instant)) + slideOutHorizontally(NextMotion.notice(instant)) { slide },
        ) {
            NoticeCard(
                content,
                Modifier
                    .padding(start = SHADOW_ROOM, top = BELOW_CLOCK, end = SAFE_X, bottom = SHADOW_ROOM)
                    .then(if (instant) Modifier else Modifier.noticeShadow()),
            )
        }
    }
}

@Composable
private fun NoticeCard(content: ToastContent, modifier: Modifier) {
    val tokens = LocalNextTokens.current
    Row(
        modifier
            .testTag(NEXT_NOTICE_TAG)
            .width(NOTICE_WIDTH)
            .heightIn(min = NOTICE_HEIGHT)
            .background(tokens.seat, NOTICE_SHAPE)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (content.icon != null || content.family != null) {
            NextNoticeIcon(content.icon, content.family, Modifier.size(ICON_SIZE))
        }
        Column {
            content.title?.let { title ->
                BasicText(
                    title,
                    style = NextType.action.copy(color = tokens.screen),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicText(
                content.body,
                style = if (content.title == null) NextType.action.copy(color = tokens.screen) else NextType.meta.copy(color = tokens.dim),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The source app's [icon], else a disc with a glyph for the notice's [family]. */
@Composable
internal fun NextNoticeIcon(icon: ImageBitmap?, family: NoticeFamily?, modifier: Modifier = Modifier) {
    if (icon != null) {
        Image(icon, contentDescription = null, modifier = modifier.clip(ICON_SHAPE))
        return
    }
    val ink = LocalNextTokens.current.screen
    Box(modifier.background(ink.copy(alpha = DISC_ALPHA), CircleShape), contentAlignment = Alignment.Center) {
        NextIcon(family.glyph, ink, size = 18.dp)
    }
}

private val NoticeFamily?.glyph: NextGlyph
    get() = when (this) {
        NoticeFamily.APPS -> NextGlyph.ALL_APPS
        NoticeFamily.GAME_HOST -> NextGlyph.GAMES
        NoticeFamily.BACKUP -> NextGlyph.RESTART
        NoticeFamily.UPDATES -> NextGlyph.UPDATE
        NoticeFamily.SYSTEM, NoticeFamily.DOORBELL, null -> NextGlyph.BELL
    }

private fun Modifier.noticeShadow(): Modifier = drawWithCache {
    val paint = shadowPainter(NoticeShadow)
    onDrawBehind { paint() }
}
