package com.garulf.overwatch.web.registry

import android.content.Intent
import com.garulf.overwatch.backup.BackupEntry
import com.garulf.overwatch.backup.CopyResult
import com.garulf.overwatch.backup.DecodeResult
import com.garulf.overwatch.backup.ImportResult
import com.garulf.overwatch.backup.share.FoundTv
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.settings.ui.BackupActions
import com.garulf.overwatch.settings.ui.CopyFromTvActions
import com.garulf.overwatch.settings.ui.SettingsActions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupEntriesTest {
    private val exports = mutableListOf<Boolean>()
    private val imports = mutableListOf<String>()
    private val files = mutableListOf(BackupEntry("one.json", 10L, 2048L))
    private val tv = FoundTv("svc", "Bedroom", "10.0.0.9", 8765, null)
    private val copyImports = mutableListOf<DecodeResult>()
    private var codeResult: CopyResult = CopyResult.WrongCode

    private val backup = BackupActions(
        folderPath = "/backups",
        export = { secrets -> exports += secrets; "new.json" },
        list = { files.toList() },
        preview = { DecodeResult.Invalid("bad") },
        import = { name -> imports += name; ImportResult.Applied("undo.json") },
        showMessage = {},
        copy = CopyFromTvActions(
            findTvs = { flowOf(listOf(tv)) },
            download = { _, _ -> codeResult },
            preview = { DecodeResult.Invalid("bad") },
            import = { decoded -> copyImports += decoded; ImportResult.Applied("undo2.json") },
            showMessage = {},
        ),
    )
    private val actions = SettingsActions({}, {}, {}, { emptyList() }, {}, {}, {}, backup = backup)
    private val settings = MutableStateFlow(LauncherSettings(null, TemperatureUnit.CELSIUS, lowEffects = false))
    private val context = EntryContext(OWNER_PROFILE, actions, settings, null)
    private val registry = SettingsRegistry(backupEntries(findWindowMs = 1_000))

    private fun entry(id: String) = registry.entry(id) ?: error("no entry $id")

    private suspend fun act(id: String, action: String, args: JsonObject = buildJsonObject { }) =
        entry(id).actions.getValue(action)(context, args)

    @Test
    fun exportWithoutSecretsByDefault() = runBlocking {
        val result = act("backup.files", "export")
        assertEquals("new.json", (result as ActionResult.Ok).result.jsonObject.getValue("name").jsonPrimitive.content)
        act("backup.files", "export", buildJsonObject { put("secrets", true) })
        assertEquals(listOf(false, true), exports)
    }

    @Test
    fun importOnlyNamesInTheFolder() = runBlocking {
        assertEquals(ActionResult.Stale, act("backup.files", "import", buildJsonObject { put("name", "../etc/passwd") }))
        assertTrue(imports.isEmpty())
        assertTrue(act("backup.files", "import", buildJsonObject { put("name", "one.json") }) is ActionResult.Ok)
        assertEquals(listOf("one.json"), imports)
    }

    @Test
    fun copyNeedsADownloadBeforeImport() = runBlocking {
        assertTrue(act("backup.copyFromTv", "import") is ActionResult.Invalid)
        act("backup.copyFromTv", "find")
        val short = act("backup.copyFromTv", "download", buildJsonObject { put("tvId", "svc"); put("code", "12") })
        assertTrue(short is ActionResult.Invalid)
        val wrong = act("backup.copyFromTv", "download", buildJsonObject { put("tvId", "svc"); put("code", "123456") })
        assertEquals(ActionResult.Invalid("Wrong code."), wrong)
        codeResult = CopyResult.Ok("{}")
        act("backup.copyFromTv", "download", buildJsonObject { put("tvId", "svc"); put("code", "123456") })
        assertTrue(act("backup.copyFromTv", "import") is ActionResult.Ok)
        assertEquals(1, copyImports.size)
        assertTrue(entry("backup.copyFromTv").read(context).first().jsonObject.getValue("tvs").toString().contains("Bedroom"))
    }

    @Test
    fun deviceOpenNeedsAppInFront() = runBlocking {
        var inFront = false
        val launched = mutableListOf<Intent>()
        val built = buildRegistry({ flowOf(emptyList()) }, { _, _ -> }, { inFront }, { launched += it })
        val open = built.entry("device.wifi")!!.actions.getValue("open")
        assertEquals(ActionResult.Invalid("Open Overwatch on the TV first."), open(context, buildJsonObject { }))
        assertTrue(launched.isEmpty())
        inFront = true
        assertEquals(ActionResult.Ok(), open(context, buildJsonObject { }))
        assertEquals(1, launched.size)
        val overlay = built.entry("statusBar.overlayAccess")!!.actions.getValue("open")
        overlay(context, buildJsonObject { })
        assertEquals(2, launched.size)
    }
}
