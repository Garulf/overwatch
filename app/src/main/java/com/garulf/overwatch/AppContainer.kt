package com.garulf.overwatch

import android.content.Context
import coil3.ImageLoader
import com.garulf.overwatch.apps.AppArtFetcher
import com.garulf.overwatch.apps.AppArtKeyer
import com.garulf.overwatch.apps.AppRepository
import com.garulf.overwatch.apps.PackageManagerAppSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AppContainer(val context: Context) {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val appRepository = AppRepository(
        source = PackageManagerAppSource(context),
        scope = applicationScope,
        io = Dispatchers.IO,
    )

    val imageLoader: ImageLoader = ImageLoader.Builder(context)
        .components {
            add(AppArtKeyer())
            add(AppArtFetcher.Factory(context))
        }
        .build()
}
