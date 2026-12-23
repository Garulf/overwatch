package com.limelight.binding.video;

import java.util.concurrent.atomic.AtomicInteger;

/** Counts the frames a decoder says reached the screen. Some never say, so until one does the released frames count. */
final class ShownFrames {
    private final AtomicInteger reported = new AtomicInteger();
    private boolean reports;

    void frameShown() {
        reported.incrementAndGet();
    }

    int takeOr(int released) {
        int shown = reported.getAndSet(0);
        reports |= shown > 0;
        return reports ? shown : released;
    }
}
