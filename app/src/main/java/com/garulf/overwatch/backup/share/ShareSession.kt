package com.garulf.overwatch.backup.share

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException

enum class ShareStatus(val label: String) {
    WAITING("Waiting"),
    DOWNLOADED("Backup downloaded"),
    UPLOADED("Upload received"),
    CHANNELS_RECEIVED("Channels received"),
    STOPPED("Sharing stopped"),
}

class ShareSession(
    val code: String,
    private val ip: String,
    backupText: suspend () -> String,
    fileName: () -> String,
    private val port: Int = 0,
    private val advertiser: ShareAdvertiser = ShareAdvertiser.None,
    private val serviceName: String = "",
    private val deviceId: String = "",
) {
    var status by mutableStateOf(ShareStatus.WAITING)
        private set
    var uploadedText by mutableStateOf<String?>(null)
        private set
    var uploadedChannels by mutableStateOf<String?>(null)
        private set
    var url by mutableStateOf<String?>(null)
        private set
    var lastResult by mutableStateOf<String?>(null)
        private set

    private val server = BackupShareServer(
        gate = ShareGate(code),
        backupText = backupText,
        fileName = fileName,
        onUpload = { text ->
            lastResult = null
            uploadedText = text
            status = ShareStatus.UPLOADED
        },
        onChannels = { text ->
            lastResult = null
            uploadedChannels = text
            status = ShareStatus.CHANNELS_RECEIVED
        },
        onDownload = { status = ShareStatus.DOWNLOADED },
    )

    fun start(): Boolean =
        try {
            val bound = server.start(port)
            url = "http://$ip:$bound/"
            advertiser.advertise(serviceName, bound, deviceId)
            true
        } catch (_: IOException) {
            false
        }

    fun stop() {
        advertiser.stop()
        server.stop()
        url = null
        status = ShareStatus.STOPPED
    }

    fun report(message: String) {
        lastResult = message
    }

    fun clearUpload() {
        uploadedText = null
    }

    fun clearChannels() {
        uploadedChannels = null
    }
}
