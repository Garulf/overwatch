package com.garulf.overwatch.web

import java.io.IOException

data class PhoneAccessAddress(val ip: String, val port: Int) {
    val url: String get() = "http://$ip:$port"
}

sealed interface PhoneAccessStatus {
    val message: String

    data object Starting : PhoneAccessStatus {
        override val message = "Starting Phone access..."
    }

    data object NoNetwork : PhoneAccessStatus {
        override val message = "Connect the TV to your home network to use Phone access."
    }

    data object NoPort : PhoneAccessStatus {
        override val message = "Couldn't open a port for Phone access. Restart the TV and try again."
    }

    data class Running(val address: PhoneAccessAddress) : PhoneAccessStatus {
        override val message: String get() = address.url
    }
}

internal interface PortServer {
    fun start(preferredPort: Int, attempts: Int): Int
    fun stop()
}

internal class PhoneAccessBinder(
    private val newServer: () -> PortServer,
    private val publish: (PhoneAccessStatus) -> Unit,
    private val firstPort: Int = FIRST_PORT,
    private val lastPort: Int = LAST_PORT,
) {
    private var server: PortServer? = null
    private var boundIp: String? = null
    private var boundPort: Int? = null

    @Synchronized
    fun moveTo(ip: String?) {
        if (ip != null && ip == boundIp && server != null) return
        server?.stop()
        server = null
        boundIp = ip
        publish(if (ip == null) PhoneAccessStatus.NoNetwork else bind(ip))
    }

    @Synchronized
    fun stop() {
        server?.stop()
        server = null
        boundIp = null
        publish(PhoneAccessStatus.Starting)
    }

    private fun bind(ip: String): PhoneAccessStatus {
        val fresh = newServer()
        val port = startOn(fresh) ?: return PhoneAccessStatus.NoPort
        server = fresh
        boundPort = port
        return PhoneAccessStatus.Running(PhoneAccessAddress(ip, port))
    }

    private fun startOn(fresh: PortServer): Int? {
        val previous = boundPort
        if (previous != null) attempt { fresh.start(previous, 1) }?.let { return it }
        return attempt { fresh.start(firstPort, lastPort - firstPort + 1) }
    }

    private inline fun attempt(start: () -> Int): Int? = try {
        start()
    } catch (e: IOException) {
        null
    }

    private companion object {
        const val FIRST_PORT = 8754
        const val LAST_PORT = 8759
    }
}
