package com.garulf.overwatch.power

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.tv.material3.Text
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
fun PowerMenu(controller: PowerController, onClose: () -> Unit) {
    val firstButton = remember { FocusRequester() }
    var setupNeeded by remember { mutableStateOf(false) }
    val listFade = rememberMenuFade()
    LaunchedEffect(Unit) { firstButton.requestFocusIfAttached() }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "Power",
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
                    .widthIn(min = MenuMinWidth)
                    .width(IntrinsicSize.Max)
                    .menuShadow(),
                verticalArrangement = Arrangement.spacedBy(RowGap),
            ) {
                MenuRow(
                    "Sleep",
                    onClick = {
                        when (controller.sleep()) {
                            SleepResult.Locked -> onClose()
                            SleepResult.NeedsSetup -> setupNeeded = true
                        }
                    },
                    modifier = Modifier.focusRequester(firstButton),
                )
                MenuRow("Cancel", onClose)
            }
        }
    }
}
