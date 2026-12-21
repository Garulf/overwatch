package com.garulf.overwatch.web

import android.util.Log
import com.garulf.overwatch.http.EventSink
import com.garulf.overwatch.web.pairing.PhonePairings
import com.garulf.overwatch.web.registry.EntryContext
import com.garulf.overwatch.web.registry.SettingsRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

private const val TAG = "LiveStreams"
private const val STATE_EVENT = "state"

internal class LiveStreams(
    private val registry: SettingsRegistry,
    private val pairings: PhonePairings,
    private val scope: CoroutineScope,
    private val context: WebContext,
) {
    fun open(sink: EventSink, ctx: EntryContext, phoneId: String) {
        val job = scope.launch(Dispatchers.IO) {
            launch { endWhenForgotten(sink, phoneId) }
            sendChanges(sink, ctx)
        }
        sink.onClose { job.cancel() }
    }

    private suspend fun endWhenForgotten(sink: EventSink, phoneId: String) {
        try {
            pairings.phones.first { phones -> phones.none { it.id == phoneId } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Watching paired phones failed", e)
        }
        sink.close()
    }

    private suspend fun sendChanges(sink: EventSink, ctx: EntryContext) {
        var sent: Map<String, JsonElement>? = null
        try {
            combine(registry.snapshot { ctx }, context.linkedTvs, context.activeProfile, ::Triple).collect { (snapshot, tvs, active) ->
                val changed = changedValues(sent, snapshot.values)
                sink.send(STATE_EVENT, eventJson(snapshot.revision, changed, tvs, active))
                sent = snapshot.values
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Live updates failed", e)
            sink.close()
        }
    }
}
