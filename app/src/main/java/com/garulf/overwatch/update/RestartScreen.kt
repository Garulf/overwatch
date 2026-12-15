package com.garulf.overwatch.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import java.io.Closeable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull

private const val FIRST_FRAME_TIMEOUT_MS = 5_000L

internal class RestartScreen(
    private val context: Context,
    private val canShow: () -> Boolean,
    private val ensureInstalled: suspend () -> Boolean = RestartProvisioner(context)::ensureInstalled,
) {
    suspend fun show(versionCode: Int): Closeable? {
        if (!canShow() || !ensureInstalled() || !canShow()) return null
        val drawn = Channel<Closeable>(capacity = 1, onUndeliveredElement = Closeable::close)
        val ready = Messenger(Handler(Looper.getMainLooper()) { message ->
            val dismiss = message.replyTo ?: return@Handler false
            val screen = Closeable {
                try {
                    dismiss.send(Message.obtain())
                } catch (_: RemoteException) {
                    // The companion already exited.
                }
            }
            if (drawn.trySend(screen).isFailure) screen.close()
            true
        })
        val intent = Intent().setClassName(RESTART_PACKAGE, "$RESTART_PACKAGE.RestartActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            .putExtra("versionCode", versionCode)
            .putExtra("ready", ready)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            return null
        } catch (_: SecurityException) {
            return null
        }
        return try {
            withTimeoutOrNull(FIRST_FRAME_TIMEOUT_MS) { drawn.receive() }
        } finally {
            // A slow first frame must not leave a second launcher waiting to reopen Home.
            drawn.cancel()
        }
    }
}
