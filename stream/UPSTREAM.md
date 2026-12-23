Vendored from upstream, with the changes listed under Local changes:

- moonlight-android c1836b55fabedc68242b3082858ac9ce69cf4176 (app/src/main/jni)
- moonlight-common-c bf0fe07b3df9b1250c9627bbebe18c30c7b5118b
- enet dc2b340ad5014bdda041b331a118410569475e04 (build sources only)
- nanors 5438d0e7a3740edd3986b3d844a0988113bfa228 (rs.c, rs.h, deps/obl lite)

Java under src/main/java/com/limelight comes from the same moonlight-android commit.

## Local changes

Carry these over when updating from upstream.

- `moonlight-core/Android.mk`: deps path and `VideoReceiver.c`.
- `src/VideoReceiver.c`, `src/VideoReceiver.h`: ours. Batched socket reads, the packet queue and the socket drop counter.
- `src/VideoStream.c`: `VideoRecv` only empties the socket. `VideoAssembly` decrypts, runs FEC and submits frames.
- `src/RtpVideoQueue.c`: takes the receive time from the packet and counts repaired packets.
- `src/Limelight.h`: `packetCountDroppedLocally` in `RTP_VIDEO_STATS`.
- `src/Platform.c`: thread priorities on Android.
- `simplejni.c`, `MoonBridge.java`: `getVideoPacketStats` and `isReferenceFrameInvalidationEnabled`.
- `VendorLowLatency.java`: ours. `MediaCodecHelper` uses it for decoders without a known low latency option.
- `DecoderAnswers.java`: ours. `MediaCodecHelper` uses it to probe a decoder's vendor options once per process.
- `MediaCodecHelper.java`: `initialize` is synchronized, because decoders are probed off the main thread.
- `ShownFrames.java`: ours. Counts the frames `MediaCodec` says were displayed, while stats are on.
- `VideoStats.java`: decode time is averaged over the frames that were timed.
- `MediaCodecDecoderRenderer.java`: forced reference frame invalidation and thread priorities. Uses the two stats changes above. A decoder that fails or hangs is reported to `CrashListener` instead of throwing.

`src/test/native/run.sh` streams to the receive path over loopback on a Linux computer. CI runs it.
