package com.garulf.overwatch.backup.share

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class ShareStatus(val label: String) {
    WAITING("Waiting"),
    DOWNLOADED("Backup downloaded"),
    UPLOADED("Upload received"),
    STOPPED("Sharing stopped"),
}

class ShareSession(
    val code: String,
    private val ip: String,
    backupText: suspend () -> String,
    fileName: () -> String,
) {
    var status by mutableStateOf(ShareStatus.WAITING)
        private set
    var uploadedText by mutableStateOf<String?>(null)
        private set
    var url by mutableStateOf<String?>(null)
        private set

    private val server = BackupShareServer(
        gate = ShareGate(code),
        backupText = backupText,
        fileName = fileName,
        onUpload = { text ->
            uploadedText = text
            status = ShareStatus.UPLOADED
        },
        onDownload = { status = ShareStatus.DOWNLOADED },
    )

    fun start() {
        url = "http://$ip:${server.start()}/"
    }

    fun stop() {
        server.stop()
        url = null
        status = ShareStatus.STOPPED
    }

    fun clearUpload() {
        uploadedText = null
    }
}
