package com.garulf.overwatch.manifest

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element

private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
private val EVERY_DOMAIN = setOf(
    "root", "file", "database", "sharedpref", "external",
    "device_root", "device_file", "device_database", "device_sharedpref",
)

class PlatformConfigTest {
    private fun parse(path: String): Document =
        DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(File("src/main/$path"))

    private fun Element.children(tag: String): List<Element> =
        (0 until childNodes.length).map { childNodes.item(it) }.filterIsInstance<Element>().filter { it.tagName == tag }

    private fun excludedDomains(section: Element): Set<String> =
        section.children("exclude").filter { it.getAttribute("path") == "." }.map { it.getAttribute("domain") }.toSet()

    @Test
    fun manifestPointsAtTheBackupRules() {
        val application = parse("AndroidManifest.xml").getElementsByTagName("application").item(0) as Element
        assertEquals("false", application.getAttributeNS(ANDROID_NS, "allowBackup"))
        assertEquals("@xml/data_extraction_rules", application.getAttributeNS(ANDROID_NS, "dataExtractionRules"))
        assertEquals("@xml/backup_rules", application.getAttributeNS(ANDROID_NS, "fullBackupContent"))
    }

    @Test
    fun cloudBackupAndDeviceTransferExcludeEverything() {
        val rules = parse("res/xml/data_extraction_rules.xml").documentElement
        listOf("cloud-backup", "device-transfer").forEach { name ->
            assertEquals(name, EVERY_DOMAIN, excludedDomains(rules.children(name).single()))
        }
    }

    @Test
    fun fullBackupExcludesEverything() {
        assertEquals(EVERY_DOMAIN, excludedDomains(parse("res/xml/backup_rules.xml").documentElement))
    }

    @Test
    fun steamHostsAreHttpsOnly() {
        val config = parse("res/xml/network_security_config.xml").documentElement
        val httpsOnly = config.children("domain-config").single { it.getAttribute("cleartextTrafficPermitted") == "false" }
        val domains = httpsOnly.children("domain").associate { it.textContent.trim() to it.getAttribute("includeSubdomains") }
        assertEquals("true", domains["api.steampowered.com"])
        assertEquals("true", domains["steamstatic.com"])
        assertTrue(domains.containsKey("plex.tv"))
    }

    @Test
    fun googleSignInAndDataApiHostsAreHttpsOnly() {
        val config = parse("res/xml/network_security_config.xml").documentElement
        val httpsOnly = config.children("domain-config").single { it.getAttribute("cleartextTrafficPermitted") == "false" }
        val domains = httpsOnly.children("domain").associate { it.textContent.trim() to it.getAttribute("includeSubdomains") }
        assertEquals("true", domains["googleapis.com"])
    }

    @Test
    fun onlyAndroidCanBindTheScreensaver() {
        val services = parse("AndroidManifest.xml").getElementsByTagName("service")
        val dream = (0 until services.length).map { services.item(it) as Element }
            .single { it.getAttributeNS(ANDROID_NS, "name") == ".ambient.AmbientDreamService" }
        assertEquals("android.permission.BIND_DREAM_SERVICE", dream.getAttributeNS(ANDROID_NS, "permission"))
        assertEquals("true", dream.getAttributeNS(ANDROID_NS, "exported"))
        val filter = dream.children("intent-filter").single()
        assertEquals("android.service.dreams.DreamService", filter.children("action").single().getAttributeNS(ANDROID_NS, "name"))
        assertEquals("android.intent.category.DEFAULT", filter.children("category").single().getAttributeNS(ANDROID_NS, "name"))
    }

    @Test
    fun homeKeyServiceOnlyBindsForTheAccessibilitySystem() {
        val services = parse("AndroidManifest.xml").getElementsByTagName("service")
        val service = (0 until services.length).map { services.item(it) as Element }
            .single { it.getAttributeNS(ANDROID_NS, "name") == ".quick.HomeKeyService" }
        assertEquals("android.permission.BIND_ACCESSIBILITY_SERVICE", service.getAttributeNS(ANDROID_NS, "permission"))
        assertEquals("true", service.getAttributeNS(ANDROID_NS, "exported"))
        val metadata = service.children("meta-data").single { it.getAttributeNS(ANDROID_NS, "name") == "android.accessibilityservice" }
        assertEquals("@xml/home_key_service", metadata.getAttributeNS(ANDROID_NS, "resource"))
        val config = parse("res/xml/home_key_service.xml").documentElement
        assertEquals("true", config.getAttributeNS(ANDROID_NS, "canRequestFilterKeyEvents"))
        assertTrue("flagRequestFilterKeyEvents" in config.getAttributeNS(ANDROID_NS, "accessibilityFlags").split('|'))
    }
}
