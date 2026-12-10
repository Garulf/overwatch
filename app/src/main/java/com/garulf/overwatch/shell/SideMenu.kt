package com.garulf.overwatch.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors

val SIDE_MENU_WIDTH = 178.dp

@Composable
fun SideMenu(
    current: MenuItem,
    onChoose: (MenuItem) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val initialFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { initialFocus.requestFocusIfAttached() }

    Column(
        modifier = modifier
            .width(SIDE_MENU_WIDTH)
            .fillMaxHeight()
            .background(OverwatchColors.Rail)
            .onPreviewKeyEvent { event ->
                val isRight = event.key == Key.DirectionRight
                if (isRight && event.type == KeyEventType.KeyDown) onClose()
                isRight
            },
    ) {
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.Center,
        ) {
            MenuItem.entries.forEach { item ->
                MenuRow(
                    item = item,
                    selected = item == current,
                    onClick = { onChoose(item) },
                    modifier = Modifier
                        .then(if (item == current) Modifier.focusRequester(initialFocus) else Modifier)
                        .then(if (item == MenuItem.entries.first()) Modifier.focusProperties { up = FocusRequester.Cancel } else Modifier)
                        .then(if (item == MenuItem.entries.last()) Modifier.focusProperties { down = FocusRequester.Cancel } else Modifier),
                )
            }
        }
        MenuHints()
    }
}

@Composable
private fun MenuRow(item: MenuItem, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val highlighted = focused
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .background(if (highlighted) OverwatchColors.Card else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (highlighted) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .padding(vertical = 8.dp)
                    .width(3.dp)
                    .background(LocalAccent.current, RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp)),
            )
        }
        Text(
            text = item.label,
            color = if (highlighted || selected) OverwatchColors.Text else OverwatchColors.Soft,
            fontSize = 14.sp,
            modifier = Modifier.padding(start = 18.dp),
        )
    }
}

@Composable
private fun MenuHints() {
    Row(
        modifier = Modifier.fillMaxWidth().height(28.dp).background(Color.Black).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Hint(glyph = "OK", label = "SELECT")
        Hint(glyph = "BACK", label = null)
    }
}

@Composable
private fun Hint(glyph: String, label: String?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .height(12.dp)
                .widthIn(min = 12.dp)
                .background(OverwatchColors.Soft, RoundedCornerShape(6.dp))
                .padding(horizontal = 3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = glyph, color = Color.Black, fontSize = 8.sp, fontWeight = FontWeight.Bold)
        }
        if (label != null) Text(text = label, color = OverwatchColors.Text, fontSize = 8.sp, fontWeight = FontWeight.Bold)
    }
}
