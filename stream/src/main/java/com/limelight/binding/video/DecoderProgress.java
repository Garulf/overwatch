package com.limelight.binding.video;

/**
 * Notices a decoder that keeps taking frames without giving any back, and says what to try next.
 * It only looks when a frame is submitted, so a still picture without new frames is never a stall.
 */
public final class DecoderProgress {
    public enum Step { NONE, KEYFRAME, RESTART, RESET, GIVE_UP }

    public static final int STALLED_MS = 1500;
    /** More than any decoder holds back for reordering, so a slow stream isn't taken for a stall. */
    public static final int STALLED_FRAMES = 30;
    /** Decoded frames it takes before the next stall starts over with a keyframe. */
    public static final int HEALTHY_FRAMES = 300;

    private int unansweredFrames;
    private long unansweredSinceMs;
    private int decodedSinceStep;
    private Step lastStep = Step.NONE;

    public synchronized Step frameSubmitted(long nowMs) {
        if (unansweredFrames == 0) {
            unansweredSinceMs = nowMs;
        }
        unansweredFrames++;

        if (unansweredFrames < STALLED_FRAMES || nowMs - unansweredSinceMs < STALLED_MS) {
            return Step.NONE;
        }

        lastStep = stepAfter(lastStep);
        decodedSinceStep = 0;
        forgetSubmitted();
        return lastStep;
    }

    public synchronized void frameDecoded() {
        forgetSubmitted();
        decodedSinceStep++;
        if (decodedSinceStep >= HEALTHY_FRAMES) {
            decodedSinceStep = 0;
            lastStep = Step.NONE;
        }
    }

    /** For a flushed or restarted decoder, which never answers the frames it had. */
    public synchronized void forgetSubmitted() {
        unansweredFrames = 0;
    }

    private static Step stepAfter(Step step) {
        switch (step) {
            case NONE:
                return Step.KEYFRAME;
            case KEYFRAME:
                return Step.RESTART;
            case RESTART:
                return Step.RESET;
            default:
                return Step.GIVE_UP;
        }
    }
}
