package com.garulf.overwatch.settings.ui

import android.view.KeyEvent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.garulf.overwatch.ha.SceneShortcut
import com.garulf.overwatch.remote.Binding
import com.garulf.overwatch.remote.KeyPresses
import com.garulf.overwatch.remote.RemoteAction
import com.garulf.overwatch.remote.RemoteButton
import com.garulf.overwatch.remote.RemoteControls
import com.garulf.overwatch.remote.RemoteEditorState
import com.garulf.overwatch.remote.RemoteKey
import com.garulf.overwatch.remote.globalAction
import com.garulf.overwatch.remote.shellEvent
import com.garulf.overwatch.ui.footer.FooterButton
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.modal.ChoiceModal
import com.garulf.overwatch.ui.modal.MenuActionStyle
import com.garulf.overwatch.ui.modal.ModalRow
import com.garulf.overwatch.ui.requestFocusIfAttached
import kotlinx.coroutines.delay

@Composable
internal fun EditRemoteButton(
    controls: RemoteControls,
    editor: RemoteEditorState,
    button: RemoteButton,
    original: Binding?,
    connected: Boolean,
    scenes: List<SceneShortcut>,
    close: () -> Unit,
) {
    val layout = editor.layout
    var learned by remember { mutableStateOf(original?.key) }
    var replacement by remember { mutableStateOf<Binding?>(null) }
    val pending = replacement
    val physical = learned
    val conflict = physical?.let { layout.conflict(it, layout.model) }?.takeUnless { it == original }
    fun save(binding: Binding) {
        if (binding.action != RemoteAction.SCENE || scenes.any { it.available && it.key == binding.sceneKey }) {
            controls.assign(editor, original, binding)
        }
        close()
    }
    when {
        physical == null -> LearnButton(controls, button, connected, close) { learned = it }
        pending != null && conflict != null -> ConfirmDialog(
            "Move this button?",
            if (editor.owner) "This press already controls ${conflict.button.label} on ${conflict.model.label}. Replace that binding?"
            else "This press already controls ${conflict.button.label} on ${conflict.model.label}. Replace it for your profile?",
            "Replace", onConfirm = { save(pending) }, onCancel = close,
        )
        else -> SettingsOverlay(close) {
            ActionPicker(
                controls, "${button.label}  ·  ${physical.label}", original, connected, scenes,
                resetLabel = when {
                    original == null || original !in editor.editable -> null
                    original.action == RemoteAction.SCENE -> "Remove scene shortcut"
                    editor.owner -> "Restore default"
                    else -> "Use owner default"
                },
                onPick = { pick ->
                    val binding = Binding(layout.model, button, physical, pick.action, pick.packageName, pick.sceneKey)
                    if (conflict == null) save(binding) else replacement = binding
                },
                onLearn = { learned = null },
                onReset = {
                    if (original != null) controls.clear(editor, original)
                    close()
                },
                onDismiss = close,
            )
        }
    }
}

private const val LEARN_SECONDS = 10

@Composable
private fun LearnButton(
    controls: RemoteControls,
    button: RemoteButton,
    connected: Boolean,
    close: () -> Unit,
    learned: (RemoteKey) -> Unit,
) {
    var seconds by remember { mutableIntStateOf(LEARN_SECONDS) }
    if (seconds == 0) {
        ConfirmDialog(
            "No button detected",
            "Android may reserve this button, or the remote may send infrared straight to your TV. " +
                if (connected) "Only buttons Android reports can be changed."
                else "Enable Overwatch Home button in Android Accessibility to receive more buttons.",
            "Try again", onConfirm = { seconds = LEARN_SECONDS }, onCancel = close, role = DialogRole.PRIMARY,
        )
        return
    }
    val captureBack = button == RemoteButton.BACK
    val onLearned by rememberUpdatedState(learned)
    val onClose by rememberUpdatedState(close)
    val listener: (RemoteKey) -> Unit = remember {
        { key -> if (key.code == KeyEvent.KEYCODE_BACK && !captureBack) onClose() else onLearned(key) }
    }
    LifecycleResumeEffect(controls) {
        controls.listening = listener
        onPauseOrDispose { if (controls.listening === listener) controls.listening = null }
    }
    LaunchedEffect(Unit) {
        while (seconds > 0) {
            delay(1_000)
            seconds--
        }
    }
    val title = if (button == RemoteButton.EXTRA) "Press a button on your remote" else "Press ${button.label} on your remote"
    val hints = listOf(
        FooterHint.hidden(FooterButton.Ok),
        if (captureBack) FooterHint.hidden(FooterButton.Back) else FooterHint.back("Cancel"),
    )
    SettingsDialogFrame(title, onDismiss = close, footerHints = hints) {
        val focus = remember { FocusRequester() }
        val presses = remember { KeyPresses() }
        LaunchedEffect(Unit) { focus.requestFocusIfAttached() }
        Column(
            Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent { input ->
                val event = input.nativeKeyEvent
                presses.dispatch(event) { RemoteKey.from(event)?.let(controls::capture) }
            }.focusable(),
        ) {
            DialogText("Press and release once. Listening for $seconds seconds.")
            if (!connected) DialogText("Home and some shortcuts need Overwatch Home button in Android Accessibility.")
            DialogText(
                "Buttons that use infrared or stay under Android control may still perform their usual action.",
                last = true,
            )
        }
    }
}

private sealed interface Pick {
    data class Command(val action: RemoteAction, val packageName: String? = null, val sceneKey: String? = null) : Pick
    enum class Group(val label: String) : Pick {
        APPS("Launch app"), LAUNCHER("Overwatch"), NAVIGATION("Navigation"), MEDIA("Media and volume"),
        SCENES("Home Assistant scene"),
    }
    data object Learn : Pick
    data object Default : Pick
}

@Composable
private fun ActionPicker(
    controls: RemoteControls,
    title: String,
    original: Binding?,
    connected: Boolean,
    scenes: List<SceneShortcut>,
    resetLabel: String?,
    onPick: (Pick.Command) -> Unit,
    onLearn: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val apps by controls.apps.collectAsStateWithLifecycle()
    val available by controls.systemActions.collectAsStateWithLifecycle()
    fun row(action: RemoteAction, label: String = action.label, pkg: String? = null): ModalRow<Pick> {
        val global = action.globalAction
        return ModalRow(
            Pick.Command(action, pkg), label,
            tag = if (connected && global != null && global !in available) "Overwatch only" else null,
            current = original?.action == action && original.packageName == pkg,
        )
    }
    val submenus = mapOf<Pick, List<ModalRow<Pick>>>(
        Pick.Group.APPS to apps.orEmpty().map { row(RemoteAction.OPEN_APP, it.label, it.packageName) },
        Pick.Group.SCENES to scenes.filter { it.available }.map { scene ->
            ModalRow<Pick>(Pick.Command(RemoteAction.SCENE, sceneKey = scene.key), scene.label, current = original?.sceneKey == scene.key)
        },
        Pick.Group.LAUNCHER to RemoteAction.entries.filter { it.shellEvent() != null || it == RemoteAction.PROFILES }
            .map { row(it) },
        Pick.Group.NAVIGATION to RemoteAction.entries.filter { it.keyCode != null }.map { row(it) },
        Pick.Group.MEDIA to listOf(
            RemoteAction.PLAY_PAUSE, RemoteAction.PREVIOUS, RemoteAction.NEXT,
            RemoteAction.VOLUME_UP, RemoteAction.VOLUME_DOWN, RemoteAction.MUTE,
        ).map { row(it) },
    )
    val choices = Pick.Group.entries.mapNotNull { group ->
        val entries = submenus[group].orEmpty()
        if (entries.isEmpty()) return@mapNotNull null
        ModalRow<Pick>(group, group.label, current = entries.any { it.current }, style = MenuActionStyle.SUBMENU)
    }
    ChoiceModal(
        title = title,
        groups = listOf(
            choices + listOf(row(RemoteAction.ANDROID_SETTINGS), row(RemoteAction.NONE)),
            buildList {
                add(ModalRow<Pick>(Pick.Learn, "Learn again"))
                if (resetLabel != null) add(ModalRow<Pick>(Pick.Default, resetLabel))
            },
        ),
        submenus = submenus,
        onChoose = {
            when (it) {
                is Pick.Command -> onPick(it)
                Pick.Default -> onReset()
                Pick.Learn -> onLearn()
                is Pick.Group -> Unit
            }
        },
        onDismiss = onDismiss,
    )
}
