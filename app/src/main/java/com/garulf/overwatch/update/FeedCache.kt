package com.garulf.overwatch.update

import java.io.File

data class Cached(val etag: String, val body: String)

class FeedCache(private val dir: File) {
    fun get(key: String): Cached? {
        val file = fileFor(key)
        if (!file.isFile) return null
        val text = runCatching { file.readText() }.getOrNull() ?: return null
        val split = text.indexOf('\n')
        if (split < 0) return null
        return Cached(etag = text.substring(0, split), body = text.substring(split + 1))
    }

    fun put(key: String, etag: String, body: String) {
        require('\n' !in etag) { "etag must be a single line" }
        dir.mkdirs()
        val target = fileFor(key)
        val staging = File(dir, "${target.name}.tmp")
        staging.writeText("$etag\n$body")
        if (!staging.renameTo(target)) {
            target.delete()
            staging.renameTo(target)
        }
    }

    private fun fileFor(key: String): File {
        require(KEY.matches(key)) { "unsupported cache key: $key" }
        return File(dir, "$key.json")
    }

    private companion object {
        val KEY = Regex("[a-z0-9-]+")
    }
}
