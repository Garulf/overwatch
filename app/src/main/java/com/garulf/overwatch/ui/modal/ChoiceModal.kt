package com.garulf.overwatch.ui.modal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.FooterLevel
import com.garulf.overwatch.ui.footer.FooterScreenHints
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.sound.ModalSound

data class ModalRow<T>(
    val value: T,
    val label: String,
    val tag: String? = null,
    val checked: Boolean = false,
    val current: Boolean = false,
)

const val CHOICE_MODAL_TAG = "choice-modal"

private const val CANCEL_LABEL = "Cancel"
private const val TITLE_MAX_LINES = 2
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
) {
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
    BackHandler { settle(Choice.Dismiss) }
    ModalSound()
    RegisterModal()
    FooterScreenHints(ChoiceFooterHints, FooterLevel.Modal)

    val shown = groups.filter { it.isNotEmpty() }.map { group -> group.map { Choice.Value(it.value) to it } }
    val cancelGroup = listOf<Pair<Choice<T>, ModalRow<T>?>>(Choice.Dismiss to null)
    val all: List<List<Pair<Choice<T>, ModalRow<T>?>>> = shown + listOf(cancelGroup)
    val rows = all.flatten()
    val reserveCheckColumn = rows.any { it.second?.checked == true }
    val initialIndex = rows.indexOfFirst { it.second?.let { row -> row.checked || row.current } == true }.coerceAtLeast(0)
    val choices = rows.map { it.first }
    val initialChoice = choices[initialIndex]
    val requesters = remember { mutableMapOf<Choice<T>, FocusRequester>() }
    val focusedChoice = remember { arrayOfNulls<Choice<T>>(1) }
    LaunchedEffect(choices) {
        if (focusedChoice[0] in choices) return@LaunchedEffect
        withFrameNanos {}
        requesters.getOrPut(initialChoice) { FocusRequester() }.requestFocusIfAttached()
    }

    val fade = rememberMenuFade()
    Box(
        modifier
            .fillMaxSize()
            .background(MenuScrim)
            .onPreviewKeyEvent { it.key == Key.Menu || it.key == Key.Search }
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
            MenuTitle(title, Modifier.noIntrinsicWidth().fillMaxWidth(), maxLines = TITLE_MAX_LINES)
            Column(Modifier.fillMaxWidth().menuShadow()) {
                all.forEachIndexed { groupIndex, group ->
                    if (groupIndex > 0) MenuGroupGap()
                    group.forEach { (choice, row) ->
                        key(choice) {
                            MenuRow(
                                label = row?.label ?: CANCEL_LABEL,
                                tag = row?.tag,
                                current = row?.current == true,
                                check = when {
                                    !reserveCheckColumn || row == null -> MenuCheck.NONE
                                    row.checked -> MenuCheck.CHECKED
                                    else -> MenuCheck.UNCHECKED
                                },
                                onClick = { settle(choice) },
                                onFocused = { focusedChoice[0] = choice },
                                modifier = Modifier.focusRequester(requesters.getOrPut(choice) { FocusRequester() }),
                            )
                        }
                    }
                }
            }
        }
    }
}
