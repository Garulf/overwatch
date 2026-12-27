package com.limelight.binding.video;

import android.annotation.TargetApi;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.view.Choreographer;
import android.view.Display;

import com.limelight.LimeLog;
import com.limelight.binding.video.PhaseReportLog.Outcome;
import com.limelight.nvstream.jni.MoonBridge;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.utils.UiHelper;

/** Measures twice a second how long decoded frames wait for the display, and lets the PC time its frames to that. */
final class DisplayTiming {
    private static final long WINDOW_MS = 500;
    private static final int FEWEST_FRAMES = 8;
    private static final long NANOS_PER_SECOND = 1_000_000_000L;

    private final Context context;
    private final PreferenceConfiguration prefs;
    private final ReadyTimes readyTimes = new ReadyTimes();
    private final PhaseReportLog reportLog = new PhaseReportLog(LimeLog::info);
    private volatile FrameTiming latest;
    private volatile Refresh refresh;
    private volatile boolean followed;
    private long windowStartNanos;
    private HandlerThread thread;
    private Handler handler;

    DisplayTiming(Context context, PreferenceConfiguration prefs) {
        this.context = context;
        this.prefs = prefs;
    }

    void start() {
        // Older versions don't say when the display takes frames
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            reportLog.record(Outcome.OLD_ANDROID);
            return;
        }
        thread = new HandlerThread("Video - Display timing", Process.THREAD_PRIORITY_DISPLAY);
        thread.start();
        handler = new Handler(thread.getLooper());
        windowStartNanos = System.nanoTime();
        handler.postDelayed(this::measureAtNextRefresh, WINDOW_MS);
    }

    void frameReady() {
        readyTimes.add(System.nanoTime());
    }

    FrameTiming latest() {
        return latest;
    }

    /** A recent refresh, or null when this version of Android doesn't say. */
    Refresh refresh() {
        return refresh;
    }

    boolean isFollowed() {
        return followed;
    }

    void requestStop() {
        if (thread != null) {
            thread.quit();
        }
    }

    void join() throws InterruptedException {
        if (thread != null) {
            thread.join();
            reportLog.finish();
        }
    }

    @TargetApi(Build.VERSION_CODES.TIRAMISU)
    private void measureAtNextRefresh() {
        Choreographer.getInstance().postVsyncCallback(frame -> {
            Display display = UiHelper.getDisplay(context);
            long periodNanos = display == null ? 0 : periodNanos(display);
            refresh = display == null ? null : nextRefresh(frame, periodNanos);
            measure(takenNanos(frame), periodNanos);
            handler.postDelayed(this::measureAtNextRefresh, WINDOW_MS);
        });
    }

    private static long periodNanos(Display display) {
        return Math.round(NANOS_PER_SECOND / (double) display.getMode().getRefreshRate());
    }

    @TargetApi(Build.VERSION_CODES.TIRAMISU)
    private static Refresh nextRefresh(Choreographer.FrameData frame, long periodNanos) {
        Choreographer.FrameTimeline next = frame.getPreferredFrameTimeline();
        return new Refresh(next.getDeadlineNanos(), next.getExpectedPresentationTimeNanos(), periodNanos);
    }

    /** Balanced pacing hands frames to the display at each refresh. Otherwise they only have to beat its deadline. */
    @TargetApi(Build.VERSION_CODES.TIRAMISU)
    private long takenNanos(Choreographer.FrameData frame) {
        return prefs.framePacing == PreferenceConfiguration.FRAME_PACING_BALANCED ?
                frame.getFrameTimeNanos() : frame.getPreferredFrameTimeline().getDeadlineNanos();
    }

    private void measure(long takenNanos, long periodNanos) {
        long now = System.nanoTime();
        long windowNanos = now - windowStartNanos;
        windowStartNanos = now;

        long[] ready = readyTimes.take();
        if (ready.length < FEWEST_FRAMES || periodNanos == 0) {
            reportLog.record(Outcome.FEW_FRAMES);
            return;
        }

        FrameTiming timing = FrameTiming.of(ready, takenNanos, periodNanos, windowNanos);
        reportLog.record(report(timing));
        latest = timing;
    }

    private Outcome report(FrameTiming timing) {
        if (!prefs.followDisplay) {
            return Outcome.SWITCHED_OFF;
        }
        if (!timing.isSteady()) {
            return Outcome.UNSTEADY;
        }
        int result = MoonBridge.sendPhaseReport(timing.frames, (int) timing.periodNanos,
                (int) timing.leadNanos, (int) timing.spreadNanos);
        followed = result == 0;
        if (followed) {
            return Outcome.SENT;
        }
        return result == MoonBridge.LI_ERR_UNSUPPORTED ? Outcome.NOT_TAKEN : Outcome.FAILED;
    }
}
