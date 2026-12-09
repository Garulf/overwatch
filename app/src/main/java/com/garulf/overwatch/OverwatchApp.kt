package com.garulf.overwatch

import android.app.Application
import com.garulf.overwatch.weather.WeatherRefreshWorker

class OverwatchApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.appRepository.watchPackages(this)
        container.appRepository.refresh()
        WeatherRefreshWorker.enqueue(this)
    }
}
