package com.garulf.overwatch.gamestream

import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import okio.Buffer
import okio.FileSystem

data class HostAppArt(val hostId: String, val appId: String)

class HostAppArtKeyer : Keyer<HostAppArt> {
    override fun key(data: HostAppArt, options: Options) = "host-art:${data.hostId}:${data.appId}"
}

class HostAppArtFetcher(
    private val art: HostAppArt,
    private val cachedArt: suspend (hostId: String, appId: String) -> ByteArray?,
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val bytes = cachedArt(art.hostId, art.appId) ?: throw NoSuchElementException("No cached art for host app ${art.appId}")
        return SourceFetchResult(
            source = ImageSource(Buffer().write(bytes), FileSystem.SYSTEM),
            mimeType = "image/png",
            dataSource = DataSource.DISK,
        )
    }

    class Factory(private val cachedArt: suspend (hostId: String, appId: String) -> ByteArray?) : Fetcher.Factory<HostAppArt> {
        override fun create(data: HostAppArt, options: Options, imageLoader: ImageLoader): Fetcher =
            HostAppArtFetcher(data, cachedArt)
    }
}
