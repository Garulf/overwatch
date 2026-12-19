package com.garulf.overwatch.settings.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun IntegrationHealth(checks: List<SetupCheck>, open: (Setting, String) -> Unit) {
    val visible = checks.filter { it.state != Readiness.OPTIONAL }
    if (visible.isEmpty()) InfoRow("No active integrations", "Open Setup checklist to connect a service.")
    val format = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    for (check in visible) {
        key(check.title) {
            val subtitle = check.lastSuccess?.let { time ->
                "${check.detail}  ·  Last successful refresh ${format.format(Date(time))}"
            } ?: check.detail
            CheckRow(check, subtitle, open)
            check.refresh?.let { refresh ->
                RefreshRow(check.title, check.state == Readiness.ACTION, refresh)
            }
        }
    }
}

@Composable
private fun RefreshRow(service: String, retry: Boolean, refresh: suspend () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    SettingRow(
        title = if (retry) "Retry $service" else "Refresh $service",
        subtitle = if (failed) "Couldn’t complete the check. Try again." else null,
        value = if (busy) "Checking…" else null,
    ) {
        if (busy) return@SettingRow
        busy = true
        failed = false
        scope.launch {
            try {
                refresh()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed = true
            } finally {
                busy = false
            }
        }
    }
}
