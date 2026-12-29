package com.garulf.overwatch.ui.modal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.consumeLeft
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.FooterLevel
import com.garulf.overwatch.ui.footer.FooterScreenHints
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.launcherScreenSize
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.sound.ModalSound

data class ModalRow<T>(
    val value: T,
    val label: String,
    val tag: String? = null,
    val checked: Boolean = false,
    val current: Boolean = false,
    val style: MenuActionStyle = MenuActionStyle.DEFAULT,
)

const val CHOICE_MODAL_TAG = "choice-modal"

private val confirmKeys = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.ButtonA)
private const val CANCEL_LABEL = "Cancel"
private const val TITLE_MAX_LINES = 2
private val SubmenuOverlap = 63.dp
private val SubmenuGap = 8.dp
private val ChoiceFooterHints = listOf(FooterHint.back(CANCEL_LABEL))

private sealed interface Choice<out T> {
    data class Value<T>(val value: T) : Choice<T>
    data object Dismiss : Choice<Nothing>
}

@Composable
fun <T> ChoiceModal(
    title: String,
    groups: List<List<ModalRow<T>>>,
    onChoose: (T) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    submenus: Map<T, List<ModalRow<T>>> = emptyMap(),
) {
    var expanded by remember { mutableStateOf<Choice.Value<T>?>(null) }
    val parent = expanded?.let { open -> groups.flatten().find { it.value == open.value } }
        ?.takeIf { !submenus[it.value].isNullOrEmpty() }
    val closeSubmenu: (() -> Unit)? = parent?.let { { expanded = null } }
    var settled by remember { mutableStateOf(false) }
    val settle: (Choice<T>) -> Unit = { choice ->
        if (!settled) {
            settled = true
            when (choice) {
                is Choice.Value -> onChoose(choice.value)
                Choice.Dismiss -> onDismiss()
            }
        }
    }
    BackHandler { closeSubmenu?.invoke() ?: settle(Choice.Dismiss) }
    ModalSound()
    RegisterModal()
    FooterScreenHints(ChoiceFooterHints, FooterLevel.Modal)

    val fade = rememberMenuFade()
    Box(
        modifier
            .fillMaxSize()
            .background(MenuScrim)
            .onPreviewKeyEvent {
                it.key == Key.Menu || it.key == Key.Search ||
                    (it.key in confirmKeys && it.nativeKeyEvent.repeatCount > 0) || consumeLeft(it, closeSubmenu)
            }
            .focusProperties { canFocus = false }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .menuPosition()
                .menuFade(fade)
                .menuWidth()
                .testTag(CHOICE_MODAL_TAG)
                .focusProperties { onExit = { if (!settled) cancelFocusChange() } }
                .focusGroup(),
        ) {
            MenuTitle(parent?.label ?: title, Modifier.noIntrinsicWidth().fillMaxWidth(), maxLines = TITLE_MAX_LINES)
            Row(
                horizontalArrangement = Arrangement.spacedBy(if (interfaceStyle() == InterfaceStyle.NEXT) SubmenuGap else -SubmenuOverlap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val width = if (parent == null) {
                    MENU_MAX_WIDTH_FRACTION
                } else {
                    (MENU_MAX_WIDTH_FRACTION + SubmenuOverlap / launcherScreenSize().width) / 2
                }
                ChoiceList(groups, width, showCancel = true, expanded = parent) { choice ->
                    if (choice is Choice.Value && !submenus[choice.value].isNullOrEmpty()) {
                        expanded = choice
                    } else settle(choice)
                }
                if (parent != null) {
                    ChoiceList(listOf(submenus.getValue(parent.value)), width, showCancel = false, onSelect = settle)
                }
            }
        }
    }
}

@Composable
private fun <T> ChoiceList(
    groups: List<List<ModalRow<T>>>,
    widthFraction: Float,
    showCancel: Boolean,
    expanded: ModalRow<T>? = null,
    onSelect: (Choice<T>) -> Unit,
) {
    val shown = groups.filter { it.isNotEmpty() }.map { group -> group.map { Choice.Value(it.value) to it } }
    val cancelGroup = listOf<Pair<Choice<T>, ModalRow<T>?>>(Choice.Dismiss to null)
    val all: List<List<Pair<Choice<T>, ModalRow<T>?>>> = if (showCancel) shown + listOf(cancelGroup) else shown
    val rows = all.flatten()
    val reserveCheckColumn = rows.any { it.second?.checked == true }
    val choices = rows.map { it.first }
    val requesters = remember { mutableMapOf<Choice<T>, FocusRequester>() }
    var focusedChoice by remember { mutableStateOf<Choice<T>?>(null) }
    var opener by remember { mutableStateOf<Choice<T>?>(null) }
    val active = expanded == null
    LaunchedEffect(choices, expanded) {
        if (expanded != null) {
            opener = Choice.Value(expanded.value)
            return@LaunchedEffect
        }
        val initial = opener?.takeIf { it in choices }
            ?: focusedChoice?.takeIf { it in choices }
            ?: rows.firstOrNull { it.second?.let { row -> row.checked || row.current } == true }?.first
            ?: choices.first()
        opener = null
        repeat(3) {
            withFrameNanos {}
            if (requesters[initial]?.requestFocusIfAttached() == true) return@LaunchedEffect
        }
    }

    val shade = if (active) Modifier else Modifier.clearAndSetSemantics {}.drawWithContent {
        drawContent()
        drawRect(Color.Black.copy(alpha = 0.4f))
    }
    Column(
        Modifier.menuWidth(widthFraction).menuShadow().then(shade)
            .menuRowsMaxHeight().verticalScroll(rememberScrollState()),
    ) {
        all.forEachIndexed { groupIndex, group ->
            if (groupIndex > 0) MenuGroupGap()
            group.forEach { (choice, row) ->
                key(choice) {
                    MenuRow(
                        label = row?.label ?: CANCEL_LABEL,
                        tag = row?.tag,
                        style = row?.style ?: MenuActionStyle.DEFAULT,
                        enabled = active,
                        current = row?.current == true || (!active && row == expanded),
                        check = when {
                            !reserveCheckColumn || row == null -> MenuCheck.NONE
                            row.checked -> MenuCheck.CHECKED
                            else -> MenuCheck.UNCHECKED
                        },
                        onClick = {
                            focusedChoice = choice
                            onSelect(choice)
                        },
                        onFocused = { focusedChoice = choice },
                        modifier = Modifier.focusRequester(requesters.getOrPut(choice) { FocusRequester() }),
                    )
                }
            }
        }
    }
}
