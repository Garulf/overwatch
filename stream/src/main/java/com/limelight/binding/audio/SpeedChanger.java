package com.limelight.binding.audio;

import java.util.Arrays;

/**
 * Plays sound a little faster without cutting any of it. Android refuses to change the speed of a low latency track.
 * Reads between the samples with a windowed sinc, which gives back the samples themselves at normal speed.
 */
public final class SpeedChanger {
    public static final double FASTER = 1.015;

    private static final int TAPS = 16;
    private static final int BEFORE = TAPS / 2 - 1;
    private static final int PHASES = 256;
    private static final float[] KERNEL = kernel();

    /** Gets to full speed in 50 ms at 48 kHz, so that the pitch glides. */
    private static final double SPEED_STEP = (FASTER - 1) / 2400;
    /** Slow enough to drop the last bit of offset unheard when it reaches a whole sample. */
    private static final double SLOWEST = 1.0002;

    private final int channels;
    private final short[] input;
    private final short[] output;
    private final float[] weights = new float[TAPS];
    private int frames = BEFORE;
    private int frame = BEFORE;
    private double offset;
    private double speed = 1;

    public SpeedChanger(int channels, int framesPerPacket) {
        this.channels = channels;
        input = new short[(framesPerPacket + 2 * TAPS) * channels];
        output = new short[(framesPerPacket + 2 * TAPS) * channels];
    }

    /** Returns how many samples it left in the output. */
    public int play(short[] packet, boolean faster) {
        System.arraycopy(packet, 0, input, frames * channels, packet.length);
        frames += packet.length / channels;

        int written = 0;
        int end = frames - TAPS / 2;
        while (frame < end) {
            if (!faster && speed == 1) {
                int samples = (end - frame) * channels;
                System.arraycopy(input, frame * channels, output, written, samples);
                written += samples;
                frame = end;
            } else {
                written = readBetweenSamples(written);
                advance(faster);
            }
        }
        keepTheRest();
        return written;
    }

    public short[] output() {
        return output;
    }

    private void advance(boolean faster) {
        speed = faster ? Math.min(FASTER, speed + SPEED_STEP) : Math.max(SLOWEST, speed - SPEED_STEP);
        offset += speed;
        int whole = (int) offset;
        frame += whole;
        offset -= whole;
        if (!faster && speed == SLOWEST && offset < SLOWEST - 1) {
            offset = 0;
            speed = 1;
        }
    }

    private int readBetweenSamples(int written) {
        double phase = offset * PHASES;
        int row = (int) phase;
        float toNext = (float) (phase - row);
        for (int tap = 0; tap < TAPS; tap++) {
            float weight = KERNEL[row * TAPS + tap];
            weights[tap] = weight + (KERNEL[(row + 1) * TAPS + tap] - weight) * toNext;
        }

        int first = (frame - BEFORE) * channels;
        for (int channel = 0; channel < channels; channel++) {
            float sum = 0;
            for (int tap = 0; tap < TAPS; tap++) {
                sum += weights[tap] * input[first + tap * channels + channel];
            }
            output[written++] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(sum)));
        }
        return written;
    }

    private void keepTheRest() {
        int first = frame - BEFORE;
        System.arraycopy(input, first * channels, input, 0, (frames - first) * channels);
        frames -= first;
        frame = BEFORE;
    }

    private static float[] kernel() {
        float[] kernel = new float[(PHASES + 1) * TAPS];
        double[] row = new double[TAPS];
        for (int phase = 0; phase <= PHASES; phase++) {
            for (int tap = 0; tap < TAPS; tap++) {
                row[tap] = weight(tap - BEFORE - (double) phase / PHASES);
            }
            double sum = Arrays.stream(row).sum();
            for (int tap = 0; tap < TAPS; tap++) {
                kernel[phase * TAPS + tap] = (float) (row[tap] / sum);
            }
        }
        return kernel;
    }

    private static double weight(double distance) {
        if (distance == 0) {
            return 1;
        }
        double x = Math.PI * distance;
        double edge = 2 * x / TAPS;
        double window = 0.42 + 0.5 * Math.cos(edge) + 0.08 * Math.cos(2 * edge);
        return Math.sin(x) / x * window;
    }
}
