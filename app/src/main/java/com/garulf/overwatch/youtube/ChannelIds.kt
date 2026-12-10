package com.garulf.overwatch.youtube

const val MAX_CHANNELS = 200

fun channelCountLabel(count: Int): String = if (count == 1) "1 channel" else "$count channels"

@JvmInline
value class ChannelId(val value: String)

data class ChannelSeed(val id: ChannelId, val title: String?)

data class ChannelParse(val seeds: List<ChannelSeed>, val handles: Int, val unreadable: Int)

private const val ID_PATTERN = "UC[0-9A-Za-z_-]{22}"
private val bareId = Regex("^$ID_PATTERN$")
private val embeddedId = Regex("(?<![0-9A-Za-z_-])$ID_PATTERN(?![0-9A-Za-z_-])")
private val schemePrefix = Regex("^(?:https?://)?", RegexOption.IGNORE_CASE)
private val youtubeHosts = setOf("youtube.com", "www.youtube.com", "m.youtube.com")

private fun youtubePathSegments(text: String): List<String>? {
    val rest = text.trim().replace(schemePrefix, "").substringBefore('#').substringBefore('?')
    val host = rest.substringBefore('/').lowercase()
    if (host !in youtubeHosts || !rest.contains('/')) return null
    return rest.substringAfter('/').split('/')
}

fun parseChannelId(text: String): ChannelId? {
    val trimmed = text.trim()
    if (bareId.matches(trimmed)) return ChannelId(trimmed)
    val segments = youtubePathSegments(trimmed) ?: return null
    if (segments.size < 2 || segments[0] != "channel") return null
    return segments[1].takeIf { bareId.matches(it) }?.let(::ChannelId)
}

fun looksLikeHandle(text: String): Boolean {
    val trimmed = text.trim()
    if (trimmed.startsWith("@")) return true
    return youtubePathSegments(trimmed)?.firstOrNull()?.startsWith("@") == true
}

fun ChannelId.uploadsPlaylistId(): String = "UULF" + value.drop(2)

internal fun sanitizeChannels(ids: List<String>): List<String> =
    ids.mapNotNull { parseChannelId(it)?.value }.distinct().take(MAX_CHANNELS)

fun parseChannelList(text: String): ChannelParse {
    val seeds = LinkedHashMap<ChannelId, ChannelSeed>()
    var handles = 0
    var unreadable = 0
    text.removePrefix("\uFEFF").split(Regex("\r?\n")).forEach { raw ->
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("channel id", ignoreCase = true)) return@forEach
        val seed = seedFromCsv(line) ?: embeddedId.find(line)?.let { ChannelSeed(ChannelId(it.value), null) }
        when {
            seed != null -> seeds.putIfAbsent(seed.id, seed)
            looksLikeHandle(line) -> handles++
            else -> unreadable++
        }
    }
    return ChannelParse(seeds.values.toList(), handles, unreadable)
}

private fun seedFromCsv(line: String): ChannelSeed? {
    val fields = splitCsvLine(line)
    if (fields.size < 3) return null
    val id = parseChannelId(fields[0]) ?: return null
    return ChannelSeed(id, fields[2].trim().ifEmpty { null })
}

internal fun splitCsvLine(line: String): List<String> {
    val fields = mutableListOf<String>()
    val current = StringBuilder()
    var quoted = false
    var i = 0
    while (i < line.length) {
        val c = line[i]
        when {
            quoted && c == '"' && line.getOrNull(i + 1) == '"' -> { current.append('"'); i++ }
            c == '"' -> quoted = !quoted
            c == ',' && !quoted -> { fields.add(current.toString()); current.clear() }
            else -> current.append(c)
        }
        i++
    }
    fields.add(current.toString())
    return fields
}
