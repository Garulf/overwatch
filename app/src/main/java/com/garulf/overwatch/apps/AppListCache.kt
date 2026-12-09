package com.garulf.overwatch.apps

import java.io.File
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

interface AppListCache {
    fun read(): List<LaunchableApp>?
    fun write(apps: List<LaunchableApp>)
}

object NoAppListCache : AppListCache {
    override fun read(): List<LaunchableApp>? = null
    override fun write(apps: List<LaunchableApp>) = Unit
}

class JsonAppListCache(private val file: File) : AppListCache {
    private val serializer = ListSerializer(LaunchableApp.serializer())

    override fun read(): List<LaunchableApp>? =
        runCatching { Json.decodeFromString(serializer, file.readText()) }.getOrNull()

    override fun write(apps: List<LaunchableApp>) {
        runCatching {
            val temp = File(file.parentFile, file.name + ".tmp")
            temp.writeText(Json.encodeToString(serializer, apps))
            temp.renameTo(file)
        }
    }
}
