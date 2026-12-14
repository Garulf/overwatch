package com.garulf.overwatch.web

import android.content.ActivityNotFoundException
import android.content.Intent
import android.util.Log
import com.garulf.overwatch.AppContainer
import com.garulf.overwatch.backup.share.lanIpv4
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.quick.launchSettings
import com.garulf.overwatch.settings.SettingsHooks
import com.garulf.overwatch.settings.hiddenApps
import com.garulf.overwatch.settings.settingsActions
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.settings.unhide
import com.garulf.overwatch.web.pairing.PhonePairings
import com.garulf.overwatch.web.registry.EntryContext
import com.garulf.overwatch.web.registry.StatusRuntimeControls
import com.garulf.overwatch.web.registry.buildRegistry
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn

private const val TAG = "PhoneAccess"
private const val SHARE_TIMEOUT_MS = 5_000L

data class PhoneAccessAddress(val ip: String, val port: Int) {
    val url: String get() = "http://$ip:$port"
}

internal class PhoneAccess(private val container: AppContainer) {
    private val context = container.context

    val pairings: PhonePairings get() = container.phonePairings

    val rowOpen = MutableStateFlow(false)

    val address = MutableStateFlow<PhoneAccessAddress?>(null)

    @Volatile
    var appInFront = false

    val runs: Flow<Boolean> by lazy {
        combine(pairings.enabled, pairings.phones.map { it.size }, rowOpen, ::shouldRun).distinctUntilChanged()
    }

    private val hooks = SettingsHooks(
        openSettings = { intent -> if (appInFront) context.launchSettings(intent) },
        openMenu = {},
        showMessage = {},
        lanIp = { lanIpv4(context) },
    )

    private val actionsByPerson = ConcurrentHashMap<ProfileId, SettingsActions>()
    private val assetCache = ConcurrentHashMap<String, String>()

    private val settings by lazy {
        container.settingsStore.settings.shareIn(container.appScope, SharingStarted.WhileSubscribed(SHARE_TIMEOUT_MS), replay = 1)
    }
    private val activeProfile by lazy { container.profileSession.active.filterNotNull() }
    private val status by lazy { StatusRuntimeControls(container.statusRuntime) }

    private val registry by lazy {
        buildRegistry(
            hiddenApps = { person -> container.hiddenApps(person) },
            unhide = { person, packageName -> container.unhide(person, packageName) },
            isAppInFront = { appInFront },
            launch = ::launchOnTv,
        )
    }

    private val unlocks by lazy { OwnerUnlocks(container.pinGate, ::ownerHasPin, System::currentTimeMillis) }

    private val guard by lazy { WebGuard(pairings::verify) { address.value?.ip } }

    private val webContext by lazy {
        WebContext(
            tvName = container.deviceName,
            activeProfile = activeProfile,
            profiles = container.settingsStore.profiles,
            contextFor = ::entryContext,
            exportBackup = container.backupManager::exportText,
            backupFileName = container.backupManager::exportFileName,
            previewBackup = container.backupManager::preview,
            importBackup = container.backupManager::importDecoded,
            ownerPinChanges = container.settingsStore.profiles
                .map { profiles -> profiles.firstOrNull { it.id.isOwner }?.pinHash }
                .distinctUntilChanged()
                .drop(1)
                .map { },
        )
    }

    fun newServer(scope: CoroutineScope) =
        WebControlServer(registry, pairings, guard, unlocks, webContext, ::asset, scope)

    private fun entryContext(person: ProfileId, client: String): EntryContext {
        val actions = actionsByPerson.getOrPut(person) { container.settingsActions(person, hooks, container.appScope) }
        return EntryContext(person, actions, settings, status, client, activeProfile)
    }

    private suspend fun ownerHasPin(): Boolean =
        container.settingsStore.profiles.first().firstOrNull { it.id.isOwner }?.hasPin == true

    private fun launchOnTv(intent: Intent) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "Nothing on this TV opens ${intent.action}", e)
        }
    }

    private fun asset(name: String): String? = assetCache[name] ?: try {
        context.assets.open("web/$name").bufferedReader().use { it.readText() }.also { assetCache[name] = it }
    } catch (e: IOException) {
        Log.w(TAG, "Missing page file $name", e)
        null
    }
}
