package com.garulf.overwatch.ui.split

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.garulf.overwatch.ui.LocalProfilePickerOpen
import com.garulf.overwatch.ui.focusOutline
import com.garulf.overwatch.ui.modal.ChoiceModal
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlin.math.cos
import kotlin.math.sin

enum class SplitModal { CHOICES, ACTIONS }

const val SPLIT_GEAR_TAG = "split-gear"

private const val GEAR_TEETH = 8

@Stable
class SplitModalState {
    var open by mutableStateOf<SplitModal?>(null)
        private set
    var openings by mutableIntStateOf(0)
        private set
    val chevronFocus = FocusRequester()
    val mainFocus = FocusRequester()
    val gearFocus = FocusRequester()

    fun open(modal: SplitModal) {
        open = modal
        openings++
    }

    fun reset() {
        open = null
    }

    fun close() {
        val opener = when (open) {
            SplitModal.CHOICES -> chevronFocus
            SplitModal.ACTIONS -> gearFocus
            null -> return
        }
        open = null
        if (!opener.requestFocusIfAttached() && opener === chevronFocus) mainFocus.requestFocusIfAttached()
    }
}

@Composable
fun rememberSplitModalState(): SplitModalState = remember { SplitModalState() }

@Composable
fun GearButton(modals: SplitModalState, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .width(SPLIT_BUTTON_HEIGHT)
            .fillMaxHeight()
            .zIndex(if (focused) 1f else 0f)
            .focusRequester(modals.gearFocus)
            .onFocusChanged { focused = it.isFocused }
            .focusOutline(focused)
            .background(OverwatchColors.Segment, RoundedCornerShape(2.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { modals.open(SplitModal.ACTIONS) }
            .semantics { contentDescription = "Options" }
            .testTag(SPLIT_GEAR_TAG),
        contentAlignment = Alignment.Center,
    ) {
        GearGlyph(Modifier.size(18.dp))
    }
}

@Composable
private fun GearGlyph(modifier: Modifier) {
    Canvas(modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val stroke = size.width / 9f
        val body = size.width * 0.31f
        drawCircle(Color.White, radius = body, center = center, style = Stroke(stroke))
        repeat(GEAR_TEETH) { tooth ->
            val angle = Math.PI * 2 * tooth / GEAR_TEETH
            val dir = Offset(cos(angle).toFloat(), sin(angle).toFloat())
            drawLine(Color.White, center + dir * (body + stroke / 2f), center + dir * (size.width / 2f - stroke / 2f), stroke * 1.2f, StrokeCap.Butt)
        }
    }
}

@Composable
fun <P, A> RowScope.SplitGear(ui: SplitButtonUi<P, A>, modals: SplitModalState) {
    if (ui.actionGroups().isEmpty()) return
    Spacer(Modifier.weight(1f))
    GearButton(modals, Modifier.height(SPLIT_BUTTON_HEIGHT))
}

@Composable
fun <P, A> SplitModalLayer(
    ui: SplitButtonUi<P, A>?,
    choicesTitle: String,
    itemTitle: String?,
    modals: SplitModalState,
    onPick: (P) -> Unit,
    onAction: (A) -> Unit,
) {
    if (ui == null || itemTitle == null) return
    Box(Modifier.zIndex(3f)) { SplitModals(ui, choicesTitle, itemTitle, modals, onPick, onAction) }
}

@Composable
fun <P, A> SplitModals(
    ui: SplitButtonUi<P, A>,
    choicesTitle: String,
    itemTitle: String,
    modals: SplitModalState,
    onPick: (P) -> Unit,
    onAction: (A) -> Unit,
) {
    val pickerOpen = LocalProfilePickerOpen.current
    DisposableEffect(modals) { onDispose(modals::reset) }
    LaunchedEffect(pickerOpen) { if (pickerOpen) modals.reset() }
    val choicesGone = modals.open == SplitModal.CHOICES && !ui.hasChoices()
    LaunchedEffect(choicesGone) { if (choicesGone) modals.close() }
    if (pickerOpen || choicesGone) return
    key(modals.openings) { ModalFor(ui, choicesTitle, itemTitle, modals, onPick, onAction) }
}

@Composable
private fun <P, A> ModalFor(
    ui: SplitButtonUi<P, A>,
    choicesTitle: String,
    itemTitle: String,
    modals: SplitModalState,
    onPick: (P) -> Unit,
    onAction: (A) -> Unit,
) {
    when (modals.open) {
        SplitModal.CHOICES -> ChoiceModal(
            title = choicesTitle,
            groups = listOf(ui.pickRows()),
            onChoose = { modals.close(); onPick(it) },
            onDismiss = modals::close,
        )
        SplitModal.ACTIONS -> ChoiceModal(
            title = itemTitle,
            groups = ui.actionGroups(),
            onChoose = { modals.close(); onAction(it) },
            onDismiss = modals::close,
        )
        null -> Unit
    }
}
