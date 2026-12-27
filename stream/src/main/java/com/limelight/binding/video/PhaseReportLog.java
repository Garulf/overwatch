package com.limelight.binding.video;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;

/** Logs whether the PC gets frame timing reports. Each outcome is logged once, because there are two reports a second. */
public final class PhaseReportLog {
    private static final String SUBJECT = "Frame timing reports to the PC (0x5530)";

    public enum Outcome {
        SENT("started"),
        FEW_FRAMES("held back, too few frames or no display"),
        UNSTEADY("held back, frames are too irregular"),
        SWITCHED_OFF("not sent, matching frames to the TV is off"),
        OLD_ANDROID("not sent, they need Android 13"),
        NOT_TAKEN("not sent, the PC does not take them"),
        FAILED("could not be sent");

        private final String description;

        Outcome(String description) {
            this.description = description;
        }
    }

    private final Consumer<String> log;
    private final Map<Outcome, Integer> counts = new EnumMap<>(Outcome.class);

    public PhaseReportLog(Consumer<String> log) {
        this.log = log;
    }

    public synchronized void record(Outcome outcome) {
        if (counts.merge(outcome, 1, Integer::sum) == 1) {
            log.accept(SUBJECT + ": " + outcome.description);
        }
    }

    public synchronized void finish() {
        if (counts.isEmpty()) {
            return;
        }
        StringBuilder totals = new StringBuilder();
        counts.forEach((outcome, count) -> totals.append(totals.length() == 0 ? " " : ", ").append(outcome).append(' ').append(count));
        log.accept(SUBJECT + " in total:" + totals);
    }
}
