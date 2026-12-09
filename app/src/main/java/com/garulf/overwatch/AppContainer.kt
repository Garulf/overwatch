package com.garulf.overwatch

import android.content.Context
import androidx.room.Room
import androidx.datastore.preferences.preferencesDataStore
import coil3.ImageLoader
import com.garulf.overwatch.apps.AppArtFetcher
import com.garulf.overwatch.apps.AppArtKeyer
import com.garulf.overwatch.apps.AppRepository
import com.garulf.overwatch.apps.PackageManagerAppSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import com.garulf.overwatch.data.OverwatchDatabase
import com.garulf.overwatch.shelf.AppLauncher
import com.garulf.overwatch.shelf.PackageManagerIntentStarter
import com.garulf.overwatch.settings.SettingsStore
import com.garulf.overwatch.settings.defaultUnitFor
import com.garulf.overwatch.weather.DataStoreForecastCache
import com.garulf.overwatch.weather.OpenMeteoClient
import com.garulf.overwatch.weather.WeatherClient
import com.garulf.overwatch.weather.WeatherRepository
import java.time.Instant
import java.util.Locale
import okhttp3.OkHttpClient
import kotlinx.coroutines.SupervisorJob

private val Context.settingsDataStore by preferencesDataStore(name = "settings")
private val Context.weatherCacheDataStore by preferencesDataStore(name = "weather_cache")

class AppContainer(val context: Context) {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val appRepository = AppRepository(
        source = PackageManagerAppSource(context),
        scope = applicationScope,
        io = Dispatchers.IO,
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
        .build()

    val settingsStore = SettingsStore(
        dataStore = context.settingsDataStore,
        defaultUnit = defaultUnitFor(Locale.getDefault()),
    )

    val httpClient = OkHttpClient()

    val weatherClient: WeatherClient = OpenMeteoClient(httpClient, clock = System::currentTimeMillis)

    val weatherRepository = WeatherRepository(
        client = weatherClient,
        settings = settingsStore,
        cache = DataStoreForecastCache(context.weatherCacheDataStore),
        clock = System::currentTimeMillis,
        scope = applicationScope,
    )
}
