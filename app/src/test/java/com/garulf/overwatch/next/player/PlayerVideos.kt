package com.garulf.overwatch.next.player

import com.garulf.overwatch.plex.ChapterDto
import com.garulf.overwatch.plex.ImageDto
import com.garulf.overwatch.plex.ItemDto
import com.garulf.overwatch.plex.MarkerDto
import com.garulf.overwatch.plex.MediaDto
import com.garulf.overwatch.plex.PartDto
import com.garulf.overwatch.plex.RatingDto
import com.garulf.overwatch.plex.StreamDto
import com.garulf.overwatch.plex.TagDto

internal const val MINUTE = 60_000L

private val media = MediaDto(
    videoResolution = "1080",
    videoCodec = "h264",
    audioCodec = "aac",
    parts = listOf(
        PartDto(
            2, "/library/parts/2/file.mp4",
            streams = listOf(
                StreamDto(11, streamType = 2, displayTitle = "English (AAC 5.1)", selected = true),
                StreamDto(12, streamType = 2, displayTitle = "French (AAC Stereo)"),
                StreamDto(13, streamType = 3, displayTitle = "English (SRT)", key = "/library/streams/13", codec = "srt"),
            ),
        ),
    ),
)

private val chapters = listOf("Cold open" to 0L, "The harbour" to 9L, "Low tide" to 21L, "The signal" to 34L)
    .map { (title, minute) -> ChapterDto(tag = title, startTimeOffset = minute * MINUTE) }

internal val testEpisode = ItemDto(
    "7", "episode", "The Long Watch",
    summary = "A storm cuts the island off, and the keeper finds a light burning in a tower that has stood empty for years.",
    duration = 46 * MINUTE,
    grandparentTitle = "Northern Lights",
    parentIndex = 1,
    index = 3,
    images = listOf(ImageDto("clearLogo", "/logo")),
    media = listOf(media),
    markers = listOf(MarkerDto("intro", 2 * MINUTE, 3 * MINUTE), MarkerDto("credits", 44 * MINUTE, 46 * MINUTE)),
    chapters = chapters,
)

internal val testMovie = ItemDto("8", "movie", "Saltwater", year = 2021, duration = 100 * MINUTE, media = listOf(media))

private val people = listOf("Ada Vale" to "The keeper", "Jonas Reed" to "Skipper", "Mira Holt" to "Tove", "Sam Okoro" to "Radio operator")
    .map { (name, role) -> TagDto(tag = name, role = role) }

internal val testMovieWithDetails = ItemDto(
    "8", "movie", "Saltwater",
    year = 2021, summary = "A keeper waits for a boat.", duration = 100 * MINUTE, media = listOf(media),
    contentRating = "PG-13", originallyAvailableAt = "2021-03-14", roles = people,
    genres = listOf(TagDto(tag = "Drama"), TagDto(tag = "Mystery")), ratings = listOf(RatingDto("imdb://image.rating", "audience", 8.1)),
)
