#include "Limelight-internal.h"

#include <stdio.h>

struct sockaddr_storage RemoteAddr;
int AppVersionQuad[4] = { 7, 1, 450, -1 };
STREAM_CONFIGURATION StreamConfig;
AUDIO_RENDERER_CALLBACKS AudioCallbacks;
DECODER_RENDERER_CALLBACKS VideoCallbacks;
LiLogMessage LogMessageCb;
CONNECTION_LISTENER_CALLBACKS ListenerCallbacks;
int NegotiatedVideoFormat = VIDEO_FORMAT_H265;
int AudioPacketDuration;
bool AudioEncryptionEnabled;
bool HighQualitySurroundEnabled;
bool HighQualitySurroundSupported;
bool ReferenceFrameInvalidationSupported;
bool LiveBitrateSupported;
uint16_t VideoPortNumber = 47998;
uint32_t EncryptionFeaturesSupported;
uint32_t EncryptionFeaturesRequested;
uint32_t EncryptionFeaturesEnabled;
OPUS_MULTISTREAM_CONFIGURATION NormalQualityOpusConfig;
OPUS_MULTISTREAM_CONFIGURATION HighQualityOpusConfig;

bool isReferenceFrameInvalidationEnabled(void) { return false; }
bool isReferenceFrameInvalidationSupportedByDecoder(void) { return false; }

static int asksFor(bool hostSupport, int maxBitrate, int configured, const char* what) {
    char expected[64];
    int length;
    LiveBitrateSupported = hostSupport;
    StreamConfig.maxBitrate = maxBitrate;
    char* sdp = getSdpPayloadForStreamConfig(14, &length);
    snprintf(expected, sizeof(expected), "a=x-ml-video.configuredBitrateKbps:%d ", configured);
    bool passed = strstr(sdp, expected) != NULL &&
                  strstr(sdp, "a=x-nv-vqos[0].bw.maximumBitrateKbps:16000 ") != NULL;
    free(sdp);
    printf("%s: %s\n", passed ? "ok" : "FAILED", what);
    return passed ? 0 : 1;
}

static int marksTraffic(bool unmarked, int remotely, bool expected, const char* what) {
    int length;
    StreamConfig.unmarkedTraffic = unmarked;
    StreamConfig.streamingRemotely = remotely;
    char* sdp = getSdpPayloadForStreamConfig(14, &length);
    bool passed = strstr(sdp, expected ? "a=x-nv-vqos[0].qosTrafficType:5 " : "a=x-nv-vqos[0].qosTrafficType:0 ") != NULL &&
                  strstr(sdp, expected ? "a=x-nv-aqos.qosTrafficType:4 " : "a=x-nv-aqos.qosTrafficType:0 ") != NULL;
    free(sdp);
    printf("%s: %s\n", passed ? "ok" : "FAILED", what);
    return passed ? 0 : 1;
}

static int canChangeBitrate(int maxBitrate, bool expected, const char* what) {
    LiveBitrateSupported = true;
    StreamConfig.maxBitrate = maxBitrate;
    bool passed = LiIsLiveBitrateActive() == expected;
    printf("%s: %s\n", passed ? "ok" : "FAILED", what);
    return passed ? 0 : 1;
}

int main(void) {
    RemoteAddr.ss_family = AF_INET;
    StreamConfig = (STREAM_CONFIGURATION){
        .width = 2560, .height = 1440, .fps = 60, .bitrate = 20000, .packetSize = 1392,
        .streamingRemotely = STREAM_CFG_LOCAL, .audioConfiguration = AUDIO_CONFIGURATION_STEREO,
        .supportedVideoFormats = VIDEO_FORMAT_H265,
    };
    int failures = asksFor(true, 40000, 40000, "a stream that can change asks for its highest bitrate");
    failures += asksFor(false, 40000, 20000, "other hosts get the initial bitrate");
    failures += asksFor(true, 0, 20000, "a fixed bitrate stays fixed");
    failures += asksFor(true, 20000, 20000, "a stream that starts at its highest bitrate asks for that");
    failures += canChangeBitrate(40000, true, "a stream that starts below its highest bitrate can change it");
    failures += canChangeBitrate(20000, true, "a stream that starts at its highest bitrate can change it");
    failures += canChangeBitrate(0, false, "a fixed bitrate can't change");
    failures += marksTraffic(false, STREAM_CFG_LOCAL, true, "a local stream asks for priority marks");
    failures += marksTraffic(true, STREAM_CFG_LOCAL, false, "a local stream can ask for unmarked packets");
    failures += marksTraffic(false, STREAM_CFG_REMOTE, false, "a remote stream asks for unmarked packets");
    return failures ? 1 : 0;
}
