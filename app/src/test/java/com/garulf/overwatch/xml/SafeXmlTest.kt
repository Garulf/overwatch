package com.garulf.overwatch.xml

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.w3c.dom.DOMImplementation
import org.w3c.dom.Document
import org.xml.sax.EntityResolver
import org.xml.sax.ErrorHandler
import org.xml.sax.InputSource
import javax.xml.parsers.DocumentBuilder
import javax.xml.parsers.DocumentBuilderFactory

class SafeXmlTest {
    @Test
    fun doctypeRejected() {
        val xml = """<!DOCTYPE root [<!ENTITY x "y">]><root>&x;</root>"""
        assertThrows(XmlRejectedException::class.java) { parseSafeXml(xml) }
    }

    @Test
    fun doctypeRejectedBeforeParsing() {
        val xml = """<!doctype html><root/>"""
        val e = assertThrows(XmlRejectedException::class.java) { parseSafeXml(xml) }
        assertEquals("DOCTYPE not allowed", e.message)
    }

    @Test
    fun malformedRejected() {
        assertThrows(XmlRejectedException::class.java) { parseSafeXml("<root><open></root>") }
    }

    @Test
    fun namespaceAwareWhenAsked() {
        val root = parseSafeXml("""<a xmlns="urn:test"/>""", namespaceAware = true).documentElement
        assertEquals("urn:test", root.namespaceURI)
    }

    @Test
    fun plainDocumentParses() {
        assertNotNull(parseSafeXml("<root/>").documentElement)
    }

    private fun factoryThrowing(error: Throwable) = object : DocumentBuilderFactory() {
        override fun newDocumentBuilder() = object : DocumentBuilder() {
            override fun parse(inputSource: InputSource): Document = throw error
            override fun isNamespaceAware() = false
            override fun isValidating() = false
            override fun setEntityResolver(resolver: EntityResolver?) {}
            override fun setErrorHandler(handler: ErrorHandler?) {}
            override fun newDocument(): Document = throw UnsupportedOperationException()
            override fun getDOMImplementation(): DOMImplementation = throw UnsupportedOperationException()
        }
        override fun setAttribute(name: String, value: Any) {}
        override fun getAttribute(name: String): Any = ""
        override fun setFeature(name: String, value: Boolean) {}
        override fun getFeature(name: String) = false
    }

    @Test
    fun runtimeFailureFromTheParserIsRejected() {
        val cause = IllegalStateException("kxml")
        val e = assertThrows(XmlRejectedException::class.java) { parseSafeXml("<root/>", factoryThrowing(cause)) }
        assertEquals(cause, e.cause)
    }

    @Test
    fun domFailureFromTheParserIsRejected() {
        val cause = org.w3c.dom.DOMException(org.w3c.dom.DOMException.SYNTAX_ERR, "bad")
        assertThrows(XmlRejectedException::class.java) { parseSafeXml("<root/>", factoryThrowing(cause)) }
    }
}
