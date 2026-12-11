package com.garulf.overwatch.quick

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.focusFlash
import com.garulf.overwatch.ui.theme.OverwatchColors

internal val QuickInset = 12.dp
private val RowPadding = 7.5.dp
private val Separator = 0.75.dp
private val SeparatorColor = Color.White.copy(alpha = 0.1f)
private val RowFlash = Color.White.copy(alpha = 0.25f)
private val RowSettle = Color.White.copy(alpha = 0.15f)
private val HeaderColor = Color.White.copy(alpha = 0.7f)
internal val QuickRowText = 12.sp

@Composable
internal fun QuickSection(header: String?, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
        if (header != null) {
            Text(
                header.uppercase(),
                color = HeaderColor,
                fontSize = 12.sp,
                lineHeight = 16.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.375.sp,
                modifier = Modifier.padding(start = QuickInset, end = QuickInset, bottom = 6.dp),
            )
        }
        content()
    }
}

@Composable
internal fun QuickRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    QuickRowFrame(
        separator = !focused,
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .focusFlash(focused, RowFlash, RowSettle)
            .clickable(interactionSource = null, indication = null, onClick = onClick),
    ) {
        Text(label, color = if (focused) Color.White else OverwatchColors.MenuLabel, fontSize = QuickRowText, lineHeight = 15.sp)
        trailing()
    }
}

@Composable
internal fun QuickRowFrame(
    modifier: Modifier = Modifier,
    separator: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (separator) Modifier.separatorBelow() else Modifier)
            .padding(horizontal = QuickInset, vertical = RowPadding),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

private fun Modifier.separatorBelow(): Modifier = drawBehind {
    val inset = QuickInset.toPx()
    val line = Separator.toPx()
    drawRect(SeparatorColor, topLeft = Offset(inset, size.height - line), size = Size(size.width - 2 * inset, line))
}
