package com.garulf.overwatch.gamestream

import com.garulf.overwatch.xml.XmlRejectedException
import com.garulf.overwatch.xml.parseSafeXml
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.IOException

private const val DEFAULT_HTTPS_PORT = 47984
private const val OK = 200
private const val NO_MAC = "00:00:00:00:00:00"
private const val NO_GAME = "0"

data class ServerInfo(
    val hostname: String,
    val uniqueId: String,
    val appVersion: String,
    val httpsPort: Int,
    val mac: String?,
    val paired: Boolean,
    val currentGame: String?,
    val gfeVersion: String? = null,
    val codecModeSupport: Long = 0,
)

val ServerInfo.majorVersion: Int get() = appVersion.substringBefore('.').toIntOrNull() ?: 0

data class HostApp(val appId: String, val title: String, val hdr: Boolean)

data class PairResponse(val paired: Boolean, val fields: Map<String, String>)

class GameStreamStatusException(val code: Int) : IOException("GameStream host answered status $code")

class GameStreamParseException(cause: Throwable) : IOException("Unreadable GameStream response", cause)

fun parseServerInfo(xml: String): ServerInfo {
    val fields = parseRoot(xml).fields()
    val game = fields["currentgame"]?.takeIf { it.isNotEmpty() && it != NO_GAME }
    return ServerInfo(
        hostname = fields["hostname"].orEmpty(),
        uniqueId = fields["uniqueid"].orEmpty(),
        appVersion = fields["appversion"].orEmpty(),
        httpsPort = fields["HttpsPort"]?.toIntOrNull() ?: DEFAULT_HTTPS_PORT,
        mac = fields["mac"]?.takeIf { it.isNotEmpty() && it != NO_MAC },
        paired = fields["PairStatus"] == "1",
        currentGame = game,
        gfeVersion = fields["GfeVersion"]?.takeIf { it.isNotEmpty() },
        codecModeSupport = fields["ServerCodecModeSupport"]?.toLongOrNull() ?: 0,
    )
}

fun parseAppList(xml: String): List<HostApp> =
    parseRoot(xml).children("App").map { app ->
        val fields = app.fields()
        HostApp(
            appId = fields["ID"].orEmpty(),
            title = fields["AppTitle"].orEmpty(),
            hdr = fields["IsHdrSupported"] == "1",
        )
    }

fun parsePair(xml: String): PairResponse {
    val fields = parseRoot(xml).fields()
    return PairResponse(paired = fields["paired"] == "1", fields = fields)
}

/** The RTSP session URL from a `launch` or `resume` answer, or null when the host refused to start it. */
fun parseLaunch(xml: String, verb: String): LaunchAnswer {
    val fields = parseRoot(xml).fields()
    val started = fields[if (verb == "resume") "resume" else "gamesession"].let { it != null && it != "0" }
    return LaunchAnswer(started, fields["sessionUrl0"]?.takeIf { it.isNotEmpty() })
}

data class LaunchAnswer(val started: Boolean, val sessionUrl: String?)

fun parseCancel(xml: String): Boolean = parseRoot(xml).fields()["cancel"] == "1"

private fun parseRoot(xml: String): Element {
    val root = try {
        parseSafeXml(xml).documentElement
    } catch (e: XmlRejectedException) {
        throw GameStreamParseException(e)
    }
    val code = root.getAttribute("status_code").toIntOrNull() ?: throw GameStreamParseException(IllegalStateException("no status_code"))
    if (code != OK) throw GameStreamStatusException(code)
    return root
}

private fun Element.children(name: String): List<Element> =
    (0 until childNodes.length).map { childNodes.item(it) }
        .filter { it.nodeType == Node.ELEMENT_NODE && it.nodeName == name }
        .map { it as Element }

private fun Element.fields(): Map<String, String> =
    (0 until childNodes.length).map { childNodes.item(it) }
        .filter { it.nodeType == Node.ELEMENT_NODE }
        .associate { it.nodeName to it.textContent.trim() }
