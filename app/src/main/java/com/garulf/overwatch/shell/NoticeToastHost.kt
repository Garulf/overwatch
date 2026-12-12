package com.garulf.overwatch.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.garulf.overwatch.home.ToastBar
import com.garulf.overwatch.home.ToastContent
import com.garulf.overwatch.notify.Notice
import com.garulf.overwatch.ui.TransientQueue
import com.garulf.overwatch.ui.loadAppIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** A queued notice toast; [key] is the notice it came from, so reposts of one notice queue once. */
class NoticeToast(val key: String, val content: ToastContent)

private fun Notice.toastContent(icon: ImageBitmap?) =
    if (body == null) ToastContent(body = title, icon = icon) else ToastContent(body = body, title = title, icon = icon)

/**
 * Toasts each arriving notice whose family toasts, while [enabled] and while Overwatch is started.
 * A screen toast has the spot first: while [screenToastShowing], the notice toast waits.
 */
@Composable
fun NoticeToastHost(
    arrivals: Flow<Notice>,
    enabled: Boolean,
    screenToastShowing: Boolean,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val screenBusy by rememberUpdatedState(screenToastShowing)
    val showToasts by rememberUpdatedState(enabled)
    val queue = remember(scope) {
        TransientQueue<NoticeToast>(scope, ready = snapshotFlow { !screenBusy }, sameAs = { a, b -> a.key == b.key })
    }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(arrivals, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            arrivals.collect { notice ->
                if (!showToasts || !notice.family.toasts) return@collect
                val icon = notice.packageName?.let { withContext(Dispatchers.IO) { loadAppIcon(context, it) } }
                queue.show(NoticeToast(notice.key, notice.toastContent(icon)))
            }
        }
    }
    val shown by queue.shown.collectAsStateWithLifecycle()
    ToastBar(shown?.takeUnless { screenToastShowing }?.content, modifier)
}
