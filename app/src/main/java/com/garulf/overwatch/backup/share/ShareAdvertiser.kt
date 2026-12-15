package com.garulf.overwatch.backup.share

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo

const val SHARE_SERVICE_TYPE = "_overwatch._tcp"

private const val MAX_LABEL_BYTES = 63

fun shareServiceName(device: String): String = truncateUtf8("Overwatch $device", MAX_LABEL_BYTES)

private fun truncateUtf8(text: String, maxBytes: Int): String {
    var bytes = 0
    var end = 0
    while (end < text.length) {
        val codePoint = text.codePointAt(end)
        val width = String(Character.toChars(codePoint)).toByteArray(Charsets.UTF_8).size
        if (bytes + width > maxBytes) break
        bytes += width
        end += Character.charCount(codePoint)
    }
    return text.substring(0, end)
}

interface ShareAdvertiser {
    fun advertise(name: String, port: Int, deviceId: String)
    fun stop()

    companion object {
        val None: ShareAdvertiser = object : ShareAdvertiser {
            override fun advertise(name: String, port: Int, deviceId: String) = Unit
            override fun stop() = Unit
        }
    }
}

class NsdShareAdvertiser(context: Context, private val type: String = SHARE_SERVICE_TYPE) : ShareAdvertiser {
    private val manager = context.getSystemService(NsdManager::class.java)
    private var listener: NsdManager.RegistrationListener? = null
    private var registered = false

    @Synchronized
    override fun advertise(name: String, port: Int, deviceId: String) {
        stop()
        val info = NsdServiceInfo().apply {
            serviceName = name
            serviceType = type
            this.port = port
            setAttribute(ID_ATTRIBUTE, deviceId)
        }
        val created = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = onRegistered(this)
            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) = onFailed(this)
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
        }
        listener = created
        try {
            manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, created)
        } catch (_: IllegalArgumentException) {
            listener = null
        }
    }

    @Synchronized
    private fun onRegistered(which: NsdManager.RegistrationListener) {
        if (listener === which) registered = true else unregister(which)
    }

    @Synchronized
    private fun onFailed(which: NsdManager.RegistrationListener) {
        if (listener === which) listener = null
    }

    @Synchronized
    override fun stop() {
        val active = listener
        val wasRegistered = registered
        listener = null
        registered = false
        if (active != null && wasRegistered) unregister(active)
    }

    private fun unregister(which: NsdManager.RegistrationListener) {
        try {
            manager.unregisterService(which)
        } catch (_: IllegalArgumentException) {
        }
    }
}

const val ID_ATTRIBUTE = "id"
