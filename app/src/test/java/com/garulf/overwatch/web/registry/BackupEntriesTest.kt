package com.garulf.overwatch.web.registry

import android.content.Intent
import com.garulf.overwatch.backup.BackupEntry
import com.garulf.overwatch.backup.BackupFile
import com.garulf.overwatch.backup.LauncherSection
import com.garulf.overwatch.backup.RestoreCategory
import com.garulf.overwatch.backup.RestoreRequest
import com.garulf.overwatch.backup.RestoreSelection
import com.garulf.overwatch.backup.SecretsSection
import com.garulf.overwatch.backup.restoreOptions
import com.garulf.overwatch.shelf.AppOrder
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
import kotlinx.serialization.json.Json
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
    private val imports = mutableListOf<RestoreRequest>()
    private val files = mutableListOf(BackupEntry("one.json", 10L, 2048L))
    private val tv = FoundTv("svc", "Bedroom", "10.0.0.9", 8765, null)
    private val copyImports = mutableListOf<RestoreRequest>()
    private val sample = BackupFile(
        2, "2026-01-01T00:00:00Z", "Den",
        LauncherSection(null, TemperatureUnit.CELSIUS, false, AppOrder.A_TO_Z),
        emptyList(),
    )
    private var decoded: DecodeResult = DecodeResult.Ok(sample, previewId = "v1")
    private val full = buildJsonObject { put("previewId", "v1"); put("full", true) }
    private val fullFile = buildJsonObject { put("name", "one.json"); put("previewId", "v1"); put("full", true) }
    private var codeResult: CopyResult = CopyResult.WrongCode

    private val backup = BackupActions(
        folderPath = "/backups",
        export = { secrets -> exports += secrets; "new.json" },
        list = { files.toList() },
        preview = { decoded },
        import = { request -> imports += request; ImportResult.Applied("undo.json") },
        showMessage = {},
        copy = CopyFromTvActions(
            findTvs = { flowOf(listOf(tv)) },
            download = { _, _ -> codeResult },
            preview = { decoded },
            import = { request -> copyImports += request; ImportResult.Applied("undo2.json") },
            showMessage = {},
        ),
    )
    private val actions = SettingsActions({}, {}, {}, { emptyList() }, {}, {}, {}, backup = backup)
    private val settings = MutableStateFlow(LauncherSettings(null, TemperatureUnit.CELSIUS, lowEffects = false))
    private val context = contextFor("phone")

    private fun contextFor(client: String) = EntryContext(OWNER_PROFILE, actions, settings, null, client, flowOf(OWNER_PROFILE))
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
        assertTrue(act("backup.files", "import", buildJsonObject { put("name", "one.json") }) is ActionResult.Invalid)
        assertTrue(imports.isEmpty())
        assertTrue(act("backup.files", "import", fullFile) is ActionResult.Ok)
        assertEquals(RestoreRequest(decoded as DecodeResult.Ok, RestoreSelection.Full), imports.single())
        decoded = DecodeResult.Ok(sample, previewId = "v2")
        assertTrue(act("backup.files", "import", fullFile) is ActionResult.Invalid)
        assertEquals(1, imports.size)
    }

    @Test
    fun fileAndCopyUseTheSameSelectionAndRefuseChangedPreviews() = runBlocking {
        val args = Json.parseToJsonElement("""{"previewId":"v1","categories":["APPEARANCE","HOME"]}""").jsonObject
        val fileArgs = buildJsonObject { put("name", "one.json"); args.forEach { (k, v) -> put(k, v) } }
        assertTrue(act("backup.files", "import", fileArgs) is ActionResult.Ok)
        assertEquals(RestoreSelection.Only(setOf(RestoreCategory.APPEARANCE, RestoreCategory.HOME)), imports.single().selection)
        codeResult = CopyResult.Ok("{}")
        act("backup.copyFromTv", "find")
        act("backup.copyFromTv", "download", buildJsonObject { put("tvId", "svc"); put("code", "123456") })
        assertTrue(act("backup.copyFromTv", "import", args) is ActionResult.Ok)
        assertEquals(imports.single(), copyImports.single())
        assertTrue(act("backup.copyFromTv", "import", args) is ActionResult.Invalid)
        decoded = DecodeResult.Ok(sample, previewId = "v2")
        assertTrue(act("backup.files", "import", fileArgs) is ActionResult.Invalid)
        assertEquals(1, imports.size)
    }

    @Test
    fun separateUserPreviewExplainsRestrictionsWithoutDisclosingTokens() = runBlocking {
        val file = sample.copy(secrets = SecretsSection("test-account", "test-token"))
        decoded = DecodeResult.Ok(file, file.restoreOptions(profileImportAllowed = false), previewId = "v1")
        val request = buildJsonObject { put("name", "one.json") }
        val preview = (act("backup.files", "preview", request) as ActionResult.Ok).result.jsonObject
        assertTrue(preview.getValue("fullUnavailable").jsonPrimitive.content.contains("Android users"))
        assertTrue(preview.getValue("categories").toString().contains("This backup has no remote bindings."))
        assertTrue(!preview.toString().contains("test-token"))
        assertTrue(act("backup.files", "import", fullFile) is ActionResult.Invalid)
        assertTrue(imports.isEmpty())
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
        assertTrue(act("backup.copyFromTv", "import") is ActionResult.Invalid)
        assertTrue(act("backup.copyFromTv", "import", buildJsonObject { put("full", true) }) is ActionResult.Invalid)
        assertTrue(act("backup.copyFromTv", "import", full) is ActionResult.Ok)
        assertEquals(1, copyImports.size)
        assertTrue(entry("backup.copyFromTv").read(context).first().jsonObject.getValue("tvs").toString().contains("Bedroom"))
    }

    @Test
    fun copySessionIsPerClient() = runBlocking {
        val other = contextFor("other-phone")
        entry("backup.copyFromTv").actions.getValue("find")(context, buildJsonObject { })
        codeResult = CopyResult.Ok("{}")
        entry("backup.copyFromTv").actions.getValue("download")(context, buildJsonObject { put("tvId", "svc"); put("code", "123456") })
        val mine = entry("backup.copyFromTv").read(context).first().jsonObject
        val theirs = entry("backup.copyFromTv").read(other).first().jsonObject
        assertTrue(mine.getValue("tvs").toString().contains("Bedroom"))
        assertEquals("[]", theirs.getValue("tvs").toString())
        assertEquals("null", theirs.getValue("preview").toString())
        assertTrue(entry("backup.copyFromTv").actions.getValue("import")(other, buildJsonObject { }) is ActionResult.Invalid)
        assertTrue(copyImports.isEmpty())
    }

    @Test
    fun importRefusesNonOkDecode() = runBlocking {
        decoded = DecodeResult.Invalid("bad")
        act("backup.copyFromTv", "find")
        codeResult = CopyResult.Ok("{}")
        act("backup.copyFromTv", "download", buildJsonObject { put("tvId", "svc"); put("code", "123456") })
        val copy = act("backup.copyFromTv", "import")
        assertEquals(ActionResult.Invalid("This file isn't an Overwatch backup."), copy)
        val file = act("backup.files", "import", buildJsonObject { put("name", "one.json") })
        assertEquals(ActionResult.Invalid("This file isn't an Overwatch backup."), file)
        assertTrue(copyImports.isEmpty())
        assertTrue(imports.isEmpty())
    }

    @Test
    fun deviceOpenReportsLaunchFailure() = runBlocking {
        val built = buildRegistry({ flowOf(emptyList()) }, { _, _ -> }, { true }, { throw SecurityException("blocked") })
        val open = built.entry("device.wifi")!!.actions.getValue("open")
        assertEquals(ActionResult.Invalid("Couldn't open that on the TV."), open(context, buildJsonObject { }))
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
