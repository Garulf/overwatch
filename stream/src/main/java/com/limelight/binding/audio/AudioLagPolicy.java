package com.limelight.binding.audio;

import java.util.Arrays;

/**
 * Decides how to play the next packet, so that sound held up by the network does not stay late.
 * Only the lowest backlog of the last seconds counts, because jitter raises the others without adding lasting delay.
 * What piled up while the network stalled covers the next stall. While stalls repeat, it is kept for longer.
 */
public final class AudioLagPolicy {
    public enum Playback { NORMAL, FASTER, SKIP }

    private static final int MAX_PENDING_MS = 80;
    private static final int TOLERATED_PENDING_MS = 20;

    private static final int SLOT_MS = 250;
    private static final int SLOTS_AFTER_ONE_STALL = 2000 / SLOT_MS;
    private static final int SLOTS_WHILE_STALLS_REPEAT = 8000 / SLOT_MS;

    /** This much sound at once was held up by the network. */
    private static final int STALL_PILE_MS = 20;
    private static final int SAME_STALL_MS = 500;
    private static final int STALLS_REPEAT_WITHIN_MS = 20_000;
    private static final long NEVER = Long.MIN_VALUE / 2;

    private final int[] lowestPendingMs = new int[SLOTS_WHILE_STALLS_REPEAT + 1];
    private long slot = NEVER;
    private int filledSlots;
    private int lastPendingMs;
    private long lastStallMs = NEVER;
    private long stallsRepeatUntilMs = NEVER;

    public Playback next(int pendingMs, long nowMs) {
        noticeStall(pendingMs, nowMs);
        remember(pendingMs, nowMs / SLOT_MS);
        if (pendingMs >= MAX_PENDING_MS) {
            return Playback.SKIP;
        }
        int slots = nowMs < stallsRepeatUntilMs ? SLOTS_WHILE_STALLS_REPEAT : SLOTS_AFTER_ONE_STALL;
        return filledSlots > slots && lowestOf(slots + 1) > TOLERATED_PENDING_MS ? Playback.FASTER : Playback.NORMAL;
    }

    private void noticeStall(int pendingMs, long nowMs) {
        boolean piledUp = pendingMs - lastPendingMs >= STALL_PILE_MS;
        lastPendingMs = pendingMs;
        if (!piledUp || nowMs - lastStallMs <= SAME_STALL_MS) {
            return;
        }
        if (nowMs - lastStallMs < STALLS_REPEAT_WITHIN_MS) {
            stallsRepeatUntilMs = nowMs + STALLS_REPEAT_WITHIN_MS;
        }
        lastStallMs = nowMs;
    }

    private void remember(int pendingMs, long currentSlot) {
        if (currentSlot != slot) {
            startSlots(currentSlot);
        }
        int index = indexOf(currentSlot);
        lowestPendingMs[index] = Math.min(lowestPendingMs[index], pendingMs);
    }

    /** No sound at all came during the slots that were passed over, so nothing was pending then. */
    private void startSlots(long currentSlot) {
        if (currentSlot - slot > lowestPendingMs.length) {
            Arrays.fill(lowestPendingMs, 0);
            filledSlots = 0;
        } else {
            for (long passed = slot + 1; passed < currentSlot; passed++) {
                lowestPendingMs[indexOf(passed)] = 0;
            }
        }
        slot = currentSlot;
        filledSlots = Math.min(filledSlots + 1, lowestPendingMs.length);
        lowestPendingMs[indexOf(currentSlot)] = Integer.MAX_VALUE;
    }

    private int lowestOf(int slots) {
        int lowest = Integer.MAX_VALUE;
        for (int back = 0; back < slots; back++) {
            lowest = Math.min(lowest, lowestPendingMs[indexOf(slot - back)]);
        }
        return lowest;
    }

    private int indexOf(long anySlot) {
        return (int) Math.floorMod(anySlot, (long) lowestPendingMs.length);
    }
}
