package com.garulf.overwatch.settings.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.garulf.overwatch.ha.LocalHomeAssistant
import com.garulf.overwatch.ha.sceneChoices
import com.garulf.overwatch.remote.Binding
import com.garulf.overwatch.remote.ButtonGroup
import com.garulf.overwatch.remote.RemoteAction
import com.garulf.overwatch.remote.RemoteButton
import com.garulf.overwatch.remote.RemoteControls
import com.garulf.overwatch.remote.RemoteEditorState
import com.garulf.overwatch.remote.RemoteModel
import com.garulf.overwatch.remote.globalAction
import com.garulf.overwatch.ui.SettingsPaneFill
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.FooterLevel
import com.garulf.overwatch.ui.footer.FooterScreenHints
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.sound.ModalSound
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors

internal val LocalRemoteControls = staticCompositionLocalOf<RemoteControls?> { null }

@Composable
internal fun RemoteButtonsRow(connected: Boolean, canChooseScenes: Boolean = true, accessibility: (() -> Unit)? = null) {
    val controls = LocalRemoteControls.current ?: return
    val editor by controls.editor.collectAsStateWithLifecycle()
    if (editor.profile == null || (editor.owner && accessibility == null)) return
    val layout = editor.layout
    if (!editor.canEdit) {
        if (!layout.enabled) {
            SettingRow("Resume remote buttons", "Use the owner's bindings on this TV again.") {
                controls.setEnabled(editor, true)
            }
        }
        return
    }
    var open by remember(editor.profile) { mutableStateOf(false) }
    val row = remember { FocusRequester() }
    var refocus by remember { mutableStateOf(false) }
    LaunchedEffect(refocus) {
        if (refocus) {
            withFrameNanos {}
            row.requestFocusIfAttached()
            refocus = false
        }
    }
    SettingRow(
        "Remote buttons",
        if (editor.owner) "Set default actions for everyone." else "Change button actions for your profile.",
        value = when {
            !layout.enabled -> "Paused"
            layout.bindings.isEmpty() -> "Default"
            connected -> "TV-wide"
            else -> "Overwatch only"
        },
        modifier = Modifier.focusRequester(row),
    ) { open = true }
    if (open) {
        SettingsOverlay(onDismiss = {
            open = false
            refocus = true
        }) {
            RemoteEditor(controls, editor, connected, canChooseScenes, accessibility)
        }
    }
}

@Composable
private fun RemoteEditor(
    controls: RemoteControls,
    editor: RemoteEditorState,
    connected: Boolean,
    canChooseScenes: Boolean,
    accessibility: (() -> Unit)?,
) {
    val layout = editor.layout
    val session = LocalHomeAssistant.current?.session?.collectAsStateWithLifecycle()?.value
    val choices = sceneChoices(session.takeIf { canChooseScenes })
    val apps by controls.apps.collectAsStateWithLifecycle()
    val systemActions by controls.systemActions.collectAsStateWithLifecycle()
    val model = layout.model
    val bindings = layout.bindings.filter { it.model == model }
    val buttons = remember(model) { RemoteButton.entries.filter { it != RemoteButton.EXTRA && it.availableOn(model) } }
    var selected by remember(model) { mutableStateOf<RemoteButton?>(null) }
    val first = remember { FocusRequester() }
    val addButton = remember { FocusRequester() }
    var reset by remember { mutableStateOf(false) }
    val resetRow = remember { FocusRequester() }
    var returnTo by remember { mutableStateOf<FocusRequester?>(first) }
    LaunchedEffect(returnTo) {
        val target = returnTo ?: return@LaunchedEffect
        repeat(3) {
            withFrameNanos {}
            if (target.requestFocusIfAttached()) {
                returnTo = null
                return@LaunchedEffect
            }
        }
        first.requestFocusIfAttached()
        returnTo = null
    }
    ModalSound()
    FooterScreenHints(listOf(FooterHint.ok("Select"), FooterHint.back("Done")), FooterLevel.Modal)
    Row(Modifier.fillMaxSize().background(SettingsPaneFill).padding(bottom = 36.dp)) {
        Column(
            Modifier.weight(.38f).fillMaxHeight().background(OverwatchColors.Band)
                .padding(horizontal = 30.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                if (editor.owner) "Defaults for everyone" else "Personal bindings",
                color = OverwatchColors.Text, fontSize = 21.sp, fontWeight = FontWeight.Medium,
            )
            Text(model.label, color = OverwatchColors.MenuIdle, fontSize = 12.sp)
            RemoteDiagram(model, selected, Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp))
            Text(
                selected?.label ?: if (!layout.enabled) "Bindings paused" else "${bindings.size} customized",
                color = LocalAccent.current, fontSize = 15.sp, fontWeight = FontWeight.Medium,
            )
            Text("Hold Back for 3 seconds and release to pause.", color = OverwatchColors.MenuLabel, fontSize = 10.sp)
        }
        Column(
            Modifier.weight(.62f).fillMaxHeight().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 18.dp),
        ) {
            Column(
                Modifier.focusRequester(first).onFocusChanged { if (it.hasFocus) selected = null },
            ) {
                ValueRow(
                    "Remote model", RemoteModel.entries, model, { it.label },
                    onPick = { controls.setModel(editor, it) },
                )
                ToggleRow("Custom bindings", "Pause or resume for your profile on this TV.", layout.enabled) {
                    controls.setEnabled(editor, it)
                }
                if (editor.owner) {
                    ToggleRow(
                        "Allow personal bindings",
                        "Let people change individual buttons for their own profile.",
                        editor.allowOverrides,
                    ) { controls.setAllowOverrides(editor, it) }
                }
                if (accessibility != null) {
                    SettingRow(
                        "Use across apps",
                        if (connected) "Overwatch Home button is connected."
                        else "Enable Overwatch Home button in Android Accessibility for Home and TV-wide controls.",
                        value = if (connected) "Active" else "Overwatch only",
                        onClick = accessibility,
                    )
                }
            }
            choices.status?.let { InfoRow("Home Assistant scenes", it) }
            @Composable
            fun buttonRow(button: RemoteButton, binding: Binding?) {
                val extra = button == RemoteButton.EXTRA
                val request = remember { FocusRequester() }
                var editing by remember { mutableStateOf(false) }
                val name = if (extra) binding?.key?.label ?: "Add another button" else button.label
                val target = when (binding?.action) {
                    null -> if (extra) "Learn" else "Default"
                    RemoteAction.OPEN_APP -> apps?.find { it.packageName == binding.packageName }?.label ?: "App unavailable"
                    RemoteAction.SCENE -> if (!canChooseScenes) binding.action.label else {
                        choices.scenes.find { it.key == binding.sceneKey && it.available }?.label ?: "Scene unavailable"
                    }
                    else -> binding.action.label
                }
                val global = binding?.action?.globalAction
                val source = when {
                    editor.owner || binding == null -> null
                    binding in editor.editable -> "Personal"
                    else -> "Owner default"
                }
                val localOnly = global != null && connected && global !in systemActions
                SettingRow(
                    title = name,
                    subtitle = when {
                        binding?.action == RemoteAction.SCENE -> listOfNotNull(source, "Scene on this TV").joinToString(" · ")
                        !localOnly -> source
                        source == null -> "Overwatch only"
                        else -> "$source · Overwatch only"
                    },
                    trailing = { focused ->
                        Text(
                            target,
                            color = when {
                                focused -> OverwatchColors.Text
                                binding != null -> LocalAccent.current
                                else -> OverwatchColors.MenuIdle
                            },
                            fontSize = 12.sp, fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 210.dp),
                        )
                    },
                    modifier = Modifier.focusRequester(if (extra && binding == null) addButton else request)
                        .onFocusChanged { if (it.isFocused) selected = button },
                ) { editing = true }
                if (editing) {
                    EditRemoteButton(controls, editor, button, binding, connected, choices.scenes) {
                        editing = false
                        returnTo = if (extra) addButton else request
                    }
                }
            }
            ButtonGroup.entries.forEach { group ->
                SectionHeader(group.label)
                buttons.filter { it.group == group }.forEach { button ->
                    key(button) { buttonRow(button, bindings.find { it.button == button }) }
                }
            }
            SectionHeader("Other buttons")
            bindings.filter { it.button == RemoteButton.EXTRA }.forEach { binding ->
                key(binding.key) { buttonRow(RemoteButton.EXTRA, binding) }
            }
            buttonRow(RemoteButton.EXTRA, null)
            if (editor.editable.any { it.model == model }) {
                SectionHeader("Defaults")
                SettingRow(
                    if (editor.owner) "Reset this remote" else "Reset personal bindings",
                    if (editor.owner) "Remove the shared defaults for ${model.label}."
                    else "Use the owner's defaults for ${model.label}.",
                    modifier = Modifier.focusRequester(resetRow).onFocusChanged { if (it.isFocused) selected = null },
                ) { reset = true }
            }
        }
    }
    if (reset) {
        ConfirmDialog(
            "Reset ${model.label}?",
            if (editor.owner) "Remove shared bindings for everyone? Personal bindings will stay in place."
            else "Remove your changes and use the owner's defaults?",
            "Reset",
            onConfirm = {
                controls.reset(editor)
                reset = false
                returnTo = first
            },
            onCancel = {
                reset = false
                returnTo = resetRow
            },
        )
    }
}
