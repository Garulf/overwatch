package com.garulf.overwatch.next.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import com.garulf.overwatch.next.player.UpNextFrame
import com.garulf.overwatch.next.player.UpNextTitle
import com.garulf.overwatch.plex.live.Programme
import kotlinx.coroutines.delay

private const val SECOND_MS = 1_000L
private const val NOTICE_MS = 60_000L
private const val RECHECK_MS = 60_000L
private val WIDTH = 380.dp

/** The programme that follows on a channel, known from a minute before it starts until it does. */
internal class LiveUpNext(private val clock: () -> Long, private val load: suspend (nowMs: Long) -> List<Programme>) {
    private var following by mutableStateOf<Programme?>(null)
    private var hidden by mutableStateOf<Programme?>(null)
    val programme: Programme? get() = following.takeIf { it != hidden }
    var seconds by mutableIntStateOf(0)
        private set
    val fraction get() = seconds * SECOND_MS / NOTICE_MS.toFloat()

    fun hide() {
        hidden = following
    }

    suspend fun follow() {
        var programmes = emptyList<Programme>()
        while (true) {
            if (following == null) programmes = load(clock())
            val now = clock()
            val next = programmes.firstOrNull { it.startMs > now }
            val wait = next?.let { it.startMs - now } ?: Long.MAX_VALUE
            if (wait <= NOTICE_MS) {
                seconds = ((wait + SECOND_MS - 1) / SECOND_MS).toInt()
                following = next
                delay((wait - 1) % SECOND_MS + 1)
            } else {
                following = null
                delay(minOf(wait - NOTICE_MS, RECHECK_MS))
            }
        }
    }
}

@Composable
internal fun LiveUpNextCard(programme: Programme, upNext: LiveUpNext, imageLoader: ImageLoader?, modifier: Modifier = Modifier) {
    val clockTime = rememberClockTime()
    UpNextFrame(WIDTH, "Starts in ${upNext.seconds}s", { upNext.fraction }, modifier) {
        UpNextTitle(
            programme.picture,
            above = programme.show.takeIf { programme.detail != null },
            title = programme.detail ?: programme.heading,
            facts = programme.times(clockTime),
            imageLoader,
        )
    }
}
