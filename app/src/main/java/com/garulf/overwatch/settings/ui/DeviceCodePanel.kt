package com.garulf.overwatch.settings.ui

import com.garulf.overwatch.ui.modal.RegisterModal
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.backup.share.qrBitmap
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlin.math.ceil
import kotlinx.coroutines.delay

private const val QR_SIZE_DP = 120
private const val MINUTE_MS = 60_000L
private const val CLOCK_TICK_MS = 10_000L

internal fun minutesLeft(expiresAt: Long, now: Long): Long =
    ceil((expiresAt - now).coerceAtLeast(0) / MINUTE_MS.toDouble()).toLong().coerceAtLeast(1)

@Composable
internal fun DeviceCodePanel(code: String, prompt: String, url: String, expiresAt: Long) {
    RegisterModal()
    val now by produceState(System.currentTimeMillis(), expiresAt) {
        while (true) {
            delay(CLOCK_TICK_MS)
            value = System.currentTimeMillis()
        }
    }
    Row(Modifier.padding(horizontal = 9.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                code,
                color = OverwatchColors.Text,
                fontSize = 48.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.2.em,
            )
            Text(prompt, color = OverwatchColors.MenuLabel, fontSize = 12.sp, lineHeight = 15.sp)
            val minutes = minutesLeft(expiresAt, now)
            Text("Code expires in $minutes min", color = OverwatchColors.MenuIdle, fontSize = 9.sp, lineHeight = 12.sp)
        }
        LinkQr(url)
    }
}

@Composable
private fun LinkQr(url: String) {
    val px = with(LocalDensity.current) { QR_SIZE_DP.dp.roundToPx() }
    val bitmap: ImageBitmap = remember(url, px) { qrBitmap(url, px) }
    Image(bitmap, contentDescription = "QR code for $url", modifier = Modifier.size(QR_SIZE_DP.dp))
}
