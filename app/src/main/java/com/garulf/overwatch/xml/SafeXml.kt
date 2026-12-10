package com.garulf.overwatch.xml

import org.w3c.dom.Document
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import java.io.IOException
import java.util.concurrent.CancellationException
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.parsers.ParserConfigurationException

class XmlRejectedException(message: String, cause: Throwable? = null) : IOException(message, cause)

private val doctypeMarker = Regex("<!DOCTYPE", RegexOption.IGNORE_CASE)

fun parseSafeXml(xml: String, namespaceAware: Boolean = false): Document =
    parseSafeXml(xml, newBuilderFactory(namespaceAware))

internal fun parseSafeXml(xml: String, factory: DocumentBuilderFactory): Document {
    if (doctypeMarker.containsMatchIn(xml)) throw XmlRejectedException("DOCTYPE not allowed")
    try {
        val document = factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
        if (document.doctype != null) throw XmlRejectedException("DOCTYPE not allowed")
        return document
    } catch (e: SAXException) {
        throw XmlRejectedException("Malformed XML", e)
    } catch (e: ParserConfigurationException) {
        throw XmlRejectedException("XML parser unavailable", e)
    } catch (e: CancellationException) {
        throw e
    } catch (e: RuntimeException) {
        throw XmlRejectedException("Malformed XML", e)
    }
}

private fun newBuilderFactory(namespaceAware: Boolean): DocumentBuilderFactory = DocumentBuilderFactory.newInstance().apply {
    isNamespaceAware = namespaceAware
    isExpandEntityReferences = false
    try {
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    } catch (_: ParserConfigurationException) {
    }
}
