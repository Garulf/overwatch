package com.limelight.binding.video;

/** Follows the native count of received bytes, an unsigned 32 bit number that wraps around. */
class ReceivedBytes {
    private long last;

    long since(long count) {
        long bytes = (count - last) & 0xFFFFFFFFL;
        last = count;
        return bytes;
    }
}
