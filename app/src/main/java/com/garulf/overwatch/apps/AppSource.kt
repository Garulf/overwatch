package com.garulf.overwatch.apps

interface AppSource {
    fun query(): List<LaunchableApp>
}
