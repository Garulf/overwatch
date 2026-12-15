package com.garulf.overwatch.quick

/** Tells a held Home button from a short press: the hold timer firing first means held, a release first means pressed. */
internal class HomeHold {
    private var down = false
    private var fired = false

    fun press() {
        down = true
        fired = false
    }

    /** True when the button is still down and this hold has not opened quick settings yet. */
    fun timerFired(): Boolean {
        val opens = down && !fired
        if (opens) fired = true
        return opens
    }

    /** True for a short press, which should still go Home. */
    fun release(): Boolean {
        val shortPress = down && !fired
        down = false
        fired = false
        return shortPress
    }

    fun cancel() {
        down = false
        fired = false
    }
}
