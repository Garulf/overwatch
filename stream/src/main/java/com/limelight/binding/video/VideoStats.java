package com.limelight.binding.video;

import android.os.SystemClock;

class VideoStats {

    long decoderTimeMs;
    int framesTimed;
    long totalTimeMs;
    int totalFrames;
    int totalFramesReceived;
    int totalFramesRendered;
    int frameLossEvents;
    int framesLost;
    char minHostProcessingLatency;
    char maxHostProcessingLatency;
    int totalHostProcessingLatency;
    int framesWithHostProcessingLatency;
    long measurementStartTimestamp;
    int framesDiscarded;
    long pictureBytes;
    long receivedBytes;
    final LatencyHistogram inputWaits = new LatencyHistogram();
    final LatencyHistogram decodeTimes = new LatencyHistogram();
    final LatencyHistogram displayWaits = new LatencyHistogram();
    final LatencyHistogram screenTimes = new LatencyHistogram();

    void add(VideoStats other) {
        this.decoderTimeMs += other.decoderTimeMs;
        this.framesTimed += other.framesTimed;
        this.totalTimeMs += other.totalTimeMs;
        this.totalFrames += other.totalFrames;
        this.totalFramesReceived += other.totalFramesReceived;
        this.totalFramesRendered += other.totalFramesRendered;
        this.frameLossEvents += other.frameLossEvents;
        this.framesLost += other.framesLost;
        this.framesDiscarded += other.framesDiscarded;
        this.pictureBytes += other.pictureBytes;
        this.receivedBytes += other.receivedBytes;
        this.inputWaits.add(other.inputWaits);
        this.decodeTimes.add(other.decodeTimes);
        this.displayWaits.add(other.displayWaits);
        this.screenTimes.add(other.screenTimes);

        if (this.minHostProcessingLatency == 0) {
            this.minHostProcessingLatency = other.minHostProcessingLatency;
        } else {
            this.minHostProcessingLatency = (char) Math.min(this.minHostProcessingLatency, other.minHostProcessingLatency);
        }
        this.maxHostProcessingLatency = (char) Math.max(this.maxHostProcessingLatency, other.maxHostProcessingLatency);
        this.totalHostProcessingLatency += other.totalHostProcessingLatency;
        this.framesWithHostProcessingLatency += other.framesWithHostProcessingLatency;

        if (this.measurementStartTimestamp == 0) {
            this.measurementStartTimestamp = other.measurementStartTimestamp;
        }

        assert other.measurementStartTimestamp >= this.measurementStartTimestamp;
    }

    void copy(VideoStats other) {
        this.decoderTimeMs = other.decoderTimeMs;
        this.framesTimed = other.framesTimed;
        this.totalTimeMs = other.totalTimeMs;
        this.totalFrames = other.totalFrames;
        this.totalFramesReceived = other.totalFramesReceived;
        this.totalFramesRendered = other.totalFramesRendered;
        this.frameLossEvents = other.frameLossEvents;
        this.framesLost = other.framesLost;
        this.framesDiscarded = other.framesDiscarded;
        this.pictureBytes = other.pictureBytes;
        this.receivedBytes = other.receivedBytes;
        clearTimings();
        this.inputWaits.add(other.inputWaits);
        this.decodeTimes.add(other.decodeTimes);
        this.displayWaits.add(other.displayWaits);
        this.screenTimes.add(other.screenTimes);
        this.minHostProcessingLatency = other.minHostProcessingLatency;
        this.maxHostProcessingLatency = other.maxHostProcessingLatency;
        this.totalHostProcessingLatency = other.totalHostProcessingLatency;
        this.framesWithHostProcessingLatency = other.framesWithHostProcessingLatency;
        this.measurementStartTimestamp = other.measurementStartTimestamp;
    }

    void clear() {
        this.decoderTimeMs = 0;
        this.framesTimed = 0;
        this.totalTimeMs = 0;
        this.totalFrames = 0;
        this.totalFramesReceived = 0;
        this.totalFramesRendered = 0;
        this.frameLossEvents = 0;
        this.framesLost = 0;
        this.framesDiscarded = 0;
        this.pictureBytes = 0;
        this.receivedBytes = 0;
        clearTimings();
        this.minHostProcessingLatency = 0;
        this.maxHostProcessingLatency = 0;
        this.totalHostProcessingLatency = 0;
        this.framesWithHostProcessingLatency = 0;
        this.measurementStartTimestamp = 0;
    }

    private void clearTimings() {
        inputWaits.clear();
        decodeTimes.clear();
        displayWaits.clear();
        screenTimes.clear();
    }

    String timings(String separator) {
        String text = "Decode " + decodeTimes.summary() + separator +
                "Wait for decoder " + inputWaits.summary() + separator;
        if (!displayWaits.isEmpty()) {
            text += "Wait for display " + displayWaits.summary() + separator;
        }
        if (!screenTimes.isEmpty()) {
            text += "Decoded to screen " + screenTimes.summary() + separator;
        }
        return text + "Decoded frames discarded: " + framesDiscarded;
    }

    void addDecodeTime(long ms) {
        decoderTimeMs += ms;
        framesTimed++;
    }

    float averageDecodeTimeMs() {
        return framesTimed == 0 ? 0 : (float) decoderTimeMs / framesTimed;
    }

    float elapsedSeconds() {
        return (SystemClock.uptimeMillis() - this.measurementStartTimestamp) / (float) 1000;
    }

    VideoStatsFps getFps() {
        float elapsed = elapsedSeconds();

        VideoStatsFps fps = new VideoStatsFps();
        if (elapsed > 0) {
            fps.totalFps = this.totalFrames / elapsed;
            fps.receivedFps = this.totalFramesReceived / elapsed;
            fps.renderedFps = this.totalFramesRendered / elapsed;
        }
        return fps;
    }
}

class VideoStatsFps {

    float totalFps;
    float receivedFps;
    float renderedFps;
}