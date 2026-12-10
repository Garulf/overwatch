package com.garulf.overwatch.ui.art

import coil3.ImageLoader
import coil3.fetch.FetchResult
import coil3.network.HttpException
import coil3.request.Options
import coil3.toUri

class CandidateAttempt(val result: FetchResult?, val notFound: Throwable?)

private const val NOT_FOUND = 404

internal suspend fun firstServed(urls: List<String>, options: Options, imageLoader: ImageLoader): CandidateAttempt {
    var last: Throwable? = null
    for (url in urls) {
        try {
            return CandidateAttempt(fetchUrl(url, options, imageLoader), null)
        } catch (e: HttpException) {
            if (e.response.code != NOT_FOUND) throw e
            last = e
        }
    }
    return CandidateAttempt(null, last)
}

private suspend fun fetchUrl(url: String, options: Options, imageLoader: ImageLoader): FetchResult {
    val (fetcher, _) = imageLoader.components.newFetcher(url.toUri(), options, imageLoader)
        ?: throw IllegalStateException("No network fetcher is registered")
    return fetcher.fetch() ?: throw NoSuchElementException("Empty fetch for $url")
}
