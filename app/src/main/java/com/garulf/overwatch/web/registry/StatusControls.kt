package com.garulf.overwatch.web.registry

import com.garulf.overwatch.status.Indicator
import com.garulf.overwatch.status.StatusSettings
import kotlinx.coroutines.flow.Flow

interface StatusControls {
    val settings: Flow<StatusSettings>
    fun edit(transform: (StatusSettings) -> StatusSettings)
    val indicators: Flow<List<Indicator>>
    val overlayGranted: Flow<Boolean>
    val usageGranted: Flow<Boolean>
    val receiverEnabled: Flow<Boolean>
    fun enableReceiver(on: Boolean)
    val doorbellCameraSet: Flow<Boolean>
    fun setDoorbellCamera(url: String)
    val launchableApps: Flow<List<Pair<String, String>>>
}
