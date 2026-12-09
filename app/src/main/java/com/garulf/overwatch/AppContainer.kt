package com.garulf.overwatch

import android.content.Context
import androidx.room.Room
import androidx.datastore.preferences.preferencesDataStore
import coil3.ImageLoader
import coil3.memory.MemoryCache
import com.garulf.overwatch.apps.AppArtFetcher
import com.garulf.overwatch.apps.AppArtKeyer
import com.garulf.overwatch.apps.AppRepository
import com.garulf.overwatch.apps.JsonAppListCache
import com.garulf.overwatch.apps.PackageManagerAppSource
import com.garulf.overwatch.apps.ui.AppsViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import com.garulf.overwatch.backup.BackupFolder
import com.garulf.overwatch.backup.BackupManager
import com.garulf.overwatch.backup.BackupService
import com.garulf.overwatch.data.OverwatchDatabase
import com.garulf.overwatch.home.BackdropArtLoader
import com.garulf.overwatch.home.HomeViewModel
import com.garulf.overwatch.home.networkStatus
import com.garulf.overwatch.profile.DEFAULT_PROFILE
import com.garulf.overwatch.search.SearchViewModel
import com.garulf.overwatch.shelf.AppLauncher
import com.garulf.overwatch.shelf.PackageManagerIntentStarter
import com.garulf.overwatch.settings.DeviceIdentity
import com.garulf.overwatch.settings.SecretStore
import com.garulf.overwatch.settings.SettingsStore
import com.garulf.overwatch.settings.defaultUnitFor
import com.garulf.overwatch.settings.resetOnCorruption
import com.garulf.overwatch.weather.DataStoreForecastCache
import com.garulf.overwatch.weather.OpenMeteoClient
import com.garulf.overwatch.weather.WeatherClient
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.weather.WeatherRefreshWorker
import com.garulf.overwatch.weather.WeatherRepository
import android.os.Build
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import okhttp3.OkHttpClient
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val Context.settingsDataStore by preferencesDataStore(name = "settings", corruptionHandler = resetOnCorruption())
private val Context.secretsDataStore by preferencesDataStore(name = "secrets", corruptionHandler = resetOnCorruption())
private val Context.deviceIdentityDataStore by preferencesDataStore(name = "device_identity", corruptionHandler = resetOnCorruption())
private val Context.weatherCacheDataStore by preferencesDataStore(name = "weather_cache", corruptionHandler = resetOnCorruption())

private const val ART_CACHE_BYTES = 32L * 1024 * 1024

class AppContainer(val context: Context) {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val appRepository = AppRepository(
        source = PackageManagerAppSource(context),
        scope = applicationScope,
        io = Dispatchers.IO,
        cache = JsonAppListCache(File(context.filesDir, "app_list.json")),
    )

    val database: OverwatchDatabase =
        Room.databaseBuilder(context, OverwatchDatabase::class.java, "overwatch.db").build()

    val appLauncher = AppLauncher(
        starter = PackageManagerIntentStarter(context),
        recorder = database.launchDao()::recordLaunch,
        clock = Instant::now,
    )

    val imageLoader: ImageLoader = ImageLoader.Builder(context)
        .components {
            add(AppArtKeyer())
            add(AppArtFetcher.Factory(context))
        }
        .memoryCache { MemoryCache.Builder().maxSizeBytes(ART_CACHE_BYTES).build() }
        .build()

    val settingsStore = SettingsStore(
        dataStore = context.settingsDataStore,
        defaultUnit = defaultUnitFor(Locale.getDefault()),
    )

    val secretStore = SecretStore(context.secretsDataStore)

    val deviceIdentity = DeviceIdentity(context.deviceIdentityDataStore)

    private val deviceName = { Build.MODEL ?: "tv" }

    val backupManager by lazy {
        BackupManager(
            service = BackupService(settingsStore, secretStore, database.appPrefDao(), deviceName, Instant::now),
            folder = BackupFolder(
                dir = context.getExternalFilesDir("backups") ?: File(context.filesDir, "backups"),
                clock = Instant::now,
                zone = ZoneId.systemDefault(),
            ),
            deviceName = deviceName,
        )
    }

    private val httpClient by lazy { OkHttpClient() }

    val weatherClient: WeatherClient = object : WeatherClient {
        private val delegate by lazy { OpenMeteoClient(httpClient, clock = System::currentTimeMillis) }

        override suspend fun forecast(location: GeoLocation, unit: TemperatureUnit) = delegate.forecast(location, unit)

        override suspend fun searchPlaces(query: String) = delegate.searchPlaces(query)
    }

    val weatherRepository = WeatherRepository(
        client = weatherClient,
        settings = settingsStore,
        cache = DataStoreForecastCache(context.weatherCacheDataStore),
        clock = System::currentTimeMillis,
        scope = applicationScope,
    )

    val backdropArtLoader = BackdropArtLoader(context, imageLoader)

    val network by lazy { networkStatus(context, applicationScope) }

    fun startBackgroundWork() {
        applicationScope.launch(Dispatchers.Default) {
            appRepository.watchPackages(context)
            WeatherRefreshWorker.enqueue(context)
        }
    }

    fun appsViewModelFactory() = AppsViewModel.Factory {
        val prefDao = database.appPrefDao()
        AppsViewModel(
            apps = appRepository.apps,
            launchStats = database.launchDao().observe(DEFAULT_PROFILE.value),
            appPrefs = prefDao.observe(DEFAULT_PROFILE.value),
            storedOrder = settingsStore.settings.map { it.appsOrder },
            saveOrder = settingsStore::setAppsOrder,
            savePrefs = prefDao::upsertAll,
            launchApp = { appLauncher.launch(it, DEFAULT_PROFILE) },
        )
    }

    fun searchViewModelFactory() = SearchViewModel.Factory {
        SearchViewModel(
            apps = appRepository.apps,
            launchApp = { appLauncher.launch(it, DEFAULT_PROFILE) },
        )
    }

    fun homeViewModelFactory() = HomeViewModel.Factory {
        HomeViewModel(
            apps = appRepository.apps,
            launchStats = database.launchDao().observe(DEFAULT_PROFILE.value),
            appPrefs = database.appPrefDao().observe(DEFAULT_PROFILE.value),
            weather = weatherRepository.state,
            lowEffects = settingsStore.settings.map { it.lowEffects },
            launchApp = { appLauncher.launch(it, DEFAULT_PROFILE) },
            refreshWeather = { weatherRepository.refreshIfStale() },
            refreshApps = appRepository::refresh,
        )
    }
}
