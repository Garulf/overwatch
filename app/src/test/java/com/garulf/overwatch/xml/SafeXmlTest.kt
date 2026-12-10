package com.garulf.overwatch.xml

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Test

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
}
