package com.garulf.overwatch.web

import android.content.Intent
import android.util.Log
import com.garulf.overwatch.AppContainer
import com.garulf.overwatch.backup.phoneRestoreAccess
import com.garulf.overwatch.backup.share.lanIpv4
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.quick.launchSettings
import com.garulf.overwatch.remote.RemoteAction
import com.garulf.overwatch.remote.sendAudioCommand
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
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch

private const val TAG = "PhoneAccess"
private const val SHARE_TIMEOUT_MS = 5_000L

internal fun <T> Flow<T>.sharedForWeb(scope: CoroutineScope): Flow<T> =
    shareIn(scope, SharingStarted.WhileSubscribed(SHARE_TIMEOUT_MS, replayExpirationMillis = 0), replay = 1)

internal class PhoneAccess(private val container: AppContainer) {
    private val context = container.context

    val pairings: PhonePairings get() = container.phonePairings

    val rowOpen = MutableStateFlow(false)

    val status = MutableStateFlow<PhoneAccessStatus>(PhoneAccessStatus.Starting)

    @Volatile
    var appInFront = false
        get() = field && personal.value != null

    val runs: Flow<Boolean> by lazy {
        combine(pairings.enabled, pairings.phones.map { it.size }, rowOpen, ::shouldRun).distinctUntilChanged()
    }

    private val hooks = SettingsHooks(
        openSettings = { intent -> if (appInFront) openSettingsOnTv(intent) },
        openMenu = {},
        showMessage = {},
        lanIp = { lanIpv4(context) },
    )

    private val actionsByClient = ConcurrentHashMap<Pair<ProfileId, String>, SettingsActions>()
    private val assetCache = ConcurrentHashMap<String, String>()

    private val settings by lazy { container.settingsStore.settings.sharedForWeb(container.appScope) }
    internal var remote: PhoneRemote? = null
    internal var playerPress: ((ProfileId, RemoteAction) -> Boolean)? = null
    internal var homeButtonPress: ((RemoteAction) -> Boolean)? = null
    internal var textField: ((String) -> Unit)? = null
    private val personal = container.profileSession.personal
    private val activeProfile = personal.filterNotNull()
    private val otherApps = OtherAppsRemote(
        viewer = { personal.value },
        available = { !appInFront && container.tvState().let { it.screenOn && it.systemUserForeground } },
        audio = context::sendAudioCommand,
        homeButton = { homeButtonPress },
    )
    private val statusControls by lazy { StatusRuntimeControls(container.statusRuntime) }

    private val registry by lazy {
        buildRegistry(
            managedSecondary = container.managedUsers.secondary,
            hiddenApps = { person -> container.hiddenApps(person) },
            unhide = { person, packageName -> container.unhide(person, packageName) },
            isAppInFront = { appInFront },
            launch = { intent -> context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
        )
    }

    private val unlocks = OwnerUnlocks(container.pinGate, ::ownerHasPin, System::currentTimeMillis)

    private val guard by lazy {
        WebGuard(pairings::verify, available = { personal.value != null }) {
            (status.value as? PhoneAccessStatus.Running)?.address?.ip
        }
    }

    private val webContext by lazy {
        WebContext(
            tvName = container.deviceName,
            linkedTvs = combine(
                container.pairedTvs.state, container.pairedTvs.lan.state, container.settingsStore.tvSyncEnabled, ::linkedTvs,
            ).distinctUntilChanged(),
            remote = { body ->
                kotlinx.coroutines.withContext(Dispatchers.Main.immediate) {
                    remote?.handle(body) ?: otherApps.handle(body)
                }
            },
            activeProfile = activeProfile,
            profiles = container.settingsStore.profiles,
            contextFor = ::entryContext,
            exportBackup = container.backupManager::exportText,
            backupFileName = container.backupManager::exportFileName,
            previewBackup = { client, text -> importsFor(client).preview(text) },
            importBackup = { client, request -> importsFor(client).restore(request) },
            locks = container.settingsStore.locks,
        )
    }

    private val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val serverThread: ExecutorService by lazy { Executors.newSingleThreadExecutor() }
    private var requestedIp: String? = null
    private val binder = PhoneAccessBinder(newServer = ::newServer, publish = { status.value = it })

    init {
        val ownerPinChanges = container.settingsStore.profiles
            .map { profiles -> profiles.firstOrNull { it.id.isOwner }?.pinHash }
            .distinctUntilChanged()
            .drop(1)
            .map { }
        unlocks.lockOn(ownerPinChanges, container.appScope)
        container.appScope.launch {
            personal.map { it != null }.distinctUntilChanged().collect { available ->
                if (!available) unlocks.lockAll()
                serverThread.execute {
                    if (!available) binder.stop()
                    else requestedIp?.let { bind(it) }
                }
            }
        }
        container.appScope.launch {
            combine(container.settingsStore.profiles, pairings.phones) { profiles, phones ->
                profiles.map { it.id }.toSet() to phones.map { it.id }.toSet()
            }.distinctUntilChanged()
                .catch { Log.w(TAG, "Watching profiles and phones failed", it) }
                .collect { (people, clients) ->
                    actionsByClient.keys.removeIf { (person, client) -> person !in people || client !in clients }
                }
        }
    }

    fun follow(ip: String?) {
        serverThread.execute {
            requestedIp = ip
            bind(ip)
        }
    }

    private fun bind(ip: String?) {
        if (personal.value == null) binder.stop() else binder.moveTo(ip)
    }

    fun release() {
        serverThread.execute {
            requestedIp = null
            binder.stop()
        }
    }

    private fun newServer(): PortServer {
        val server = WebControlServer(
            registry, pairings, guard, unlocks, webContext, ::asset, serverScope,
            readFont = { font -> context.resources.openRawResource(font.resource).use { it.readBytes() } },
        )
        return object : PortServer {
            override fun start(preferredPort: Int, attempts: Int) = server.start(preferredPort, attempts)
            override fun stop() = server.stop()
        }
    }

    private fun importsFor(client: String) = container.backupManager.Imports { latest ->
        latest.phoneRestoreAccess(personal.value, unlocks.hasPinUnlock(client))
    }

    private fun entryContext(person: ProfileId, client: String): EntryContext {
        val actions = actionsByClient.getOrPut(person to client) {
            container.settingsActions(person, hooks, importsFor(client), container.appScope)
        }
        return EntryContext(person, actions, settings, statusControls, client, activeProfile)
    }

    private suspend fun ownerHasPin(): Boolean =
        container.settingsStore.profiles.first().firstOrNull { it.id.isOwner }?.hasPin == true

    private fun openSettingsOnTv(intent: Intent) {
        try {
            context.launchSettings(intent)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not open ${intent.action} on the TV", e)
        }
    }

    private fun asset(name: String): String? = assetCache[name] ?: try {
        context.assets.open("web/$name").bufferedReader().use { it.readText() }.also { assetCache[name] = it }
    } catch (e: IOException) {
        Log.w(TAG, "Missing page file $name", e)
        null
    }
}
