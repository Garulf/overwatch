Vendored from upstream, with the changes listed under Local changes:

- moonlight-android c1836b55fabedc68242b3082858ac9ce69cf4176 (app/src/main/jni)
- moonlight-common-c bf0fe07b3df9b1250c9627bbebe18c30c7b5118b
- enet dc2b340ad5014bdda041b331a118410569475e04 (build sources only)
- nanors 5438d0e7a3740edd3986b3d844a0988113bfa228 (rs.c, rs.h, deps/obl lite)

Java under src/main/java/com/limelight comes from the same moonlight-android commit.

## Local changes

Carry these over when updating from upstream.

- `moonlight-core/Android.mk`: deps path, `VideoReceiver.c`, `VideoFrameCounts.c`, `HostReports.c`, `LossSummary.c`, and ARM mode so that 32-bit release code is built with `-O2`.
- `src/VideoReceiver.c`, `src/VideoReceiver.h`: ours. Batched socket reads, the packet queue, socket drop counter and queue age percentiles. The pool keeps up to 512 idle packet buffers. Receive, decryption and repair share it. Copied fragments still use their own allocations.
- `src/VideoFrameCounts.c`: ours. Counts finished and lost frames for `LiGetVideoFrameCounts`. `RtpVideoQueue.c` and `VideoDepacketizer.c` report to it.
- `src/HostReports.c`: ours. Reads which control messages the host lists in `x-rl-control`, counts FEC blocks for the report sent every second (0x5539) and lays out the display timing report (0x5530, `LiSendPhaseReport`). `RtpVideoQueue.c` counts the blocks and `ControlStream.c` sends both. Frame FEC status (0x5502) goes to live bitrate hosts only if they take FEC reports. The formats come from [Nightjar](https://github.com/RamazanKara/nightjar).
- `src/LossSummary.c`: ours. Logs every 5 seconds how many blocks were repaired or lost, the share of packets they missed and how long recovery took. `HostReports.c` passes on the blocks. `ControlStream.c` times recovery from the first request sent to the next frame that could be decoded, and writes the line.
- `src/VideoStream.c` checks the first keyframe deadline even on empty reads. `VideoRecv` empties the socket. `VideoAssembly` decrypts, runs FEC and submits frames. It reports an incomplete frame after 20 ms without packets and tracks the last 4096 packet waits. The pool outlives the depacketizer and RTP queue.
- `src/InputStream.c` keeps the latest state per controller on queue overflow, including releases. The send thread queues it after older input or sends it on drain.
- `src/RtpVideoQueue.c`, `src/RtpVideoQueue.h`: takes the receive time from the packet, counts repaired packets, and has `RtpvHasIncompleteFrame` and `RtpvReportStalledFrame`. `pendingEntries` finds a packet of the current block by its sequence number, where upstream walks a list. Missing parity gets no buffer.
- `src/VideoDepacketizer.c`: `notifyFrameStalled`. Without reference frame invalidation, the first loss in a second requests an IDR frame at once. Later ones wait for a whole frame, as upstream always does. A lost frame causes one request.
- `src/Platform.c`, `src/PlatformThreads.h`: thread priorities on Android, and `PltTimedWaitForConditionVariable` with condition variables on the monotonic clock.
- `src/SdpGenerator.c`, `src/RtspConnection.c`, `src/ControlStream.c`, `src/Connection.c`: `LiSetVideoBitrate` and `LiIsLiveBitrateActive`, for hosts that send `x-ow-video.liveBitrate`. These hosts get no frame FEC status messages. `SdpGenerator.c` also leaves out the priority marks when `unmarkedTraffic` is set.
- `src/VideoFormats.c`, `src/RtspConnection.c`, `src/SdpGenerator.c`: with `sdrTenBit`, a 10-bit format is only picked for codecs the host lists in `x-ow-video.sdrTenBit`, and asked for as SDR. Any other host gets the 8-bit formats.
- `src/Limelight.h`, `src/Limelight-internal.h` declare the above, `maxBitrate`, `unmarkedTraffic` and `sdrTenBit` in `STREAM_CONFIGURATION` and separate socket and queue drops alongside their sum in `RTP_VIDEO_STATS`.
- `callbacks.c`: `maxBitrate`, `unmarkedTraffic` and `sdrTenBit`. The frame buffer grows by doubling, survives running out of memory, and no longer leaks local references. Neither does the HDR metadata.
- `simplejni.c` and `MoonBridge.java` expose `getVideoPacketStats`, `getVideoQueueStats`, `getStreamTimeUs`, `isReferenceFrameInvalidationEnabled`, `getVideoParityStats`, `sendPhaseReport` and the live bitrate functions.
- `AudioLagPolicy.java`, `SpeedChanger.java` and `RecoveringTrack.java` play sound 1.5% faster while it is late, keep up to 80 ms of late sound where upstream keeps 40, replace a track after failed writes and try one extra packet of buffering for repeated underruns.
- `AndroidAudioRenderer.java`: keeps the setup values so the track can be reopened, and limits how often it logs skipped packets.
- `KeyboardTranslator.java`: ignores virtual keyboards and reads a keyboard's layout on its first key press.
- `VendorLowLatency.java`: ours. `MediaCodecHelper` uses it for decoders without a known low latency option.
- `DecoderAnswers.java`: ours. `MediaCodecHelper` uses it to probe a decoder's vendor options once per process.
- `MediaCodecHelper.java`: `initialize` is synchronized, because decoders are probed off the main thread.
- `ShownFrames.java`: ours. Counts the frames `MediaCodec` says were displayed. `ScreenTimes.java`, also ours, finds out how long they took from the decoder to the screen.
- `TenBitProfiles.java`: ours. Names the decoder profiles that take 10-bit video. With `prefs.sdrTenBit` the renderer configures 10-bit video as SDR in Rec. 709.
- `PictureText.java` and `ReceivedBytes.java`: the stats show the picture's bitrate next to everything received, the codec, its bit depth and SDR or HDR as the decoder reports it.
- `VideoStats.java` and `LatencyHistogram.java` count discarded frames and time the wait for a decoder, decoding and Balanced display pacing separately.
- `DisplayTiming.java`, `FrameTiming.java` and `ReadyTimes.java`: ours. They measure how long decoded frames wait for the display and report it to the host. `PhaseReportLog.java`, also ours, logs once that the reports started or why they are held back, and the totals when the stream ends.
- `RefreshSlots.java` and `Refresh.java`: ours. With the lowest latency pacing, the second frame to be ready within a refresh is released for the next one, where upstream has Android drop one of them.
- `PacedFrames.java` evicts the oldest frame without waiting. `DecoderProgress.java` checks for submitted pictures without decoder output.
- `MediaCodecDecoderRenderer.java` uses those helpers, forced reference frame invalidation and thread priorities. It reports the first decoded picture, requests a keyframe and tries codec recovery on stalls, and reports persistent failures to `CrashListener`.

CI runs the scripts under `src/test/native`. `run.sh` streams over loopback and benchmarks packet reuse. `run_repair.sh` checks lost, late and repeated packets. `run_host_reports.sh` checks the reports to the host. `run_loss_summary.sh` checks the summary of losses. `run_sdp.sh` checks the stream request. `run_controller_overflow.sh` tests a full input queue, shutdown and reconnect.
