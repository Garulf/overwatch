package com.garulf.overwatch.youtube

import com.garulf.overwatch.xml.XmlRejectedException
import com.garulf.overwatch.xml.parseSafeXml
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.IOException
import java.net.URI
import java.time.OffsetDateTime

data class FeedVideo(val videoId: String, val title: String, val publishedAt: Long)

data class ChannelFeed(val channelId: ChannelId, val title: String?, val videos: List<FeedVideo>)

sealed class YouTubeFeedException(message: String) : IOException(message) {
    class NotFound : YouTubeFeedException("YouTube feed not found")
    class Http(val code: Int) : YouTubeFeedException("YouTube answered $code")
    class Unreadable : YouTubeFeedException("Unreadable YouTube feed")
    class TooLarge : YouTubeFeedException("YouTube feed too large")
}

private const val ATOM_NS = "http://www.w3.org/2005/Atom"
private const val YT_NS = "http://www.youtube.com/xml/schemas/2015"
private val videoIdPattern = Regex("^[0-9A-Za-z_-]{11}$")

fun parseFeed(xml: String, channel: ChannelId): ChannelFeed {
    val root = try {
        parseSafeXml(xml, namespaceAware = true).documentElement
    } catch (_: XmlRejectedException) {
        throw YouTubeFeedException.Unreadable()
    }
    if (root.namespaceURI != ATOM_NS || root.localName != "feed") throw YouTubeFeedException.Unreadable()
    val videos = root.children(ATOM_NS, "entry")
        .mapNotNull(::parseEntry)
        .distinctBy { it.videoId }
        .sortedWith(compareByDescending<FeedVideo> { it.publishedAt }.thenBy { it.videoId })
    return ChannelFeed(channel, root.child(ATOM_NS, "author")?.child(ATOM_NS, "name")?.text(), videos)
}

private fun parseEntry(entry: Element): FeedVideo? {
    val id = entry.child(YT_NS, "videoId")?.text()?.takeIf { videoIdPattern.matches(it) } ?: return null
    val published = entry.child(ATOM_NS, "published")?.text()?.let(::parseTime) ?: return null
    if (entry.isShort()) return null
    val title = entry.child(ATOM_NS, "title")?.text().orEmpty().ifBlank { id }
    return FeedVideo(id, title, published)
}

private fun parseTime(text: String): Long? =
    try {
        OffsetDateTime.parse(text).toInstant().toEpochMilli()
    } catch (_: java.time.format.DateTimeParseException) {
        null
    }

private fun Element.isShort(): Boolean =
    children(ATOM_NS, "link")
        .filter { it.getAttribute("rel") == "alternate" }
        .any { pathOf(it.getAttribute("href"))?.startsWith("/shorts/") == true }

private fun pathOf(href: String): String? =
    try {
        URI(href).path
    } catch (_: java.net.URISyntaxException) {
        null
    }

private fun Element.children(ns: String, name: String): List<Element> =
    (0 until childNodes.length).map { childNodes.item(it) }
        .filter { it.nodeType == Node.ELEMENT_NODE && it.namespaceURI == ns && it.localName == name }
        .map { it as Element }

private fun Element.child(ns: String, name: String): Element? = children(ns, name).firstOrNull()

private fun Element.text(): String = textContent.trim()
