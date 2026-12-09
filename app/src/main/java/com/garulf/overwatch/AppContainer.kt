package com.garulf.overwatch

import android.content.Context
import androidx.room.Room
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
import java.time.Instant
import kotlinx.coroutines.SupervisorJob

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
}
