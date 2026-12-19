package com.garulf.overwatch.activity

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ui.AvatarTile
import com.garulf.overwatch.settings.ui.ConfirmDialog
import com.garulf.overwatch.settings.ui.SettingsOverlay
import com.garulf.overwatch.settings.ui.ToggleRow
import com.garulf.overwatch.steam.SteamStatus
import com.garulf.overwatch.ui.TabPill
import com.garulf.overwatch.ui.footer.DefaultFooterHints
import com.garulf.overwatch.ui.footer.FOOTER_HEIGHT
import com.garulf.overwatch.ui.footer.FooterLevel
import com.garulf.overwatch.ui.footer.FooterScreenHints
import com.garulf.overwatch.ui.footer.MENU_TOP_INSET
import com.garulf.overwatch.ui.formatStatDate
import com.garulf.overwatch.ui.modal.MenuScrim
import com.garulf.overwatch.ui.modal.menuFade
import com.garulf.overwatch.ui.modal.rememberMenuFade
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.sound.ModalSound
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

private const val ROW_LIMIT = 4
private val shortDate = DateTimeFormatter.ofPattern("MMM d", Locale.US)

@Composable
internal fun ActivityDashboard(profile: Profile, actions: ActivityActions, close: () -> Unit) {
    var period by remember { mutableStateOf(Period.WEEK) }
    var failed by remember { mutableStateOf(false) }
    val dashboard by produceState<Dashboard?>(null, actions) {
        try {
            actions.dashboard().collect { value = it }
        } catch (_: IOException) {
            failed = true
        }
    }
    SettingsOverlay(close) {
        ModalSound()
        FooterScreenHints(DefaultFooterHints, FooterLevel.Modal)
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { first.requestFocusIfAttached() }
        Box(
            Modifier.fillMaxSize().background(MenuScrim).padding(top = MENU_TOP_INSET, bottom = FOOTER_HEIGHT),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.menuFade(rememberMenuFade()).width(744.dp)
                    .background(OverwatchColors.Deep).verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AvatarTile(profile, 32.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Heading("My activity")
                        Caption(profile.name)
                    }
                    Period.entries.forEach { option ->
                        TabPill(
                            option.label, period == option,
                            modifier = if (option == Period.WEEK) Modifier.focusRequester(first) else Modifier,
                            onClick = { period = option },
                        )
                    }
                }
                when {
                    failed -> Caption("Couldn't load activity on this TV. Close this panel and try again.")
                    dashboard == null -> Caption("Loading activity…")
                    else -> ActivityDetails(dashboard!!, period, actions.setEnabled)
                }
            }
        }
    }
}

@Composable
private fun ActivityDetails(data: Dashboard, period: Period, setEnabled: (Boolean) -> Unit) {
    val now by produceState(Instant.now()) {
        while (true) {
            delay(60_000L)
            value = Instant.now()
        }
    }
    val zone = ZoneId.systemDefault()
    val summary = remember(data, period, now, zone) { data.summarize(period, now, zone) }
    val local = data.local
    WatchCard(summary.dailyWatchMs, local != null, now, zone)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Ranking("Steam games played", data.games?.let { summary.games.size }, "Last played across devices · Saved Steam library") {
            if (summary.games.isEmpty()) Caption(steamHint(data))
            summary.games.take(ROW_LIMIT).forEach { game ->
                RankRow(game.name, formatStatDate(game.lastPlayedAt, now, zone))
            }
        }
        Ranking("Most-used apps", null, "Visible apps by launches from Overwatch on this TV") {
            when {
                local == null -> Caption("Turn on daily totals to count app launches.")
                data.apps == null -> Caption("Waiting for the list of installed apps.")
                summary.apps.isEmpty() -> Caption("No app launches recorded in this period.")
                else -> summary.apps.take(ROW_LIMIT).forEach { app ->
                    RankRow(app.name, if (app.launches == 1) "1 launch" else "${app.launches} launches")
                }
            }
        }
    }
    var confirming by remember { mutableStateOf(false) }
    val since = local?.let { Instant.ofEpochMilli(it.enabledAt).atZone(zone).toLocalDate().format(shortDate) }
    ToggleRow(
        title = "Save daily totals on this TV",
        subtitle = if (since == null) {
            "Save up to 30 days of watch time and app launches for this profile only. Totals stay on this TV."
        } else {
            "On since $since. This TV keeps up to 30 days for this profile. Turn off to erase saved totals."
        },
        on = local != null,
    ) { enabled ->
        if (enabled) setEnabled(true) else confirming = true
    }
    if (confirming) {
        ConfirmDialog(
            title = "Turn off daily totals?",
            prompt = "Erase this profile’s watch time and app counts on this TV. Steam and the Recent shelf stay unchanged.",
            confirmLabel = "Turn off and erase",
            onConfirm = {
                confirming = false
                setEnabled(false)
            },
            onCancel = { confirming = false },
        )
    }
}

private fun steamHint(data: Dashboard) = when (data.steamStatus) {
    SteamStatus.NotSetUp -> "Link Steam in Settings > Integrations to see games played."
    SteamStatus.Private -> "Steam game details are private."
    SteamStatus.KeyRejected -> "Check the Steam key in Settings > Integrations."
    else -> if (data.games == null) {
        "Steam play history isn't available yet."
    } else {
        "No visible games with a Steam last-played date in this period."
    }
}

@Composable
private fun WatchCard(days: List<Long>, enabled: Boolean, now: Instant, zone: ZoneId) {
    val total = days.sum()
    val accent = LocalAccent.current
    Row(
        Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.22f), OverwatchColors.Band)))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Caption("Watch time · Built-in Plex player on this TV")
            Text(
                if (enabled) watchDuration(total) else "Off",
                fontSize = 26.sp, fontWeight = FontWeight.Bold, color = OverwatchColors.Text,
            )
        }
        Column(Modifier.weight(1f)) {
            when {
                !enabled -> Caption("Turn on daily totals to measure time while video plays. External players are excluded.")
                total == 0L -> Caption("No watch time recorded. Play a movie or episode in the built-in Plex player.")
                days.size == 1 -> Caption("Only playing time counts. Pauses, buffering and skipped video add no time.")
                else -> {
                    val peak = days.max()
                    Row(
                        Modifier.fillMaxWidth().height(38.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom,
                    ) {
                        days.forEach { ms ->
                            Box(Modifier.weight(1f).fillMaxHeight().background(OverwatchColors.Card)) {
                                Box(
                                    Modifier.align(Alignment.BottomStart).fillMaxWidth()
                                        .fillMaxHeight(ms.toFloat() / peak).background(accent),
                                )
                            }
                        }
                    }
                    val start = now.atZone(zone).toLocalDate().minusDays(days.size - 1L)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Caption(start.format(shortDate))
                        Caption("Daily high  ${watchDuration(peak)}")
                        Caption("Today")
                    }
                }
            }
        }
    }
}

internal fun watchDuration(ms: Long): String = when {
    ms >= 3_600_000 -> "${ms / 3_600_000}h ${ms / 60_000 % 60}m"
    ms >= 60_000 -> "${ms / 60_000}m"
    ms >= 1_000 -> "${ms / 1_000}s"
    ms > 0 -> "<1s"
    else -> "0m"
}

@Composable
private fun RowScope.Ranking(title: String, count: Int?, source: String, content: @Composable () -> Unit) {
    Column(Modifier.weight(1f).background(OverwatchColors.Band).padding(12.dp)) {
        Heading(if (count == null) title else "$title  ·  $count")
        Caption(source)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun RankRow(title: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(top = 2.dp).background(OverwatchColors.Slate).padding(horizontal = 8.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, Modifier.weight(1f), color = OverwatchColors.Text, fontSize = 12.sp, overflow = TextOverflow.Ellipsis, maxLines = 1)
        Caption(value)
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, color = OverwatchColors.Text, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun Caption(text: String) {
    Text(text, color = OverwatchColors.MenuIdle, fontSize = 11.sp, lineHeight = 15.sp)
}
