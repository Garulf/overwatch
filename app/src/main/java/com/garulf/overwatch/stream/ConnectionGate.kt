package com.garulf.overwatch.stream

/** One connection attempt. Once dropped it can't start any more. */
class ConnectionTicket {
    @Volatile
    var dropped = false
        private set

    fun drop() {
        dropped = true
    }
}

/**
 * Lets one connection at a time use the native code, which isn't thread-safe. Starts and stops come from threads that
 * may run in any order, so a stop only ends its own connection, and a start first ends the one before it.
 */
class ConnectionGate(private val interruptNative: () -> Unit, private val stopNative: () -> Unit) {
    private val nativeCalls = Any()
    private val ownership = Any()
    private var owner: ConnectionTicket? = null

    /** Blocks until [connect] returns and passes on its result, or returns null if [ticket] was dropped before that. */
    fun start(ticket: ConnectionTicket, connect: () -> Int): Int? = synchronized(nativeCalls) {
        if (ticket.dropped) return@synchronized null
        stopOwner()
        own(ticket)
        connect()
    }

    /**
     * Call this while [ticket] is being connected. The native code forgets an interrupt that arrives before it has
     * begun, so one that [stop] sent too early is repeated here.
     */
    fun interruptIfDropped(ticket: ConnectionTicket) {
        if (ticket.dropped) interruptNative()
    }

    /**
     * Runs [call] while the connection of [ticket] is up, holding off its stop until [call] returns. Returns null
     * without running it if that connection has been dropped or replaced. Blocks, so keep it off the main thread.
     */
    fun <T : Any> whileConnected(ticket: ConnectionTicket, call: () -> T): T? = synchronized(nativeCalls) {
        if (ticket.dropped || owner !== ticket) null else call()
    }

    /** Blocks until the connection is gone. Cuts it short if it is still being set up. */
    fun stop(ticket: ConnectionTicket) {
        ticket.drop()
        synchronized(ownership) { if (owner === ticket) interruptNative() }
        synchronized(nativeCalls) { if (owner === ticket) stopOwner() }
    }

    private fun stopOwner() {
        if (owner == null) return
        stopNative()
        own(null)
    }

    private fun own(ticket: ConnectionTicket?) = synchronized(ownership) { owner = ticket }
}
