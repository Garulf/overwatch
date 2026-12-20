package com.garulf.overwatch.plex.play

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.garulf.overwatch.plex.PlexAccount
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.itemKey
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shelf.LaunchRecorder
import com.garulf.overwatch.shelf.startedWithoutError
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random

const val PLEX_PACKAGE = "com.plexapp.android"

sealed interface HandoffResult {
    data object Started : HandoffResult
    data object NotInstalled : HandoffResult
    data object BuiltInUnavailable : HandoffResult
    data object NoServer : HandoffResult
}

fun interface UriStarter {
    fun start(uri: String, packageName: String): Boolean
}

suspend fun Flow<PlexAccount?>.currentMachineId(): String? = first()?.server?.machineId

class PlexHandoff(
    private val starter: UriStarter,
    private val recorder: LaunchRecorder,
    private val machineId: suspend () -> String?,
    private val clock: () -> Instant,
    private val form: PlexLinkForm = ACTIVE_LINK_FORM,
    val builtIn: Flow<Boolean> = flowOf(false),
    private val startBuiltIn: (item: PlexItem, option: PlayOption, profile: ProfileId, machineId: String) -> Boolean =
        { _, _, _, _ -> false },
    val awaitPlaybackSync: suspend () -> Unit = {},
    private val startShuffle: (episodes: LongArray, profile: ProfileId, machineId: String) -> Boolean = { _, _, _ -> false },
) {
    @Volatile
    private var started = false

    /** True once after a successful handoff: the next Home resume should force a refresh. */
    fun consumeStarted(): Boolean = started.also { started = false }

    suspend fun resumeFromHome(item: PlexItem, profile: ProfileId): HandoffResult =
        open(item, PlayOption.RESUME, profile, PlexLinkForm.PLAY)

    suspend fun open(item: PlexItem, option: PlayOption, profile: ProfileId): HandoffResult =
        open(item, option, profile, form)

    private suspend fun open(item: PlexItem, option: PlayOption, profile: ProfileId, link: PlexLinkForm): HandoffResult {
        val machine = machineId() ?: return HandoffResult.NoServer
        if (option != PlayOption.PLEX_APP && builtIn.first()) {
            if (!startBuiltIn(item, option, profile, machine)) return HandoffResult.BuiltInUnavailable
        } else if (!starter.start(plexLinkUri(link, machine, item, option), PLEX_PACKAGE)) {
            return HandoffResult.NotInstalled
        }
        record(item, profile)
        started = true
        return HandoffResult.Started
    }

    /**
     * Plays [episodes] of [show] in random order back to back in the built-in player.
     * With the Plex app, which can't take a queue, it plays one random episode instead.
     */
    suspend fun shuffle(show: PlexItem, episodes: List<PlexItem>, profile: ProfileId, random: Random = Random.Default): HandoffResult {
        if (!builtIn.first()) {
            val episode = episodes.randomOrNull(random) ?: return HandoffResult.NoServer
            return open(episode, PlayOption.FROM_START, profile)
        }
        val machine = machineId() ?: return HandoffResult.NoServer
        val order = episodes.mapNotNull { it.ratingKey.toLongOrNull() }.shuffled(random).toLongArray()
        if (!startShuffle(order, profile, machine)) return HandoffResult.BuiltInUnavailable
        record(show, profile)
        started = true
        return HandoffResult.Started
    }

    private suspend fun record(item: PlexItem, profile: ProfileId) {
        try {
            val at = clock().toEpochMilli()
            recorder.record(profile.value, item.itemKey, at)
            if (item.kind == PlexKind.EPISODE) {
                item.grandparentRatingKey?.let { recorder.record(profile.value, "plex:$it", at) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }
}

class AndroidUriStarter(private val context: Context) : UriStarter {
    override fun start(uri: String, packageName: String): Boolean =
        startedWithoutError { context.startActivity(viewIntent(uri, packageName)) } ||
            (!uri.startsWith("plex://play/") && startLauncher(packageName))

    private fun viewIntent(uri: String, packageName: String) =
        Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage(packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun startLauncher(packageName: String): Boolean {
        val packageManager = context.packageManager
        val intent = packageManager.getLeanbackLaunchIntentForPackage(packageName)
            ?: packageManager.getLaunchIntentForPackage(packageName)
            ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return startedWithoutError { context.startActivity(intent) }
    }
}
