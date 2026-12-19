package com.garulf.overwatch.ambient

import android.service.dreams.DreamService
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.garulf.overwatch.OverwatchApp
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.ui.LauncherDisplay
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.flow.map

class AmbientDreamService : DreamService(), SavedStateRegistryOwner {
    override val lifecycle = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    override val savedStateRegistry get() = savedState.savedStateRegistry
    private lateinit var view: ComposeView

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isFullscreen = true
        isInteractive = false
        savedState.performRestore(null)
        lifecycle.currentState = Lifecycle.State.CREATED
        view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@AmbientDreamService)
            setViewTreeSavedStateRegistryOwner(this@AmbientDreamService)
        }
        setContentView(view)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        lifecycle.currentState = Lifecycle.State.RESUMED
        val container = (application as OverwatchApp).container
        view.setContent {
            val display by remember { container.settingsStore.settings.map { it.display } }
                .collectAsStateWithLifecycle(DisplaySettings())
            LauncherDisplay(display) {
                OverwatchTheme {
                    AmbientHost(container, onPlayback = ::finish)
                }
            }
        }
    }

    override fun onDreamingStopped() {
        view.disposeComposition()
        lifecycle.currentState = Lifecycle.State.CREATED
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        lifecycle.currentState = Lifecycle.State.DESTROYED
        super.onDetachedFromWindow()
    }
}
