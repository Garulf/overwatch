package com.garulf.overwatch.update.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.settings.ui.DialogButton
import com.garulf.overwatch.settings.ui.DialogButtonSpace
import com.garulf.overwatch.settings.ui.DialogText
import com.garulf.overwatch.settings.ui.SettingsDialog
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.update.Release
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CardMaxHeight = 100.dp
private val CardTopGap = 7.5.dp
private val CardBottomGap = 3.75.dp
private val CardSidePadding = 11.25.dp
private val CardVerticalPadding = 7.5.dp
private val FadeHeight = 11.25.dp
private val Fade = Brush.verticalGradient(listOf(Color.Transparent, OverwatchColors.Deep))
private val Bullet = Regex("""^(\s*)[-*+]\s+""")
private val Link = Regex("""\[([^\]]*)]\([^)]*\)""")

/** Steam's patch notes card under the Software Updates row, clipped at 100 dp with a bottom fade. */
@Composable
internal fun PatchNotesCard(release: Release, zone: ZoneId = ZoneId.systemDefault()) {
    Box(
        Modifier
            .padding(top = CardTopGap, bottom = CardBottomGap)
            .fillMaxWidth()
            .heightIn(max = CardMaxHeight)
            .clipToBounds()
            .background(OverwatchColors.MenuRaised),
    ) {
        Column(Modifier.padding(horizontal = CardSidePadding, vertical = CardVerticalPadding)) {
            Text(
                releaseDate(release.publishedAt, zone).uppercase(),
                color = OverwatchColors.MenuIcon,
                fontSize = 7.5.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.375.sp,
            )
            Text(release.title, color = OverwatchColors.MenuLabel, fontSize = 9.sp, lineHeight = 16.5.sp, fontWeight = FontWeight.Bold)
            Text(plainNotes(release.notes), color = OverwatchColors.MenuIcon, fontSize = 9.sp, lineHeight = 12.sp)
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(FadeHeight).background(Fade))
    }
}

@Composable
internal fun PatchNotesDialog(release: Release, onClose: () -> Unit) {
    SettingsDialog(
        title = release.title,
        onDismiss = onClose,
        buttons = { first ->
            DialogButton("Close", onClose, Modifier.focusRequester(first))
            DialogButtonSpace()
        },
    ) {
        DialogText(plainNotes(release.notes), last = true)
    }
}

internal fun releaseDate(at: Instant, zone: ZoneId): String =
    DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.getDefault()).format(at.atZone(zone))

/** GitHub release bodies are Markdown; the card shows them as plain lines. */
internal fun plainNotes(markdown: String): String =
    markdown.lines()
        .filter { it.isNotBlank() }
        .joinToString("\n") { line ->
            val text = line.trimEnd().replace(Link, "$1").replace("**", "")
            when {
                text.trimStart().startsWith("#") -> text.trimStart().trimStart('#').trim()
                Bullet.containsMatchIn(text) -> text.replace(Bullet, "$1• ")
                else -> text
            }
        }
