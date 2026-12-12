package com.garulf.overwatch

import android.app.Application

class OverwatchApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.appRepository.refresh()
        container.loadUiSounds()
        container.screenWatch.register(this)
        container.startBackgroundWork()
    }
}
