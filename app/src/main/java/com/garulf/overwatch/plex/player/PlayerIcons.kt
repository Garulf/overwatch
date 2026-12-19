package com.garulf.overwatch.plex.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.home.circle
import com.garulf.overwatch.home.fill
import com.garulf.overwatch.home.stroke

private const val LINE = 2f

private fun icon(build: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .apply(build)
        .build()

private fun ImageVector.Builder.line(pathData: String) = stroke(pathData, Color.White, width = LINE)

private fun ImageVector.Builder.solid(pathData: String) = fill(pathData, Color.White)

internal object PlayerIcons {
    val Play = icon { solid("M8 5.5v13l10.5-6.5z") }

    val Pause = icon { solid("M7 5h3.5v14H7zM13.5 5H17v14h-3.5z") }

    val Restart = icon {
        line("M4.5 12a7.5 7.5 0 1 0 2.2-5.3")
        line("M6.7 2.7v4h4")
    }

    val NextEpisode = icon { solid("M6 5.5v13l9-6.5zM16 5.5h2.5v13H16z") }

    val Skip = icon { solid("M4 6v12l7.5-6zM12 6v12l7.5-6z") }

    val Back = icon { line("M19 12H5M11 6l-6 6 6 6") }

    val OpenExternal = icon {
        line("M13.5 4.5h6v6M19.5 4.5L11 13")
        line("M17 13.5v6H4.5V7h6")
    }

    val Audio = icon {
        solid("M4 9h3.5L12 5v14l-4.5-4H4z")
        line("M15.5 9a4 4 0 0 1 0 6M18 6.5a7.5 7.5 0 0 1 0 11")
    }

    val Subtitles = icon {
        line("M3.5 5.5h17v13h-17z")
        line("M7 12.5h4M13 12.5h4M7 15.5h7M16.5 15.5h0.5")
    }

    val Quality = icon {
        line("M4 7h9M17 7h3M4 17h3M11 17h9")
        line(circle(15f, 7f, 2f))
        line(circle(9f, 17f, 2f))
    }

    val Version = icon {
        line("M3.5 8h12.5v12.5H3.5z")
        line("M7.5 8V4h13v12.5H16")
    }

    val Chapters = icon {
        solid(circle(5f, 7f, 1.25f))
        solid(circle(5f, 12f, 1.25f))
        solid(circle(5f, 17f, 1.25f))
        line("M9 7h11M9 12h11M9 17h11")
    }

    val Speed = icon {
        line("M4 17a8 8 0 1 1 16 0")
        line("M12 15l4-5")
        solid(circle(12f, 15f, 1.5f))
    }

    val Bedtime = icon {
        line("M20.5 14A9 9 0 0 1 10 3.5 9 9 0 1 0 20.5 14Z")
    }
}

internal val PlayerMenu.icon: ImageVector
    get() = when (this) {
        PlayerMenu.AUDIO -> PlayerIcons.Audio
        PlayerMenu.SUBTITLES -> PlayerIcons.Subtitles
        PlayerMenu.QUALITY -> PlayerIcons.Quality
        PlayerMenu.VERSION -> PlayerIcons.Version
        PlayerMenu.CHAPTERS -> PlayerIcons.Chapters
        PlayerMenu.SPEED -> PlayerIcons.Speed
        PlayerMenu.BEDTIME -> PlayerIcons.Bedtime
    }
