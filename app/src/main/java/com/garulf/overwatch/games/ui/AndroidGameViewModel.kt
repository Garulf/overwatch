package com.garulf.overwatch.games.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.NativeGame
import com.garulf.overwatch.home.APP_NOT_INSTALLED_MESSAGE
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.ui.STOP_SHARING_AFTER_MS
import com.garulf.overwatch.ui.TransientMessage
import com.garulf.overwatch.ui.formatStatDate
import com.garulf.overwatch.ui.split.SplitButtonUi
import com.garulf.overwatch.ui.split.SplitRow
import com.garulf.overwatch.ui.split.SplitTone
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AndroidGameOption { THIS_TV }

enum class AndroidGameAction { PROPERTIES }

const val ANDROID_GAME_HOW = "on this TV"

val ANDROID_GAME_BUTTON = SplitButtonUi(
    label = "Play",
    tone = SplitTone.PLAY,
    default = AndroidGameOption.THIS_TV,
    rows = listOf<SplitRow<AndroidGameOption, AndroidGameAction>>(SplitRow.Action(AndroidGameAction.PROPERTIES, "Properties...")),
)

data class AndroidGameUiState(
    val game: NativeGame? = null,
    val message: String? = null,
    val showProperties: Boolean = false,
) {
    val button: SplitButtonUi<AndroidGameOption, AndroidGameAction>? get() = if (game != null) ANDROID_GAME_BUTTON else null
}

fun androidGamePropertyRows(game: NativeGame, now: Instant, zone: ZoneId): List<Pair<String, String>> = listOf(
    "Package" to game.app.packageName,
    "Last played" to formatStatDate(game.lastPlayedAt, now, zone),
)

/** An Android game's page: [installed] is null until the app list has loaded, so a missing game only reads as gone after that. */
class AndroidGameViewModel(
    private val packageName: String,
    installed: Flow<List<NativeGame>?>,
    private val launchApp: suspend (LaunchableApp) -> LaunchResult,
) : ViewModel() {
    private val message = TransientMessage(viewModelScope)
    private val showProperties = MutableStateFlow(false)
    private var launchJob: Job? = null

    val state: StateFlow<AndroidGameUiState> =
        combine(installed, message.text, showProperties) { games, transient, properties ->
            val game = games?.firstOrNull { it.app.packageName == packageName }
            AndroidGameUiState(
                game = game,
                message = if (games != null && game == null) GAME_GONE_MESSAGE else transient,
                showProperties = properties && game != null,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS), AndroidGameUiState())

    fun play() {
        val game = state.value.game ?: return
        if (launchJob?.isActive == true) return
        launchJob = viewModelScope.launch {
            if (launchApp(game.app) == LaunchResult.NotFound) message.show(APP_NOT_INSTALLED_MESSAGE)
        }
    }

    fun runAction(action: AndroidGameAction) {
        when (action) {
            AndroidGameAction.PROPERTIES -> showProperties.value = true
        }
    }

    fun closeProperties() {
        showProperties.value = false
    }

    class Factory(private val create: () -> AndroidGameViewModel) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }
}
