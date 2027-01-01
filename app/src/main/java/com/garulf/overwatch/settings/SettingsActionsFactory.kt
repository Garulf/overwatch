package com.garulf.overwatch.settings

import android.content.Intent
import com.garulf.overwatch.AppContainer
import com.garulf.overwatch.activity.activityActions
import com.garulf.overwatch.apps.setHidden
import com.garulf.overwatch.backup.BackupManager
import com.garulf.overwatch.backup.share.shareServiceName
import com.garulf.overwatch.games.play.MOONLIGHT_PACKAGE
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.ui.AndroidProfileActions
import com.garulf.overwatch.settings.ui.BackupActions
import com.garulf.overwatch.settings.ui.CopyFromTvActions
import com.garulf.overwatch.settings.ui.GridActions
import com.garulf.overwatch.settings.ui.HiddenApp
import com.garulf.overwatch.settings.ui.FrigateActions
import com.garulf.overwatch.settings.ui.HomeAssistantActions
import com.garulf.overwatch.settings.ui.HomeRowsActions
import com.garulf.overwatch.settings.ui.MoonlightActions
import com.garulf.overwatch.settings.ui.MusicActions
import com.garulf.overwatch.settings.ui.NotificationActions
import com.garulf.overwatch.settings.ui.PeerSignOut
import com.garulf.overwatch.settings.ui.PlexActions
import com.garulf.overwatch.settings.ui.ProfilesActions
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.settings.ui.ShareActions
import com.garulf.overwatch.settings.ui.ShareIdentity
import com.garulf.overwatch.settings.ui.SteamActions
import com.garulf.overwatch.settings.ui.YouTubeAccountActions
import com.garulf.overwatch.settings.ui.YouTubeActions
import com.garulf.overwatch.settings.ui.YouTubeTvActions
import com.garulf.overwatch.stream.tenBitCodecs
import com.garulf.overwatch.update.UpdateWorker
import com.garulf.overwatch.update.isSystemUser
import com.garulf.overwatch.update.ui.UpdateActions
import com.garulf.overwatch.youtube.play.YOUTUBE_TV_PACKAGE
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SettingsHooks(
    val openSettings: (Intent) -> Unit,
    val openMenu: () -> Unit,
    val showMessage: (String) -> Unit,
    val lanIp: () -> String?,
    val openAddOnStart: Boolean = false,
    val restartUi: (() -> Unit)? = null,
    val returnToPicker: (() -> Unit)? = null,
)

internal fun AppContainer.settingsActions(
    profile: ProfileId,
    hooks: SettingsHooks,
    imports: BackupManager.Imports,
    scope: CoroutineScope = appScope,
): SettingsActions {
    val container = this
    fun savePreference(service: String, change: suspend () -> Unit) {
        scope.launch {
            try {
                change()
            } catch (_: java.io.IOException) {
                hooks.showMessage("Couldn't save the $service setting on this TV.")
            }
        }
    }
    fun saveYouTubePreference(change: suspend () -> Unit) = savePreference("YouTube", change)
    val share = ShareActions(
        lanIp = { hooks.lanIp() },
        exportText = container.backupManager::exportText,
        fileName = container.backupManager::exportFileName,
        preview = imports::preview,
        import = imports::restore,
        showMessage = hooks.showMessage,
        channelImportRefusal = imports::channelImportRefusal,
        addChannels = { container.youtubeRepository.addChannels(profile, it) },
        advertiser = container.shareAdvertiser,
        identity = {
            withContext(Dispatchers.IO) { ShareIdentity(shareServiceName(container.deviceName()), container.shareIdentity.id()) }
        },
    )
    return SettingsActions(
        setUnit = { unit -> scope.launch { container.settingsStore.setUnit(unit) } },
        setLocation = { place -> scope.launch { container.settingsStore.setLocation(place) } },
        setAutoUiScale = { on -> scope.launch { container.settingsStore.setAutoUiScale(on) } },
        setAutoScreenSize = { on -> scope.launch { container.settingsStore.setAutoScreenSize(on) } },
        setUiScale = { percent -> scope.launch { container.settingsStore.setUiScale(percent) } },
        setScreenSize = { percent -> scope.launch { container.settingsStore.setScreenSize(percent) } },
        setInterfaceStyle = { style -> scope.launch { container.settingsStore.setInterfaceStyle(style) } },
        setColorMode = { mode -> scope.launch { container.settingsStore.setColorMode(mode) } },
        setFeaturedRow = { enabled -> scope.launch { container.settingsStore.setFeaturedRow(enabled) } },
        setLowEffects = { on -> scope.launch { container.settingsStore.setLowEffects(on) } },
        setUiSounds = { on -> scope.launch { container.settingsStore.setUiSounds(on) } },
        setRecentPortraits = { on -> scope.launch { container.settingsStore.setRecentPortraits(on) } },
        setNavigationSounds = { on -> scope.launch { container.settingsStore.setNavigationSounds(on) } },
        setAppsOrder = { order -> scope.launch { container.settingsStore.setAppsOrder(order) } },
        health = container.healthActions(profile),
        homeAssistant = HomeAssistantActions(
            address = container.homeAssistant.address,
            connect = container.homeAssistant::connect,
            disconnect = container.homeAssistant::disconnect,
        ),
        frigate = container.frigateActions(),
        music = MusicActions(
            address = container.music.address,
            connect = container.music::connect,
            disconnect = container.music::disconnect,
        ),
        notifications = NotificationActions(
            access = container.notificationAccess.enabled,
            openAccess = { hooks.openSettings(container.notificationAccess.settingsIntent()) },
            setShowToasts = { on -> scope.launch { container.settingsStore.setShowToasts(on) } },
            setFamily = { family, on -> scope.launch { container.settingsStore.setNoticeFamily(family, on) } },
        ),
        searchPlaces = container.weatherClient::searchPlaces,
        unhide = { entry -> scope.launch { container.unhide(profile, entry.packageName) } },
        homeRows = HomeRowsActions(
            rows = container.homeRows.observe(profile),
            update = { change -> savePreference("Home rows") { container.homeRows.update(profile, change) } },
        ),
        launchSettings = hooks.openSettings,
        homeKeyConnected = container.homeKeyConnected,
        openMenu = hooks.openMenu,
        plex = PlexActions(
            state = container.plexSignIn.state,
            status = container.plexRepository.status,
            serverName = container.plexAccount.map { it?.server?.name },
            start = container.plexSignIn::start,
            cancel = container.plexSignIn::cancel,
            choose = container.plexSignIn::choose,
            signOut = container::signOutOfPlex,
            setBuiltInPlayer = { on -> savePreference("Plex") { container.settingsStore.setBuiltInPlexPlayer(on) } },
            setLiveTv = { on -> savePreference("Live TV") { container.settingsStore.setLiveTv(on) } },
            setLiveFree = { on -> savePreference("Live TV") { container.settingsStore.setLiveFree(on) } },
            setLiveTuner = { on -> savePreference("Live TV") { container.settingsStore.setLiveTuner(on) } },
            setLiveChangeOnRest = { on -> savePreference("Live TV") { container.settingsStore.setLiveChangeOnRest(on) } },
            checkTuner = { container.tunerStatus(profile) },
        ),
        steam = SteamActions(
            status = container.steamRepository.status(profile),
            keySet = container.secretStore.steamApiKey.map { it != null },
            steamId = container.settingsStore.settings.map { it.steamIds[profile.value] },
            saveKey = { text -> container.saveSteamKey(profile, text) },
            saveSteamId = { text -> container.saveSteamId(profile, text) },
            clearKey = container::clearSteamKey,
        ),
        grid = GridActions(container.gridEnabled, container.steamGridDb.rejected, container::setGridKey),
        moonlight = MoonlightActions(
            config = container.gameHost.config,
            savedHosts = container.pairingStore.savedHosts,
            paired = container.pairingStore.pairing.map { it != null },
            pairing = container.pairingFlow.state,
            moonlightInstalled = { container.packageCheck.installed(MOONLIGHT_PACKAGE) },
            setAddress = container::setGamingPcAddress,
            start = container.pairingFlow::start,
            cancel = container.pairingFlow::cancel,
            forget = { container.pairingFlow.forget() },
            streaming = container.settingsStore.settings.map { it.streaming }.distinctUntilChanged(),
            setStreaming = { change -> scope.launch { container.settingsStore.updateStreaming(change) } },
            tenBitCodecs = ::tenBitCodecs,
        ),
        youtube = YouTubeActions(
            status = container.youtubeRepository.status(profile),
            channels = container.youtubeRepository.channels(profile),
            addChannel = { text -> container.addYouTubeChannel(profile, text) },
            removeChannel = { id -> container.removeYouTubeChannel(profile, id) },
            refresh = { container.refreshYouTubeNow(profile) },
            youtubeInstalled = { container.packageCheck.installed(YOUTUBE_TV_PACKAGE) },
            tv = YouTubeTvActions(
                recommendations = container.youtubeListings.enabled(profile),
                setRecommendations = { on -> saveYouTubePreference { container.youtubeListings.setEnabled(profile, on) } },
                history = container.youtubeHistory.observe(profile),
                watchNext = container.youtubeWatchNext.enabled(profile),
                setWatchNext = { on -> saveYouTubePreference { container.youtubeWatchNext.setEnabled(profile, on) } },
                setHistory = { on -> saveYouTubePreference { container.setYouTubeHistory(profile, on) } },
                setLookupEnabled = { on -> saveYouTubePreference { container.youtubeHistory.setLookupEnabled(profile, on) } },
                clearHistory = { saveYouTubePreference { container.clearYouTubeHistory(profile) } },
                notificationAccess = container.notificationAccess.enabled,
                openNotificationAccess = { hooks.openSettings(container.notificationAccess.settingsIntent()) },
                openSettings = hooks.openSettings,
            ),
            share = share,
            account = YouTubeAccountActions(
                clientSet = container.secretStore.youtubeClient.map { it != null },
                saveClient = container::saveYouTubeClient,
                clearClient = container::clearYouTubeClient,
                account = container.secretStore.youtubeAccounts.map { it[profile.value] },
                syncedCount = container.settingsStore.settings.map { it.youtubeAccountChannels[profile.value].orEmpty().size },
                signIn = container.youtubeSignIn.state,
                start = { container.youtubeSignIn.start(profile) },
                cancel = container.youtubeSignIn::cancel,
                syncNow = { container.syncYouTubeNow(profile) },
                signOut = { container.signOutOfYouTube(profile) },
                peerSignOut = {
                    if (!container.hasUsedPeerSync()) null else {
                        PeerSignOut(container.pairedTvs.linkedTvNames(profile)) { expected ->
                            container.appScope.launch {
                                val result = try {
                                    container.signOutYouTubeEverywhere(profile, expected)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    "Couldn't finish signing out. Check this TV’s saved account and try again."
                                }
                                hooks.showMessage(result)
                            }
                        }
                    }
                },
            ),
        ),
        profiles = container.profilesActions(profile, hooks, scope),
        updates = container.updateActions(hooks),
        backup = BackupActions(
            folderPath = container.backupManager.folderPath,
            export = { includeSecrets -> container.backupManager.exportToFolder(includeSecrets).name },
            list = container.backupManager::listBackups,
            preview = imports::previewFile,
            import = imports::restore,
            showMessage = hooks.showMessage,
            share = share,
            copy = CopyFromTvActions(
                findTvs = { flow { emitAll(container.tvFinder.find(container.shareIdentity.id())) }.flowOn(Dispatchers.IO) },
                download = container.copyFromTv::download,
                preview = imports::preview,
                import = imports::restore,
                showMessage = hooks.showMessage,
            ),
        ),
    )
}

internal fun AppContainer.updateActions(hooks: SettingsHooks): UpdateActions =
    if (isSystemUser(context)) ownerUpdateActions(hooks) else UpdateActions.Unavailable

private fun AppContainer.ownerUpdateActions(hooks: SettingsHooks): UpdateActions {
    val repository = updates
    return UpdateActions(
        state = repository.state,
        prefs = updatePrefs,
        installAccess = installAccess.granted,
        checkNow = { UpdateWorker.checkNow(context, manual = true) },
        apply = { repository.apply(onTv = true) },
        applyFromPhone = { repository.apply(onTv = false) },
        restartNow = repository::restartNow,
        setChannel = repository::setChannel,
        setInterval = repository::setInterval,
        setAutoInstall = repository::setAutoInstall,
        setAutoRestart = repository::setAutoRestart,
        autoRestart = repository.autoRestart,
        dismissError = repository::dismissError,
        openInstallAccess = { hooks.openSettings(installAccess.settingsIntent()) },
        mainUser = true,
    )
}

internal fun AppContainer.profilesActions(profile: ProfileId, hooks: SettingsHooks, scope: CoroutineScope): ProfilesActions {
    val repository = profileRepository
    val store = settingsStore
    val linker = plexHomeLinker
    val users = managedUsers
    return ProfilesActions(
        kidsSession = if (profile == OWNER_SEED.id && !users.secondary) profileSession else null,
        installed = appRepository.apps,
        activity = activityActions(profile, scope, hooks.showMessage),
        androidUsers = if (hooks.restartUi != null && (users.primary || users.linked.value.isNotEmpty())) AndroidProfileActions(
            linked = users.linked,
            create = { person ->
                check(profileSession.current() == OWNER_SEED.id)
                check(store.profiles.first().any { it.id == person.id })
                check(profileSession.kids(person.id).first() == null)
                users.create(person)
            },
            remove = { id ->
                check(profileSession.current() == OWNER_SEED.id)
                users.remove(id)
            },
            release = {
                users.release()
                hooks.restartUi()
            },
        ) else null,
        returnToPicker = hooks.returnToPicker,
        managedSecondary = users.secondary,
        profiles = store.profiles,
        active = profile,
        add = repository::add,
        rename = repository::rename,
        setAvatar = { id, art -> scope.launch { repository.setAvatar(id, art) } },
        setAccent = { id, color -> scope.launch { repository.setAccent(id, color) } },
        setPin = repository::setPin,
        removePin = { id ->
            scope.launch {
                if (id == OWNER_SEED.id && profileSession.hasKids()) hooks.showMessage("Turn off Kids profiles first.")
                else repository.removePin(id)
            }
        },
        remove = { id ->
            scope.launch {
                if (users.secondary) repository.remove(id) else pairedTvs.deletePerson(id) { repository.remove(id) }
            }
        },
        checkPin = pinGate::check,
        pickerRule = store.settings.map { it.pickerRule },
        setPickerRule = { rule -> scope.launch { store.setPickerRule(rule) } },
        plexUsers = linker::users,
        linkPlex = linker::link,
        unlinkPlex = { id -> scope.launch { linker.unlink(id) } },
        openAddOnStart = hooks.openAddOnStart,
        locks = store.settings.map { it.locks }.distinctUntilChanged(),
        setAreaLocked = { area, locked -> scope.launch { store.setAreaLocked(area, locked) } },
        setCanChangeSettings = { id, allowed -> scope.launch { store.setCanChangeSettings(id, allowed) } },
        setCanViewCameras = { id, allowed -> scope.launch { store.setCanViewCameras(id, allowed) } },
        setCanWatchLive = { id, allowed -> scope.launch { store.setCanWatchLive(id, allowed) } },
        pairedTvs = { id -> if (users.secondary) emptyList() else pairedTvs.linkedTvNames(id) },
    )
}

private fun AppContainer.frigateActions(): FrigateActions {
    if (managedUsers.secondary) return FrigateActions(mainUser = false)
    return FrigateActions(
        details = frigate.details,
        connect = frigate::connect,
        disconnect = frigate::disconnect,
        cameras = { frigate.session.value?.cameras().orEmpty() },
        setOverview = frigate::setOverview,
    )
}

fun AppContainer.hiddenApps(profile: ProfileId): Flow<List<HiddenApp>> = combine(
    database.appPrefDao().observe(profile.value),
    appRepository.apps,
) { prefs, apps ->
    val byPackage = apps.orEmpty().associateBy { it.packageName }
    prefs.filter { it.hidden }.map { HiddenApp(it.packageName, byPackage[it.packageName]) }
        .sortedBy { it.label.lowercase() }
}

suspend fun AppContainer.unhide(profile: ProfileId, packageName: String) {
    val dao = database.appPrefDao()
    val prefs = dao.observe(profile.value).first()
    dao.upsertAll(setHidden(prefs, packageName, hidden = false, profile.value))
}
