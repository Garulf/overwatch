package com.limelight.binding.video;

import java.util.ArrayDeque;

/** Decoded frames waiting for their turn on the display. Adding never waits, so the display can't hold up the decoder. */
public final class PacedFrames {
    public static final int LIMIT = 2;

    public static final class Frame {
        public final int buffer;
        public final long readyNanos;

        Frame(int buffer, long readyNanos) {
            this.buffer = buffer;
            this.readyNanos = readyNanos;
        }
    }

    private final ArrayDeque<Frame> frames = new ArrayDeque<>(LIMIT + 1);

    /** Returns the oldest frame when there is no room for it any more, for the caller to release, or null. */
    public synchronized Frame add(int buffer, long readyNanos) {
        frames.add(new Frame(buffer, readyNanos));
        return frames.size() > LIMIT ? frames.poll() : null;
    }

    public synchronized Frame poll() {
        return frames.poll();
    }

    public synchronized void clear() {
        frames.clear();
    }
}
