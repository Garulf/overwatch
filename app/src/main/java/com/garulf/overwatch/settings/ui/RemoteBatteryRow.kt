package com.garulf.overwatch.settings.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.garulf.overwatch.home.canReadRemoteBattery

@Composable
internal fun RemoteBatteryRow(launch: (Intent) -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(context.canReadRemoteBattery()) }
    var denied by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = granted
        denied = !granted
    }
    LifecycleResumeEffect(context) {
        allowed = context.canReadRemoteBattery()
        onPauseOrDispose {}
    }
    SettingRow(
        title = "Remote battery",
        subtitle = if (allowed || denied) "Manage Nearby devices in app permissions."
            else "Allow Nearby devices to read the connected remote’s battery when Android has no level.",
        value = if (allowed) "Allowed" else "Off",
    ) {
        if (allowed || denied) {
            launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
        } else {
            permission.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }
    }
}
