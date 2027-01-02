package com.garulf.overwatch.plex

const val CAST_CAP = 30
const val CREW_CAP = 4

private const val VIDEO_STREAM = 1
private const val AUDIO_STREAM = 2
private const val PQ_TRANSFER = "smpte2084"
private const val HLG_TRANSFER = "arib-std-b67"

internal fun ItemDto.toRichDetail(): PlexRichDetail {
    val streams = media.firstOrNull()?.parts?.firstOrNull()?.streams.orEmpty()
    return PlexRichDetail(
        tagline = tagline.nonBlank(),
        studio = studio.nonBlank(),
        network = network.nonBlank(),
        contentRating = contentRating.nonBlank(),
        releaseDate = originallyAvailableAt.nonBlank(),
        genres = genres.map { it.tag }.filter { it.isNotBlank() },
        collection = collections.firstOrNull()?.let { PlexTag(it.id?.content, it.tag) },
        cast = roles.toPeople(CAST_CAP),
        directors = directors.toPeople(CREW_CAP),
        writers = writers.toPeople(CREW_CAP),
        ratings = ratingsOf(this),
        video = media.firstOrNull()?.videoBadge(),
        audio = streams.filter { it.streamType == AUDIO_STREAM }.let { audio -> audio.firstOrNull { it.selected } ?: audio.firstOrNull() }
            ?.let { it.displayTitle ?: it.title },
    )
}

private fun String?.nonBlank() = this?.takeIf { it.isNotBlank() }

private fun List<TagDto>.toPeople(cap: Int) =
    filter { it.tag.isNotBlank() }.take(cap).map { PlexPerson(it.id?.content, it.tag, it.role.nonBlank(), it.thumb.nonBlank()) }

private fun ratingsOf(dto: ItemDto): List<PlexRating> {
    if (dto.ratings.isNotEmpty()) {
        return dto.ratings.mapNotNull { plexRating(it.image, it.type == "critic", it.value) }
    }
    return listOfNotNull(
        plexRating(dto.ratingImage, critic = true, dto.rating),
        plexRating(dto.audienceRatingImage, critic = false, dto.audienceRating),
    )
}

internal fun plexRating(image: String?, critic: Boolean, value: Double?): PlexRating? {
    val source = when (image?.substringBefore("://")) {
        "imdb" -> RatingSource.IMDB
        "rottentomatoes" -> RatingSource.ROTTEN_TOMATOES
        "themoviedb" -> RatingSource.TMDB
        else -> return null
    }
    return value?.let { PlexRating(source, critic, it) }
}

/** Ratings as plain text, without the sources' logos: "IMDb 7.9 · RT 94% · Audience 82%". */
fun ratingsText(ratings: List<PlexRating>): String? =
    ratings.map(::ratingText).distinct().joinToString(" · ").ifEmpty { null }

private fun ratingText(rating: PlexRating): String = when (rating.source) {
    RatingSource.IMDB -> "IMDb ${tenths(rating.value)}"
    RatingSource.TMDB -> "TMDB ${tenths(rating.value)}"
    RatingSource.ROTTEN_TOMATOES -> "${if (rating.critic) "RT" else "Audience"} ${Math.round(rating.value * 10)}%"
}

private fun tenths(value: Double) = String.format(java.util.Locale.ROOT, "%.1f", value)

internal fun MediaDto.videoBadge(): String? {
    val resolution = videoResolution
    val video = parts.firstOrNull()?.streams?.firstOrNull { it.streamType == VIDEO_STREAM }
    val size = when (resolution?.lowercase()) {
        null, "" -> null
        "4k" -> "4K"
        "sd" -> "SD"
        else -> if (resolution.all(Char::isDigit)) "${resolution}p" else resolution.uppercase()
    }
    val range = when {
        video?.doviPresent?.content.let { it == "1" || it == "true" } -> "Dolby Vision"
        video?.colorTrc == PQ_TRANSFER -> "HDR10"
        video?.colorTrc == HLG_TRANSFER -> "HLG"
        else -> null
    }
    return listOfNotNull(size, range).joinToString(" · ").ifEmpty { null }
}
