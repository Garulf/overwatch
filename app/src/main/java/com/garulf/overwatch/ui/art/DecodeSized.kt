package com.garulf.overwatch.ui.art

import coil3.intercept.Interceptor
import coil3.request.ImageResult
import coil3.size.Size
import com.garulf.overwatch.apps.ArtSize

interface DecodeSized {
    val decodeSize: ArtSize?
}

class DecodeSizeInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val decode = (chain.request.data as? DecodeSized)?.decodeSize ?: return chain.proceed()
        return chain.withSize(Size(decode.width, decode.height)).proceed()
    }
}
