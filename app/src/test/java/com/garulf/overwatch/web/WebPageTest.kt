package com.garulf.overwatch.web

import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.web.registry.Kind
import com.garulf.overwatch.web.registry.buildRegistry
import java.io.File
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebPageTest {
    private val folder = File("src/main/assets/web")
    private val names = listOf("index.html", "app.css", "app.js")

    private fun text(name: String): String {
        val file = File(folder, name)
        assertTrue("${file.absolutePath} is missing", file.isFile)
        return file.readText()
    }

    private val kinds = listOf(
        Kind.Toggle,
        Kind.Choice(emptyList()),
        Kind.Slider(0, 1, 1, null),
        Kind.Text(""),
        Kind.Secret,
        Kind.ListOf(emptyList()),
        Kind.Flow,
        Kind.OnTv,
        Kind.Info,
    ).map { it.type }

    @Test
    fun remoteRendersEachAllowedButtonOnce() {
        val keys = Regex("""data-key="([A-Z_]+)"""").findAll(text("index.html")).map { it.groupValues[1] }.toList()
        assertEquals(phoneButtons.map { it.name }.sorted(), keys.sorted())
    }

    @Test
    fun remoteButtonsHaveAccessibleNames() {
        val buttons = Regex("""<button\b([^>]*data-key="([A-Z_]+)"[^>]*)>(.*?)</button>""", RegexOption.DOT_MATCHES_ALL)
        val controls = buttons.findAll(text("index.html")).toList()
        assertEquals(phoneButtons.size, controls.size)
        for (button in controls) {
            val (attributes, key, contents) = button.destructured
            val label = Regex("""aria-label="([^"]+)"""").find(attributes)?.groupValues?.get(1)
            val visibleText = contents.replace(Regex("<[^>]+>"), "")
            assertTrue("Missing accessible name for $key", !label.isNullOrBlank() || visibleText.isNotBlank())
        }
    }

    @Test
    fun everyKindHasARenderer() {
        val script = text("app.js")
        kinds.forEach { kind ->
            val declared = Regex("""renderers\.$kind\s*=""").containsMatchIn(script) ||
                Regex("""case\s+["']$kind["']""").containsMatchIn(script)
            assertTrue("no renderer for kind $kind", declared)
        }
    }

    @Test
    fun everyFlowHasAScreen() {
        val script = text("app.js")
        val registry = buildRegistry({ flowOf(emptyList()) }, { _, _ -> }, { true }, {})
        registry.entries.filter { it.kind == Kind.Flow }.forEach { entry ->
            assertTrue("no flow for ${entry.id}", script.contains("flows[\"${entry.id}\"]"))
        }
    }

    @Test
    fun everyAvatarCanBePicked() {
        val script = text("app.js")
        AvatarArt.entries.forEach { art ->
            assertTrue("${art.name} is missing from the avatar list", script.contains("\"${art.name}\""))
            assertTrue("${art.label} is missing from the avatar list", script.contains("\"${art.label}\""))
        }
    }

    @Test
    fun pageHasNoExternalScripts() {
        val page = text("index.html")
        val scripts = Regex("""<script\b[^>]*>""").findAll(page).map { it.value }.toList()
        assertEquals(1, scripts.size)
        assertTrue(scripts.single().contains("src=\"/app.js\""))
        assertFalse(Regex("""<link\b[^>]*href="https?:""").containsMatchIn(page))
        names.forEach { name ->
            val found = Regex("""https?://""").find(text(name))
            assertTrue("$name has an external URL: ${found?.value}", found == null)
        }
    }

    @Test
    fun writesSendTheHeader() {
        val script = text("app.js")
        assertTrue(script.contains("\"X-Overwatch\": \"1\""))
        assertTrue(script.contains("credentials: \"same-origin\""))
        assertFalse(script.contains("credentials: \"include\""))
    }

    @Test
    fun secretFieldsCarryTheWifiNote() {
        assertTrue(text("app.js").contains("Sent over your home Wi-Fi without encryption."))
    }

    @Test
    fun noEmDashes() {
        names.forEach { name ->
            assertFalse("$name has an em dash", text(name).contains('—'))
        }
    }
}
