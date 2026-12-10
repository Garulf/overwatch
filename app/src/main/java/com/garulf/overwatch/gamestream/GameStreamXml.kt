package com.garulf.overwatch.gamestream

import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import java.io.IOException
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.parsers.ParserConfigurationException

private const val DEFAULT_HTTPS_PORT = 47984
private const val OK = 200
private const val NO_MAC = "00:00:00:00:00:00"
private const val NO_GAME = "0"
private const val BUSY_SUFFIX = "_BUSY"

data class ServerInfo(
    val hostname: String,
    val uniqueId: String,
    val appVersion: String,
    val httpsPort: Int,
    val mac: String?,
    val localIp: String?,
    val paired: Boolean,
    val currentGame: String?,
    val busy: Boolean,
)

val ServerInfo.majorVersion: Int get() = appVersion.substringBefore('.').toIntOrNull() ?: 0

data class HostApp(val appId: String, val title: String, val hdr: Boolean)

data class PairResponse(val paired: Boolean, val fields: Map<String, String>)

class GameStreamStatusException(val code: Int) : IOException("GameStream host answered status $code")

class GameStreamParseException(cause: Throwable) : IOException("Unreadable GameStream response", cause)

fun parseServerInfo(xml: String): ServerInfo {
    val fields = parseRoot(xml).fields()
    val state = fields["state"].orEmpty()
    val game = fields["currentgame"]?.takeIf { it.isNotEmpty() && it != NO_GAME }
    return ServerInfo(
        hostname = fields["hostname"].orEmpty(),
        uniqueId = fields["uniqueid"].orEmpty(),
        appVersion = fields["appversion"].orEmpty(),
        httpsPort = fields["HttpsPort"]?.toIntOrNull() ?: DEFAULT_HTTPS_PORT,
        mac = fields["mac"]?.takeIf { it.isNotEmpty() && it != NO_MAC },
        localIp = fields["LocalIP"]?.takeIf { it.isNotEmpty() },
        paired = fields["PairStatus"] == "1",
        currentGame = game,
        busy = state.endsWith(BUSY_SUFFIX),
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

private fun parseRoot(xml: String): Element {
    val root = try {
        val document = newBuilderFactory().newDocumentBuilder().parse(InputSource(StringReader(xml)))
        if (document.doctype != null) throw GameStreamParseException(IllegalStateException("doctype not allowed"))
        document.documentElement
    } catch (e: SAXException) {
        throw GameStreamParseException(e)
    } catch (e: ParserConfigurationException) {
        throw GameStreamParseException(e)
    }
    val code = root.getAttribute("status_code").toIntOrNull() ?: throw GameStreamParseException(IllegalStateException("no status_code"))
    if (code != OK) throw GameStreamStatusException(code)
    return root
}

private fun newBuilderFactory(): DocumentBuilderFactory = DocumentBuilderFactory.newInstance().apply {
    isExpandEntityReferences = false
    try {
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    } catch (_: ParserConfigurationException) {
    }
}

private fun Element.children(name: String): List<Element> =
    (0 until childNodes.length).map { childNodes.item(it) }
        .filter { it.nodeType == Node.ELEMENT_NODE && it.nodeName == name }
        .map { it as Element }

private fun Element.fields(): Map<String, String> =
    (0 until childNodes.length).map { childNodes.item(it) }
        .filter { it.nodeType == Node.ELEMENT_NODE }
        .associate { it.nodeName to it.textContent.trim() }
