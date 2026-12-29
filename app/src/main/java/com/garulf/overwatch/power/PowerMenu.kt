package com.garulf.overwatch.power

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.ui.NextCentredPanel
import com.garulf.overwatch.next.ui.NextTile
import com.garulf.overwatch.next.ui.NextTiles
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.modal.MenuActionStyle
import com.garulf.overwatch.ui.modal.MenuMinWidth
import com.garulf.overwatch.ui.modal.MenuRow
import com.garulf.overwatch.ui.modal.menuFade
import com.garulf.overwatch.ui.modal.menuShadow
import com.garulf.overwatch.ui.modal.rememberMenuFade
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors

const val SLEEP_SETUP_MESSAGE = "Sleep needs a one-time setup over ADB."

private val RowGap = 1.5.dp

@Composable
internal fun PowerMenu(timer: SleepTimer, profile: ProfileId, onClose: () -> Unit) {
    val firstButton = remember { FocusRequester() }
    val bedtimeButton = remember { FocusRequester() }
    var bedtime by remember { mutableStateOf(false) }
    var restoreBedtime by remember { mutableStateOf(false) }
    var setupNeeded by remember { mutableStateOf(false) }
    val countdown by timer.countdown.collectAsStateWithLifecycle()
    val listFade = rememberMenuFade()
    BackHandler(bedtime) { bedtime = false }
    LaunchedEffect(bedtime) {
        if (!bedtime) {
            val target = if (restoreBedtime) bedtimeButton else firstButton
            target.requestFocusIfAttached()
        }
    }
    val timeLeft = countdown?.takeIf { it.profile == profile }?.let { "${it.minutesLeft} min left" }

    fun sleep() {
        when (timer.sleepNow()) {
            SleepResult.Locked -> onClose()
            SleepResult.NeedsSetup -> setupNeeded = true
        }
    }

    fun openBedtime() {
        setupNeeded = false
        restoreBedtime = true
        bedtime = true
    }

    if (interfaceStyle() == InterfaceStyle.NEXT) {
        NextCentredPanel(if (bedtime) "Bedtime" else "Power", note = SLEEP_SETUP_MESSAGE.takeIf { setupNeeded }) {
            if (bedtime) {
                Column(Modifier.verticalScroll(rememberScrollState())) { BedtimeOptions(timer, profile, close = { bedtime = false }) }
            } else {
                NextTiles {
                    NextTile(NextGlyph.POWER, "Sleep", ::sleep, Modifier.focusRequester(firstButton))
                    NextTile(NextGlyph.TIMER, timeLeft ?: "Bedtime", ::openBedtime, Modifier.focusRequester(bedtimeButton))
                }
            }
        }
        return
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (bedtime) "Bedtime" else "Power",
                color = OverwatchColors.MenuLabel,
                fontSize = 13.5.sp,
                lineHeight = 16.5.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 7.5.dp, start = 15.dp, end = 15.dp),
            )
            if (setupNeeded) {
                Text(
                    SLEEP_SETUP_MESSAGE,
                    color = OverwatchColors.Muted,
                    fontSize = 10.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Spacer(Modifier.height(7.5.dp))
            Column(
                modifier = Modifier
                    .menuFade(listFade)
                    .padding(top = 11.25.dp, bottom = 30.dp)
                    .width(if (bedtime) 254.dp else MenuMinWidth)
                    .menuShadow()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(RowGap),
            ) {
                if (bedtime) {
                    BedtimeOptions(timer, profile, close = { bedtime = false })
                } else {
                    MenuRow(
                        "Sleep",
                        onClick = ::sleep,
                        modifier = Modifier.focusRequester(firstButton),
                    )
                    MenuRow(
                        "Bedtime",
                        tag = timeLeft ?: "Sleep timer",
                        style = MenuActionStyle.SUBMENU,
                        modifier = Modifier.focusRequester(bedtimeButton),
                        onClick = ::openBedtime,
                    )
                    MenuRow("Cancel", onClose)
                }
            }
        }
    }
}

@Composable
internal fun BedtimeOptions(timer: SleepTimer, profile: ProfileId, close: () -> Unit, requestFocus: Boolean = true) {
    val countdown by timer.countdown.collectAsStateWithLifecycle()
    val minutes = countdown?.takeIf { it.profile == profile }?.minutesLeft
    var unavailable by remember(timer, profile, minutes != null) { mutableStateOf(timer.unavailableReason(profile)) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(minutes != null, unavailable, requestFocus) {
        if (requestFocus) focus.requestFocusIfAttached()
    }

    fun finish(success: Boolean) {
        if (success) close() else unavailable = timer.unavailableReason(profile)
    }

    Text(
        unavailable ?: if (minutes == null) "Sleep timer" else "Sleep timer · $minutes min left",
        color = if (interfaceStyle() == InterfaceStyle.NEXT) LocalNextTokens.current.dim else OverwatchColors.MenuLabel,
        fontSize = 12.sp,
        modifier = Modifier.padding(horizontal = if (interfaceStyle() == InterfaceStyle.NEXT) 14.dp else 0.dp, vertical = 8.dp),
    )
    if (minutes != null) {
        if (unavailable == null) {
            MenuRow(
                "Extend by $EXTEND_MINUTES minutes",
                onClick = { finish(timer.extend(profile)) },
                modifier = Modifier.focusRequester(focus),
            )
        }
        MenuRow(
            "Cancel timer",
            onClick = {
                timer.cancel(profile)
                close()
            },
            modifier = if (unavailable != null) Modifier.focusRequester(focus) else Modifier,
        )
    } else if (unavailable == null) {
        listOf(15, 30, 45, 60, 90).forEachIndexed { index, preset ->
            MenuRow(
                "Sleep in $preset minutes",
                onClick = { finish(timer.start(profile, preset)) },
                modifier = if (index == 0) Modifier.focusRequester(focus) else Modifier,
            )
        }
    }
    MenuRow(
        "Back", close,
        modifier = if (unavailable != null && minutes == null) Modifier.focusRequester(focus) else Modifier,
    )
}
