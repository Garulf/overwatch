package com.garulf.overwatch.web

import android.util.Log
import com.garulf.overwatch.R
import com.garulf.overwatch.backup.DecodeResult
import com.garulf.overwatch.backup.ImportResult
import com.garulf.overwatch.http.LocalHttpServer
import com.garulf.overwatch.http.LocalHttpServer.Reply
import com.garulf.overwatch.http.LocalHttpServer.Request
import com.garulf.overwatch.http.LocalHttpServer.Response
import com.garulf.overwatch.profile.PinCheck
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.WRONG_PIN_MESSAGE
import com.garulf.overwatch.profile.lockMessage
import com.garulf.overwatch.settings.SettingsArea
import com.garulf.overwatch.settings.ui.importResultMessage
import com.garulf.overwatch.web.pairing.PairedPhone
import com.garulf.overwatch.web.pairing.PhonePairings
import com.garulf.overwatch.web.pairing.RedeemResult
import com.garulf.overwatch.web.registry.ActionResult
import com.garulf.overwatch.web.registry.EntryContext
import com.garulf.overwatch.web.registry.Gate
import com.garulf.overwatch.web.registry.SettingEntry
import com.garulf.overwatch.web.registry.SettingsRegistry
import com.garulf.overwatch.web.registry.WriteResult
import com.garulf.overwatch.web.registry.previewJson
import com.garulf.overwatch.web.registry.requiresUnlock
import com.garulf.overwatch.web.registry.restorePreview
import com.garulf.overwatch.web.registry.text
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val TAG = "WebControlServer"
private const val DEFAULT_PORT = 8754
private const val PORT_ATTEMPTS = 6
private const val API_BODY_LIMIT = 65_536L
private const val BACKUP_BODY_LIMIT = 1_048_576L
private const val READ_TIMEOUT_MS = 10_000L
private const val REPLY_MARGIN_MS = 1_000L
private const val GET = "GET"
private const val POST = "POST"

private const val LOCKED = "locked"
private const val BAD_REQUEST = "Bad request."
private const val NOT_FOUND = "Not found."
private const val SOMETHING_WRONG = "Something went wrong."
private const val LENGTH_REQUIRED = "Length required."
private const val TOO_LARGE = "That file is too large."
private const val UNKNOWN_SETTING = "That setting isn't on this TV."
private const val NOT_WRITABLE = "That setting can't be changed here."
private const val UNKNOWN_ACTION = "That action isn't available."
private const val PERSON_GONE = "That person is no longer on this TV."
private const val TV_BUSY = "The TV didn't answer in time. Try again."
private const val TOO_SLOW = "The TV took too long. Try again."
private const val WRONG_CODE = "Wrong code."
private const val CODE_LOCKED = "Too many wrong codes. Show a new code on the TV."
private const val CODE_EXPIRED = "That code has expired. Show a new code on the TV."
private const val UPLOAD_FIRST = "Upload a backup first."

internal class WebFont(val file: String, val resource: Int)

private val FONTS = listOf(
    WebFont("atkinson_next_regular.ttf", R.font.atkinson_next_regular),
    WebFont("atkinson_next_medium.ttf", R.font.atkinson_next_medium),
    WebFont("bricolage_semibold.ttf", R.font.bricolage_semibold),
    WebFont("bricolage_extrabold.ttf", R.font.bricolage_extrabold),
).associateBy { "/fonts/${it.file}" }

private val PAGES = mapOf("/" to "index.html", "/pair" to "index.html", "/app.js" to "app.js", "/app.css" to "app.css")
private val PAGE_HEADERS = mapOf(
    "X-Content-Type-Options" to "nosniff",
    "X-Frame-Options" to "DENY",
    "Referrer-Policy" to "no-referrer",
    "Content-Security-Policy" to "default-src 'self'; img-src 'self' data:; style-src 'self'",
)

private class Refused(val response: Response) : Exception(null, null, false, false)

private fun refuse(status: Int, message: String): Nothing = throw Refused(errorResponse(status, message))

private fun pageType(name: String) = when (name.substringAfterLast('.')) {
    "html" -> "text/html; charset=utf-8"
    "js" -> "text/javascript; charset=utf-8"
    else -> "text/css; charset=utf-8"
}

private fun phoneCookie(token: String) = "ow_phone=$token; HttpOnly; SameSite=Strict; Path=/; Max-Age=31536000"

private class Viewing(val person: ProfileId, val active: ProfileId, val unlocked: Boolean, val lockedAreas: Set<SettingsArea>) {
    fun readOnly(entry: SettingEntry): Boolean = !unlocked && (gated(entry) || requiresUnlock(entry, person, active))

    private fun gated(entry: SettingEntry): Boolean = when (entry.gate) {
        Gate.NONE -> false
        Gate.AREA -> entry.category.area?.let { it in lockedAreas } == true
        Gate.OWNER -> true
    }
}

private class Target(val entry: SettingEntry, val view: Viewing, val ctx: EntryContext)

internal class WebControlServer(
    private val registry: SettingsRegistry,
    private val pairings: PhonePairings,
    private val guard: WebGuard,
    private val unlocks: OwnerUnlocks,
    private val context: WebContext,
    private val assets: (String) -> String?,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val requestDeadlineMs: Long = 20_000,
    private val readFont: (WebFont) -> ByteArray? = { null },
) {
    private val server = LocalHttpServer(::route, requestDeadlineMs = requestDeadlineMs)
    private val handlerBudgetMs = (requestDeadlineMs - REPLY_MARGIN_MS).coerceAtLeast(requestDeadlineMs / 2)
    private val previews = ConcurrentHashMap<String, DecodeResult.Ok>()
    private val streams = LiveStreams(registry, pairings, scope, context)
    fun start(preferredPort: Int = DEFAULT_PORT, attempts: Int = PORT_ATTEMPTS): Int = bind(preferredPort, attempts)

    fun stop() {
        server.stop()
    }

    private fun bind(preferredPort: Int, attempts: Int): Int {
        if (preferredPort == 0) return server.start(0)
        var failure: IOException? = null
        repeat(attempts) { offset ->
            try {
                return server.start(preferredPort + offset)
            } catch (e: IOException) {
                failure = e
            }
        }
        throw failure ?: IOException("No free port")
    }

    private fun route(request: Request, input: InputStream): Reply {
        val exchange = Exchange(request, input)
        return runBlocking(Dispatchers.IO) {
            try {
                withTimeout(handlerBudgetMs) { dispatch(exchange) }
            } catch (e: TimeoutCancellationException) {
                Log.w(TAG, "${request.method} ${request.path} took too long")
                exchange.reply(errorResponse(503, TOO_SLOW))
            } catch (e: Refused) {
                exchange.reply(e.response)
            } catch (e: IOException) {
                throw e
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "${request.method} ${request.path} failed", e)
                exchange.reply(errorResponse(500, SOMETHING_WRONG))
            }
        }
    }

    private suspend fun dispatch(exchange: Exchange): Reply {
        val request = exchange.request
        val phone = when (val guarded = guard.check(request)) {
            is Guarded.Reject -> return exchange.reply(guarded.response)
            is Guarded.Ok -> guarded.phone
        }
        return when {
            phone == null -> exchange.reply(publicRoute(exchange))
            request.method == GET && request.path == "/api/events" -> events(request, phone)
            else -> exchange.reply(apiRoute(exchange, phone))
        }
    }

    private suspend fun publicRoute(exchange: Exchange): Response {
        val request = exchange.request
        if (request.method == POST && request.path == "/api/pair") return pair(exchange)
        val name = PAGES[request.path]?.takeIf { request.method == GET } ?: return errorResponse(404, NOT_FOUND)
        val text = assets(name) ?: return errorResponse(404, NOT_FOUND)
        return Response(200, text, pageType(name), PAGE_HEADERS)
    }

    private suspend fun apiRoute(exchange: Exchange, phone: PairedPhone): Response {
        val request = exchange.request
        if (request.method == GET) {
            FONTS[request.path]?.let { font ->
                val bytes = readFont(font) ?: return errorResponse(404, NOT_FOUND)
                return Response(200, bytes, "font/ttf", PAGE_HEADERS)
            }
        }
        return when (request.method to request.path) {
            GET to "/api/state" -> state(request, phone)
            POST to "/api/remote" -> context.remote(exchange.json())?.let { jsonResponse(200, it) }
                ?: errorResponse(409, "Open Overwatch on the TV with the same profile and try again.")
            POST to "/api/set" -> set(exchange.json(), phone)
            POST to "/api/action" -> action(exchange.json(), phone)
            POST to "/api/unlock" -> unlock(exchange.json(), phone)
            POST to "/api/lock" -> lock(phone)
            GET to "/api/backup" -> download(request, phone)
            POST to "/api/backup" -> preview(exchange, phone)
            POST to "/api/backup/confirm" -> confirm(exchange, phone)
            GET to "/api/phones" -> jsonResponse(200, phonesJson(pairings.phones.first(), phone))
            POST to "/api/forget" -> forget(exchange.json(), phone)
            else -> errorResponse(404, NOT_FOUND)
        }
    }

    private suspend fun pair(exchange: Exchange): Response {
        val code = exchange.json().text("code") ?: refuse(400, BAD_REQUEST)
        return when (val result = pairings.redeem(code, exchange.request.headers["user-agent"])) {
            is RedeemResult.Paired -> jsonResponse(200, pairedJson(result.phone), mapOf("Set-Cookie" to phoneCookie(result.deviceToken)))
            RedeemResult.Wrong -> errorResponse(403, WRONG_CODE)
            RedeemResult.Locked -> errorResponse(423, CODE_LOCKED)
            RedeemResult.Expired -> errorResponse(410, CODE_EXPIRED)
        }
    }

    private suspend fun viewing(requested: String?, phone: PairedPhone): Viewing? {
        val active = context.activeProfile.first()
        val person = if (requested.isNullOrEmpty()) {
            active
        } else {
            context.profiles.first().firstOrNull { it.id.value == requested }?.id ?: return null
        }
        return Viewing(person, active, unlocks.isUnlocked(phone.id), context.locks.first().locked)
    }

    private suspend fun state(request: Request, phone: PairedPhone): Response {
        val view = viewing(request.query["person"], phone) ?: return errorResponse(404, PERSON_GONE)
        val ctx = context.contextFor(view.person, phone.id)
        val snapshot = withTimeoutOrNull(READ_TIMEOUT_MS) { registry.snapshot { ctx }.first() }
            ?: return errorResponse(503, TV_BUSY)
        val state = StateView(
            revision = snapshot.revision,
            tvName = context.tvName(),
            active = view.active,
            editingFor = view.person,
            people = context.profiles.first(),
            unlocked = view.unlocked,
            entries = registry.entries,
            values = snapshot.values,
            readOnly = view::readOnly,
            lockedAreas = view.lockedAreas,
        )
        return jsonResponse(200, stateJson(state))
    }

    private suspend fun events(request: Request, phone: PairedPhone): Reply {
        val view = viewing(request.query["person"], phone) ?: return Reply(errorResponse(404, PERSON_GONE), 0)
        val ctx = context.contextFor(view.person, phone.id)
        return Reply.events { sink -> streams.open(sink, ctx, phone.id) }
    }

    private suspend fun target(body: JsonObject, phone: PairedPhone): Target {
        val entry = body.text("id")?.let(registry::entry) ?: refuse(400, UNKNOWN_SETTING)
        val view = viewing(body.text("person"), phone) ?: refuse(409, PERSON_GONE)
        if (view.readOnly(entry)) refuse(403, LOCKED)
        return Target(entry, view, context.contextFor(view.person, phone.id))
    }

    private suspend fun set(body: JsonObject, phone: PairedPhone): Response {
        val target = target(body, phone)
        val write = target.entry.write ?: return errorResponse(400, NOT_WRITABLE)
        val value = body["value"] ?: return errorResponse(400, BAD_REQUEST)
        return when (val result = write(target.ctx, value)) {
            WriteResult.Ok -> jsonResponse(200, buildJsonObject { put("revision", registry.nextRevision()) })
            is WriteResult.Invalid -> errorResponse(400, result.message)
            WriteResult.Stale -> stale(target)
        }
    }

    private suspend fun action(body: JsonObject, phone: PairedPhone): Response {
        val target = target(body, phone)
        val run = body.text("action")?.let { target.entry.actions[it] } ?: return errorResponse(400, UNKNOWN_ACTION)
        val args = when (val raw = body["args"]) {
            null, JsonNull -> JsonObject(emptyMap())
            is JsonObject -> raw
            else -> return errorResponse(400, BAD_REQUEST)
        }
        return when (val result = run(target.ctx, args)) {
            is ActionResult.Ok -> jsonResponse(200, buildJsonObject { put("result", result.result) })
            is ActionResult.Invalid -> errorResponse(400, result.message)
            ActionResult.Stale -> stale(target)
        }
    }

    private suspend fun stale(target: Target): Response {
        val value = try {
            withTimeoutOrNull(READ_TIMEOUT_MS) { target.entry.read(target.ctx).first() } ?: JsonNull
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Reading ${target.entry.id} failed", e)
            JsonNull
        }
        val entry = entryJson(target.entry, value, target.view.readOnly(target.entry))
        return jsonResponse(409, buildJsonObject { put("entry", entry) })
    }

    private suspend fun unlock(body: JsonObject, phone: PairedPhone): Response {
        val pin = body.text("pin") ?: return errorResponse(400, BAD_REQUEST)
        return when (val result = unlocks.unlock(phone.id, pin)) {
            PinCheck.Ok -> lockState(phone)
            PinCheck.Wrong -> errorResponse(403, WRONG_PIN_MESSAGE)
            is PinCheck.Locked -> errorResponse(423, lockMessage(result.untilMs, clock()))
        }
    }

    private suspend fun lock(phone: PairedPhone): Response {
        unlocks.lock(phone.id)
        return lockState(phone)
    }

    private suspend fun lockState(phone: PairedPhone) =
        jsonResponse(200, buildJsonObject { put("unlocked", unlocks.isUnlocked(phone.id)) })

    private suspend fun requireUnlocked(phone: PairedPhone) {
        if (!unlocks.isUnlocked(phone.id)) refuse(403, LOCKED)
    }

    private suspend fun download(request: Request, phone: PairedPhone): Response {
        requireUnlocked(phone)
        val text = context.exportBackup(request.query["secrets"] == "1")
        return downloadResponse(text, context.backupFileName())
    }

    private suspend fun preview(exchange: Exchange, phone: PairedPhone): Response {
        requireUnlocked(phone)
        val decoded = context.previewBackup(phone.id, exchange.text(BACKUP_BODY_LIMIT))
        if (decoded is DecodeResult.Ok) previews[phone.id] = decoded else previews.remove(phone.id)
        return jsonResponse(200, previewJson(decoded))
    }

    private suspend fun confirm(exchange: Exchange, phone: PairedPhone): Response {
        requireUnlocked(phone)
        val decoded = previews[phone.id] ?: return errorResponse(400, UPLOAD_FIRST)
        val result = restorePreview(decoded, exchange.json()) { request ->
            if (previews.remove(phone.id, decoded)) context.importBackup(phone.id, request)
            else ImportResult.Invalid(UPLOAD_FIRST, selectionError = true)
        }
        val message = importResultMessage(result)
        return if (result is ImportResult.Applied) {
            jsonResponse(200, buildJsonObject { put("message", message) })
        } else {
            errorResponse(400, message)
        }
    }

    private suspend fun forget(body: JsonObject, phone: PairedPhone): Response {
        requireUnlocked(phone)
        val id = body.text("id") ?: return errorResponse(400, BAD_REQUEST)
        pairings.forget(id)
        unlocks.lock(id)
        previews.remove(id)
        return jsonResponse(200, JsonObject(emptyMap()))
    }

    private inner class Exchange(val request: Request, private val input: InputStream) {
        var unread: Long = request.headers["content-length"]?.toLongOrNull()?.coerceAtLeast(0) ?: 0
            private set

        fun reply(response: Response) = Reply(response, unread)

        fun text(limit: Long): String {
            val declared = request.headers["content-length"]
            val length = declared?.toLongOrNull()
            if (request.headers.containsKey("transfer-encoding") || declared == null) refuse(411, LENGTH_REQUIRED)
            if (length == null || length < 0) refuse(400, BAD_REQUEST)
            if (length > limit) refuse(413, TOO_LARGE)
            unread = 0
            return server.readExactly(input, length.toInt()).toString(Charsets.UTF_8)
        }

        fun json(): JsonObject {
            val parsed = try {
                Json.parseToJsonElement(text(API_BODY_LIMIT)) as? JsonObject
            } catch (e: SerializationException) {
                null
            }
            return parsed ?: refuse(400, BAD_REQUEST)
        }
    }
}
