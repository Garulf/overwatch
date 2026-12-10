package com.garulf.overwatch.youtube

import coil3.ImageLoader
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.key.Keyer
import coil3.request.Options
import com.garulf.overwatch.apps.ArtSize
import com.garulf.overwatch.ui.art.DecodeSized
import com.garulf.overwatch.ui.art.firstServed

const val YTIMG_BASE = "https://i.ytimg.com/"

enum class ThumbKind(val decode: ArtSize, val files: List<String>) {
    CARD(ArtSize(400, 300), listOf("hqdefault.jpg", "mqdefault.jpg")),
    WIDE(ArtSize(774, 436), listOf("maxresdefault.jpg", "hqdefault.jpg")),
}

data class YouTubeThumb(val videoId: String, val kind: ThumbKind) : DecodeSized {
    override val decodeSize: ArtSize get() = kind.decode
}

fun thumbCandidates(thumb: YouTubeThumb, base: String = YTIMG_BASE): List<String> =
    thumb.kind.files.map { "${base}vi/${thumb.videoId}/$it" }

class YouTubeThumbKeyer : Keyer<YouTubeThumb> {
    override fun key(data: YouTubeThumb, options: Options) = "yt-thumb:${data.videoId}:${data.kind}"
}

class YouTubeThumbFetcher(
    private val thumb: YouTubeThumb,
    private val base: String,
    private val options: Options,
    private val imageLoader: ImageLoader,
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val attempt = firstServed(thumbCandidates(thumb, base), options, imageLoader)
        return attempt.result ?: throw attempt.notFound ?: NoSuchElementException("No thumbnail for ${thumb.videoId}")
    }

    class Factory(private val base: String = YTIMG_BASE) : Fetcher.Factory<YouTubeThumb> {
        override fun create(data: YouTubeThumb, options: Options, imageLoader: ImageLoader): Fetcher =
            YouTubeThumbFetcher(data, base, options, imageLoader)
    }
}
