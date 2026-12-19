package com.garulf.overwatch.remote

import android.view.InputDevice
import android.view.KeyEvent
import kotlinx.serialization.Serializable

@Serializable
internal enum class RemoteModel(val label: String) {
    ONN("onn. Google TV"),
    CHROMECAST("Chromecast with Google TV"),
    STREAMER("Google TV Streamer"),
}

internal enum class ButtonGroup(val label: String) {
    NAVIGATION("Navigation"), SHORTCUTS("Shortcuts"), APPS("App buttons"), TV("TV controls"),
}

@Serializable
internal enum class RemoteButton(val label: String, val group: ButtonGroup, vararg models: RemoteModel) {
    UP("Up", ButtonGroup.NAVIGATION),
    DOWN("Down", ButtonGroup.NAVIGATION),
    LEFT("Left", ButtonGroup.NAVIGATION),
    RIGHT("Right", ButtonGroup.NAVIGATION),
    OK("OK", ButtonGroup.NAVIGATION),
    BACK("Back", ButtonGroup.NAVIGATION),
    HOME("Home", ButtonGroup.NAVIGATION),
    PROFILE("Profile", ButtonGroup.SHORTCUTS, RemoteModel.ONN),
    ASSISTANT("Google Assistant", ButtonGroup.SHORTCUTS),
    DASHBOARD("Settings", ButtonGroup.SHORTCUTS, RemoteModel.ONN),
    GUIDE("Live TV guide", ButtonGroup.SHORTCUTS, RemoteModel.ONN),
    FREE_TV("Free TV", ButtonGroup.SHORTCUTS, RemoteModel.ONN),
    STAR("Star", ButtonGroup.SHORTCUTS, RemoteModel.ONN, RemoteModel.STREAMER),
    YOUTUBE("YouTube", ButtonGroup.APPS),
    NETFLIX("Netflix", ButtonGroup.APPS),
    DISNEY("Disney+", ButtonGroup.APPS, RemoteModel.ONN),
    PARAMOUNT("Paramount+", ButtonGroup.APPS, RemoteModel.ONN),
    HBO("HBO Max", ButtonGroup.APPS, RemoteModel.ONN),
    VOLUME_UP("Volume up", ButtonGroup.TV),
    VOLUME_DOWN("Volume down", ButtonGroup.TV),
    MUTE("Mute", ButtonGroup.TV),
    CHANNEL_UP("Channel up", ButtonGroup.TV, RemoteModel.ONN),
    CHANNEL_DOWN("Channel down", ButtonGroup.TV, RemoteModel.ONN),
    POWER("Power", ButtonGroup.TV),
    INPUT("Input", ButtonGroup.TV, RemoteModel.ONN, RemoteModel.CHROMECAST),
    EXTRA("Other button", ButtonGroup.SHORTCUTS);

    private val supported = models.toSet()

    fun availableOn(model: RemoteModel) = supported.isEmpty() || model in supported
}

@Serializable
internal data class RemoteKey(val descriptor: String, val code: Int, val scan: Int) {
    val label: String
        get() = if (code == KeyEvent.KEYCODE_UNKNOWN) "Scan $scan"
        else KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_").replace('_', ' ')

    companion object {
        fun from(event: KeyEvent): RemoteKey? {
            if (event.keyCode == KeyEvent.KEYCODE_UNKNOWN && event.scanCode == 0) return null
            val device = event.device ?: return null
            if (device.isVirtual || device.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC) return null
            return RemoteKey(device.descriptor, event.keyCode, event.scanCode)
        }
    }
}

@Serializable
internal enum class RemoteAction(val label: String, val keyCode: Int? = null) {
    HOME("Home"),
    MENU("Main menu"),
    QUICK("Quick settings"),
    SEARCH("Search"),
    NOTIFICATIONS("Notifications"),
    APPS("Apps"),
    GAMES("Games"),
    MOVIES("Movies"),
    TV_SHOWS("TV Shows"),
    YOUTUBE("YouTube"),
    PROFILES("Switch profile"),
    SETTINGS("Settings"),
    POWER("Power menu"),
    UP("Up", KeyEvent.KEYCODE_DPAD_UP),
    DOWN("Down", KeyEvent.KEYCODE_DPAD_DOWN),
    LEFT("Left", KeyEvent.KEYCODE_DPAD_LEFT),
    RIGHT("Right", KeyEvent.KEYCODE_DPAD_RIGHT),
    OK("OK", KeyEvent.KEYCODE_DPAD_CENTER),
    BACK("Back", KeyEvent.KEYCODE_BACK),
    VOLUME_UP("Volume up"),
    VOLUME_DOWN("Volume down"),
    MUTE("Mute"),
    PLAY_PAUSE("Play / pause"),
    PREVIOUS("Previous track"),
    NEXT("Next track"),
    ANDROID_SETTINGS("Android settings"),
    OPEN_APP("Launch app"),
    SCENE("Home Assistant scene"),
    NONE("Do nothing"),
}

@Serializable
internal data class Binding(
    val model: RemoteModel,
    val button: RemoteButton,
    val key: RemoteKey,
    val action: RemoteAction,
    val packageName: String? = null,
    val sceneKey: String? = null,
)

@Serializable
internal data class RemoteLayout(
    val model: RemoteModel = RemoteModel.ONN,
    val bindings: List<Binding> = emptyList(),
    val enabled: Boolean = true,
) {
    fun resolve(key: RemoteKey): Binding? {
        if (!enabled) return null
        bindings.firstOrNull { it.key == key }?.let { return it }
        // A paired TV knows the key and scan codes, but only this TV can learn the device descriptor.
        val portable = bindings.singleOrNull { it.key.descriptor.isEmpty() && it.key.sameSignal(key) } ?: return null
        return portable.takeUnless { bindings.any { it.key.descriptor == key.descriptor && it.model != portable.model } }
    }

    fun conflict(key: RemoteKey, model: RemoteModel): Binding? =
        bindings.firstOrNull { it.key == key && key.descriptor.isNotEmpty() }
            ?: bindings.firstOrNull { it.model == model && it.key.sameSignal(key) }

    fun assign(binding: Binding): RemoteLayout {
        require(binding.button.availableOn(binding.model))
        require(if (binding.action == RemoteAction.OPEN_APP) !binding.packageName.isNullOrBlank() else binding.packageName == null)
        require(if (binding.action == RemoteAction.SCENE) binding.sceneKey?.matches(sceneKeyFormat) == true else binding.sceneKey == null)
        val others = bindings.filterNot {
            it.key == binding.key && binding.key.descriptor.isNotEmpty() ||
                it.model == binding.model && it.key.sameSignal(binding.key) ||
                (it.model == binding.model && it.button == binding.button && it.button != RemoteButton.EXTRA)
        }
        return copy(bindings = others + binding)
    }

    fun clear(binding: Binding) = copy(bindings = bindings - binding)

    fun reset() = copy(bindings = bindings.filterNot { it.model == model })
}

private val sceneKeyFormat = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

private fun RemoteKey.sameSignal(other: RemoteKey) = code == other.code && scan == other.scan
