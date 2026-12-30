package com.garulf.overwatch.plex.companion

import com.garulf.overwatch.plex.player.BuiltInState

private const val CAPABILITIES = "timeline,playback"
private val METADATA = Regex("/library/metadata/([0-9]{1,19})")

internal data class CompanionIdentity(val id: String, val name: String, val version: String) {
    private val title = "Overwatch (${name.filter { it >= ' ' }.take(80)})"

    fun advertisement(firstLine: String, port: Int) = listOf(
        firstLine,
        "Content-Type: plex/media-player",
        "Name: $title",
        "Port: $port",
        "Product: Overwatch",
        "Protocol: plex",
        "Protocol-Version: 1",
        "Protocol-Capabilities: $CAPABILITIES",
        "Resource-Identifier: $id",
        "Version: $version",
        "Device-Class: stb",
        "", "",
    ).joinToString("\r\n").toByteArray()

    fun resources() = """<MediaContainer size="1"><Player title="${title.xml()}" machineIdentifier="${id.xml()}" """ +
        """product="Overwatch" version="${version.xml()}" platform="Android" deviceClass="stb" """ +
        """protocol="plex" protocolVersion="1" protocolCapabilities="$CAPABILITIES"/></MediaContainer>"""
}

internal sealed interface PlaybackCommand {
    data class Open(val key: String, val offset: Long) : PlaybackCommand
    data class Seek(val offset: Long) : PlaybackCommand
    enum class Action : PlaybackCommand { PLAY, PAUSE, STOP, FORWARD, BACK, NEXT, PREVIOUS }
}

internal fun playbackCommand(path: String, params: Map<String, String>, server: String): PlaybackCommand? {
    if (params["type"]?.let { it != "video" } == true) return null
    val offset = params["offset"]?.toLongOrNull()?.takeIf { it in 0..Int.MAX_VALUE.toLong() }
    return when (path) {
        "/player/playback/playMedia" -> {
            if (params["machineIdentifier"] != server) return null
            val key = METADATA.matchEntire(params["key"].orEmpty())?.groupValues?.get(1) ?: return null
            if (key.toLongOrNull() == null) return null
            if ("offset" in params && offset == null) return null
            PlaybackCommand.Open(key, offset ?: 0L)
        }
        "/player/playback/seekTo" -> PlaybackCommand.Seek(offset ?: return null)
        "/player/playback/play" -> PlaybackCommand.Action.PLAY
        "/player/playback/pause" -> PlaybackCommand.Action.PAUSE
        "/player/playback/stop" -> PlaybackCommand.Action.STOP
        "/player/playback/stepForward" -> PlaybackCommand.Action.FORWARD
        "/player/playback/stepBack" -> PlaybackCommand.Action.BACK
        "/player/playback/skipNext" -> PlaybackCommand.Action.NEXT
        "/player/playback/skipPrevious" -> PlaybackCommand.Action.PREVIOUS
        else -> null
    }
}

internal fun timeline(server: String, state: BuiltInState?, commandId: Long): String = buildString {
    val location = if (state == null) "navigation" else "fullScreenVideo"
    append("""<MediaContainer location="$location" commandID="$commandId">""")
    if (state == null) {
        append("""<Timeline type="video" state="stopped"/>""")
    } else {
        val status = when {
            !state.playing -> "paused"
            state.buffering -> "buffering"
            else -> "playing"
        }
        val key = state.ratingKey.xml()
        append("""<Timeline type="video" state="$status" machineIdentifier="${server.xml()}" """)
        append("""ratingKey="$key" key="/library/metadata/$key" time="${state.positionMs}" """)
        state.durationMs?.let { append("""duration="$it" """) }
        append("""controllable="playPause,stop,seekTo,stepBack,stepForward,skipPrevious"/>""")
    }
    append("""<Timeline type="music" state="stopped"/><Timeline type="photo" state="stopped"/></MediaContainer>""")
}

private fun String.xml() = replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")
