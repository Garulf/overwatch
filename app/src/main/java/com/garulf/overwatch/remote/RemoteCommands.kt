package com.garulf.overwatch.remote

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent
import android.widget.Toast
import com.garulf.overwatch.AppContainer
import com.garulf.overwatch.home.APP_NOT_INSTALLED_MESSAGE
import com.garulf.overwatch.quick.OWNER_ONLY_MESSAGE
import com.garulf.overwatch.quick.SETTINGS_UNAVAILABLE_MESSAGE
import com.garulf.overwatch.quick.SettingsIntents
import com.garulf.overwatch.quick.launchSettings
import com.garulf.overwatch.settings.SettingsArea
import com.garulf.overwatch.settings.settingsAccess
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.shelf.PackageManagerIntentStarter
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.QuickTab
import com.garulf.overwatch.shell.ShellEvent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal fun RemoteAction.shellEvent(): ShellEvent? = when (this) {
    RemoteAction.HOME -> ShellEvent.HomeIntent
    RemoteAction.MENU -> ShellEvent.OpenMenu
    RemoteAction.QUICK -> ShellEvent.OpenQuickAccess(QuickTab.QUICK_SETTINGS)
    RemoteAction.NOTIFICATIONS -> ShellEvent.OpenQuickAccess(QuickTab.NOTIFICATIONS)
    RemoteAction.SEARCH -> ShellEvent.OpenSearch
    RemoteAction.APPS -> ShellEvent.Choose(MenuItem.APPS)
    RemoteAction.GAMES -> ShellEvent.Choose(MenuItem.GAMES)
    RemoteAction.MOVIES -> ShellEvent.Choose(MenuItem.MOVIES)
    RemoteAction.TV_SHOWS -> ShellEvent.Choose(MenuItem.TV_SHOWS)
    RemoteAction.YOUTUBE -> ShellEvent.Choose(MenuItem.YOUTUBE)
    RemoteAction.SETTINGS -> ShellEvent.Choose(MenuItem.SETTINGS)
    RemoteAction.POWER -> ShellEvent.Choose(MenuItem.POWER)
    else -> null
}

internal val RemoteAction.globalAction: Int?
    get() = when (this) {
        RemoteAction.UP -> AccessibilityService.GLOBAL_ACTION_DPAD_UP
        RemoteAction.DOWN -> AccessibilityService.GLOBAL_ACTION_DPAD_DOWN
        RemoteAction.LEFT -> AccessibilityService.GLOBAL_ACTION_DPAD_LEFT
        RemoteAction.RIGHT -> AccessibilityService.GLOBAL_ACTION_DPAD_RIGHT
        RemoteAction.OK -> AccessibilityService.GLOBAL_ACTION_DPAD_CENTER
        RemoteAction.BACK -> AccessibilityService.GLOBAL_ACTION_BACK
        else -> null
    }

internal fun AppContainer.runDeviceAction(binding: Binding) {
    if (profileSession.personal.value == null) return
    fun message(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    when (binding.action) {
        RemoteAction.OPEN_APP -> {
            val target = binding.packageName ?: return
            val app = appRepository.apps.value?.firstOrNull { it.packageName == target }
            val profile = profileSession.active.value
            appScope.launch {
                val opened = if (app != null && profile != null) {
                    appLauncher.launch(app, profile) == LaunchResult.Started
                } else PackageManagerIntentStarter(context).start(target)
                if (!opened) message(APP_NOT_INSTALLED_MESSAGE)
            }
        }
        RemoteAction.SCENE -> {
            val key = binding.sceneKey ?: return
            val profile = profileSession.active.value ?: return
            homeAssistant.runScene(key, allowed = {
                profileSession.active.value == profile && remoteControls.layout.resolve(binding.key) == binding
            }, result = ::message)
        }
        RemoteAction.ANDROID_SETTINGS -> appScope.launch {
            val settings = settingsStore.settings.first()
            val active = profileSession.active.value
            if (settingsAccess(active, settings.profiles, settings.locks).isLocked(SettingsArea.DEVICE)) message(OWNER_ONLY_MESSAGE)
            else if (!context.launchSettings(SettingsIntents.all())) message(SETTINGS_UNAVAILABLE_MESSAGE)
        }
        RemoteAction.NONE -> Unit
        else -> if (!context.sendAudioCommand(binding.action)) message("Audio control unavailable")
    }
}

internal fun Context.sendAudioCommand(action: RemoteAction): Boolean {
    val audio = getSystemService(AudioManager::class.java) ?: return false
    fun media(code: Int) {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }
    return try {
        when (action) {
            RemoteAction.VOLUME_UP -> audio.adjustVolume(AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            RemoteAction.VOLUME_DOWN -> audio.adjustVolume(AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            RemoteAction.MUTE -> audio.adjustVolume(AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
            RemoteAction.PLAY_PAUSE -> media(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            RemoteAction.PREVIOUS -> media(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            RemoteAction.NEXT -> media(KeyEvent.KEYCODE_MEDIA_NEXT)
            else -> return false
        }
        true
    } catch (_: SecurityException) {
        false
    }
}
