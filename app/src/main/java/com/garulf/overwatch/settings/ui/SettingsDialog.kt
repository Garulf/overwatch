package com.garulf.overwatch.settings.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import com.garulf.overwatch.next.settings.NextDialogButton
import com.garulf.overwatch.next.settings.NextDialogText
import com.garulf.overwatch.next.settings.NextDialogTitle
import com.garulf.overwatch.next.settings.nextDialogSurface
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.LauncherDialog
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.modal.MenuScrim
import com.garulf.overwatch.ui.modal.menuFade
import com.garulf.overwatch.ui.modal.rememberMenuFade
import com.garulf.overwatch.ui.footer.DialogFooter
import com.garulf.overwatch.ui.footer.FOOTER_HEIGHT
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.FooterLevel
import com.garulf.overwatch.ui.footer.FooterScreenHints
import com.garulf.overwatch.ui.footer.MENU_TOP_INSET
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.sound.ModalSound
import com.garulf.overwatch.ui.sound.uiSoundKeys
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.modal.RegisterModal
import kotlinx.coroutines.launch

const val SETTINGS_DIALOG_TAG = "settings-dialog"

private val DialogWidth = 495.dp
private val DialogBorder = 1.5.dp
private val DialogVerticalPadding = 21.2.dp
private val DialogSidePadding = 26.9.dp
private val TitleGap = 7.5.dp
private val ParagraphGap = 7.5.dp
private val FooterGap = 12.dp
private val ButtonGap = 21.dp
private val ButtonHeight = 30.dp
private val ButtonShape = RoundedCornerShape(1.5.dp)
private val ButtonFill = Color.White.copy(alpha = 0.15f)
private val DestructiveFill = Color(0xFFDE3618)

enum class DialogRole { PRIMARY, SECONDARY, DESTRUCTIVE }

@Composable
internal fun SettingsOverlay(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    RegisterModal()
    LauncherDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, scrimAlpha = 0f)) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().uiSoundKeys(), propagateMinConstraints = true) { content() }
            DialogFooter(Modifier.align(Alignment.BottomCenter))
        }
    }
}

private val DialogFooterHints = listOf(FooterHint.back("Cancel"))

@Composable
internal fun SettingsDialogFrame(
    title: String,
    onDismiss: () -> Unit,
    footerHints: List<FooterHint> = DialogFooterHints,
    body: @Composable ColumnScope.() -> Unit,
) {
    SettingsOverlay(onDismiss) {
        ModalSound()
        FooterScreenHints(footerHints, FooterLevel.Modal)
        val fade = rememberMenuFade()
        Box(
            Modifier.fillMaxSize().background(MenuScrim).padding(top = MENU_TOP_INSET, bottom = FOOTER_HEIGHT),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .menuFade(fade)
                    .width(DialogWidth)
                    .wrapContentHeight()
                    .dialogSurface()
                    .padding(horizontal = DialogSidePadding, vertical = DialogVerticalPadding)
                    .testTag(SETTINGS_DIALOG_TAG),
            ) {
                DialogTitle(title)
                Spacer(Modifier.height(TitleGap))
                body()
            }
        }
    }
}

@Composable
private fun Modifier.dialogSurface(): Modifier =
    if (interfaceStyle() == InterfaceStyle.NEXT) nextDialogSurface()
    else background(OverwatchColors.Deep).border(DialogBorder, OverwatchColors.MenuRaised)

@Composable
private fun DialogTitle(title: String) {
    if (interfaceStyle() == InterfaceStyle.NEXT) return NextDialogTitle(title)
    Text(title, color = OverwatchColors.Text, fontSize = 16.5.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
}

/** [buttons] gets the requester that takes focus on open; pass it to the Confirm button. */
@Composable
internal fun SettingsDialog(
    title: String,
    onDismiss: () -> Unit,
    buttons: @Composable RowScope.(first: FocusRequester) -> Unit,
    footerHints: List<FooterHint> = DialogFooterHints,
    body: @Composable ColumnScope.() -> Unit,
) {
    SettingsDialogFrame(title, onDismiss, footerHints) {
        val first = remember { FocusRequester() }
        val scroll = rememberScrollState()
        val scope = rememberCoroutineScope()
        LaunchedEffect(Unit) { first.requestFocusIfAttached() }
        Column(
            Modifier.weight(1f, fill = false).fillMaxWidth().scrollIndicator(scroll, endInset = (-9).dp).verticalScroll(scroll),
            content = body,
        )
        Row(
            Modifier.fillMaxWidth().padding(top = FooterGap).onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val direction = when {
                    event.key == Key.DirectionDown && scroll.canScrollForward -> 1
                    event.key == Key.DirectionUp && scroll.canScrollBackward -> -1
                    else -> return@onPreviewKeyEvent false
                }
                scope.launch { scroll.scrollBy(direction * scroll.viewportSize * 0.75f) }
                true
            },
            horizontalArrangement = Arrangement.spacedBy(ButtonGap),
        ) { buttons(first) }
    }
}

@Composable
internal fun DialogText(vararg lines: String, last: Boolean = false) {
    Column(Modifier.padding(bottom = if (last) 0.dp else ParagraphGap)) {
        if (interfaceStyle() == InterfaceStyle.NEXT) lines.forEach { NextDialogText(it) }
        else lines.forEach { Text(it, color = OverwatchColors.MenuLabel, fontSize = 12.sp, lineHeight = 15.sp) }
    }
}

@Composable
internal fun RowScope.DialogButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    role: DialogRole = DialogRole.SECONDARY,
) {
    var focused by remember { mutableStateOf(false) }
    val press = modifier
        .weight(1f)
        .onFocusChanged { focused = it.isFocused }
        .clickable(interactionSource = null, indication = null, onClick = onClick)
    if (interfaceStyle() == InterfaceStyle.NEXT) {
        return NextDialogButton(label, focused, destructive = role == DialogRole.DESTRUCTIVE, modifier = press)
    }
    val (fill, text) = when {
        !focused -> ButtonFill to OverwatchColors.MenuLabel
        role == DialogRole.PRIMARY -> OverwatchColors.Accent to Color.White
        role == DialogRole.DESTRUCTIVE -> DestructiveFill to Color.White
        else -> Color.White to OverwatchColors.MenuRaised
    }
    Box(
        press.height(ButtonHeight).background(fill, ButtonShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = text, fontSize = 12.sp, lineHeight = 15.sp, textAlign = TextAlign.Center, maxLines = 1)
    }
}

@Composable
internal fun RowScope.DialogButtonSpace() {
    Spacer(Modifier.weight(1f))
}
