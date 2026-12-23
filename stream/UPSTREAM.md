Vendored from upstream, with the changes listed under Local changes:

- moonlight-android c1836b55fabedc68242b3082858ac9ce69cf4176 (app/src/main/jni)
- moonlight-common-c bf0fe07b3df9b1250c9627bbebe18c30c7b5118b
- enet dc2b340ad5014bdda041b331a118410569475e04 (build sources only)
- nanors 5438d0e7a3740edd3986b3d844a0988113bfa228 (rs.c, rs.h, deps/obl lite)

Java under src/main/java/com/limelight comes from the same moonlight-android commit.

## Local changes

Carry these over when updating from upstream.

- `moonlight-core/Android.mk`: deps path, `VideoReceiver.c`, `VideoFrameCounts.c`, and ARM mode so that 32-bit release code is built with `-O2`.
- `src/VideoReceiver.c`, `src/VideoReceiver.h`: ours. Batched socket reads, the packet queue and the socket drop counter.
- `src/VideoFrameCounts.c`: ours. Counts finished and lost frames for `LiGetVideoFrameCounts`. `RtpVideoQueue.c` and `VideoDepacketizer.c` report to it.
- `src/VideoStream.c`: `VideoRecv` only empties the socket. `VideoAssembly` decrypts, runs FEC and submits frames. It reports an incomplete frame after 20 ms without packets and logs packets that were queued for more than 250 ms.
- `src/RtpVideoQueue.c`, `src/RtpVideoQueue.h`: takes the receive time from the packet, counts repaired packets, and has `RtpvHasIncompleteFrame` and `RtpvReportStalledFrame`. `pendingEntries` finds a packet of the current block by its sequence number, where upstream walks a list. Missing parity gets no buffer.
- `src/VideoDepacketizer.c`: `notifyFrameStalled`. Without reference frame invalidation, the first loss in a second requests an IDR frame at once. Later ones wait for a whole frame, as upstream always does. A lost frame causes one request.
- `src/Platform.c`, `src/PlatformThreads.h`: thread priorities on Android, and `PltTimedWaitForConditionVariable` with condition variables on the monotonic clock.
- `src/SdpGenerator.c`, `src/RtspConnection.c`, `src/ControlStream.c`, `src/Connection.c`: `LiSetVideoBitrate` and `LiIsLiveBitrateActive`, for hosts that send `x-ow-video.liveBitrate`. These hosts get no frame FEC status messages.
- `src/Limelight.h`, `src/Limelight-internal.h`: declarations for the above, `maxBitrate` in `STREAM_CONFIGURATION` and `packetCountDroppedLocally` in `RTP_VIDEO_STATS`.
- `callbacks.c`: `maxBitrate`. The frame buffer grows by doubling, survives running out of memory, and no longer leaks local references. Neither does the HDR metadata.
- `simplejni.c`, `MoonBridge.java`: `getVideoPacketStats`, `isReferenceFrameInvalidationEnabled` and the live bitrate functions.
- `AudioLagPolicy.java`, `RecoveringTrack.java`: ours. `AndroidAudioRenderer` uses them to trim lasting audio delay and to replace a dead audio track.
- `AndroidAudioRenderer.java`: keeps the setup values so the track can be reopened, and limits how often it logs skipped packets.
- `KeyboardTranslator.java`: ignores virtual keyboards and reads a keyboard's layout on its first key press.
- `VendorLowLatency.java`: ours. `MediaCodecHelper` uses it for decoders without a known low latency option.
- `DecoderAnswers.java`: ours. `MediaCodecHelper` uses it to probe a decoder's vendor options once per process.
- `MediaCodecHelper.java`: `initialize` is synchronized, because decoders are probed off the main thread.
- `ShownFrames.java`: ours. Counts the frames `MediaCodec` says were displayed, while stats are on.
- `VideoStats.java`: decode time is averaged over the frames that were timed.
- `MediaCodecDecoderRenderer.java`: forced reference frame invalidation and thread priorities. Uses the two stats changes above. A decoder that fails or hangs is reported to `CrashListener` instead of throwing.

`src/test/native/run.sh` streams to the receive path over loopback on a Linux computer. `src/test/native/run_repair.sh` checks what happens to lost, late and repeated packets, and `src/test/native/run_sdp.sh` checks the stream request. CI runs all three.
