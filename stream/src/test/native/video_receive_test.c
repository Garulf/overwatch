#include "Limelight-internal.h"
#include "VideoReceiver.h"

#include <stdarg.h>
#include <stdio.h>

#define PACKET_SIZE 1392
#define PAYLOAD_SIZE (PACKET_SIZE - (int)sizeof(NV_VIDEO_PACKET))
#define WIRE_SIZE (PACKET_SIZE + MAX_RTP_HEADER_SIZE)
#define FRAME_HEADER_SIZE 8
#define FRAME_COUNT 120
#define PACKETS_PER_FRAME 100
#define FRAME_INTERVAL_US 16667
#define STALL_EVERY 30
#define STALL_FRAMES 9
#define STALL_LIMIT_MS 3000
#define MAX_FRAMES_AHEAD 14
#define MAX_PACKETS_IN_FLIGHT 60
#define SENDER_PATIENCE_MS 1000
#define DECODER_PATIENCE_MS 5000
#define PAUSE_US 15000
#define MAX_ATTEMPTS 6
#define ANDROID_RMEM_MAX 262144
#define FIRST_FRAME_TIMEOUT_MS 10000
#define SILENCE_MS 350
#define FRAME_BYTES (PACKETS_PER_FRAME * PAYLOAD_SIZE - FRAME_HEADER_SIZE)

LiLogMessage LogMessageCb;
struct sockaddr_storage RemoteAddr;
struct sockaddr_storage LocalAddr;
SOCKADDR_LEN AddrLen = sizeof(struct sockaddr_in);
int AppVersionQuad[4] = { 7, 1, 450, -1 };
STREAM_CONFIGURATION StreamConfig;
CONNECTION_LISTENER_CALLBACKS ListenerCallbacks;
DECODER_RENDERER_CALLBACKS VideoCallbacks;
int NegotiatedVideoFormat = VIDEO_FORMAT_AV1_MAIN8;
uint16_t VideoPortNumber = 9;
SS_PING VideoPingPayload;
uint32_t EncryptionFeaturesEnabled;

static SOCKET receiveSocket;
static atomic_int decodedFrames;
static int damagedFrames;
static atomic_int idrRequests;
static atomic_int terminations;
static atomic_int lastTermination;
static atomic_int invalidatedRanges;
static bool invalidatesReferenceFrames;
static uint64_t slowestReceiveToSubmitUs;
static int loseEvery;
static int stallEvery;
static atomic_int sentFrames;
static atomic_bool hostOwesIdrFrame;
static atomic_uint_least64_t lastIdrRequestUs;
static atomic_int oldPacketLogs;
static int sender;
static struct sockaddr_in target;
static uint32_t sentBytes;
static bool senderLostPatience;
static int receivedPackets;
static uint64_t lastReceiveUs;
static atomic_int pausesInsideFrames;
static atomic_bool holdDecoder;
static atomic_uint_least64_t clockAheadMs;
static size_t packetBufferSize;
static atomic_int packetBuffersAllocated;

void* __real_malloc(size_t size);

void* __wrap_malloc(size_t size) {
    if (size == packetBufferSize) packetBuffersAllocated++;
    return __real_malloc(size);
}

uint64_t __real_PltGetMillis(void);

uint64_t __wrap_PltGetMillis(void) { return __real_PltGetMillis() + clockAheadMs; }

SOCKET __real_bindUdpSocket(int family, struct sockaddr_storage* local, SOCKADDR_LEN length, int bufferSize, int qos);

SOCKET __wrap_bindUdpSocket(int family, struct sockaddr_storage* local, SOCKADDR_LEN length, int bufferSize, int qos) {
    int androidLimit = ANDROID_RMEM_MAX;
    receiveSocket = __real_bindUdpSocket(family, local, length, bufferSize, qos);
    setsockopt(receiveSocket, SOL_SOCKET, SO_RCVBUF, &androidLimit, sizeof(androidLimit));
    return receiveSocket;
}

int __real_receivePacketBatch(SOCKET s, PRECEIVED_PACKET packets, int count, int bufferSize, uint32_t* socketDrops);

// Counts the pauses that make the client think a frame has stalled. Those the test did not ask for mean that
// this computer is too busy.
int __wrap_receivePacketBatch(SOCKET s, PRECEIVED_PACKET packets, int count, int bufferSize, uint32_t* socketDrops) {
    int received = __real_receivePacketBatch(s, packets, count, bufferSize, socketDrops);
    if (received > 0) {
        uint64_t now = PltGetMicroseconds();
        if (receivedPackets % PACKETS_PER_FRAME != 0 && now - lastReceiveUs > PAUSE_US) pausesInsideFrames++;
        receivedPackets += received;
        lastReceiveUs = now;
    }
    return received;
}

bool isReferenceFrameInvalidationEnabled(void) { return invalidatesReferenceFrames; }
bool LiGetCurrentHostDisplayHdrMode(void) { return false; }
void LiRequestIdrFrame(void) {
    lastIdrRequestUs = PltGetMicroseconds();
    hostOwesIdrFrame = true;
    idrRequests++;
}
void connectionDetectedFrameLoss(uint32_t start, uint32_t end) {
    (void)start; (void)end;
    hostOwesIdrFrame = true;
    invalidatedRanges++;
}
void connectionReceivedCompleteFrame(uint32_t frame, bool ltr) { (void)frame; (void)ltr; }
void connectionSawFrame(uint32_t frame) { (void)frame; }
void connectionSendFrameFecStatus(PSS_FRAME_FEC_STATUS status) { (void)status; }

PPLT_CRYPTO_CONTEXT PltCreateCryptoContext(unsigned char windows) { (void)windows; return calloc(1, sizeof(PLT_CRYPTO_CONTEXT)); }
void PltDestroyCryptoContext(PPLT_CRYPTO_CONTEXT ctx) { free(ctx); }

bool PltDecryptMessage(PPLT_CRYPTO_CONTEXT ctx, int algorithm, int flags, unsigned char streamCount, unsigned int sequence,
                       unsigned char* key, int keyLength, unsigned char* iv, int ivLength, unsigned char* tag, int tagLength,
                       unsigned char* input, int inputLength, unsigned char* output, int* outputLength) {
    (void)ctx; (void)algorithm; (void)flags; (void)streamCount; (void)sequence;
    (void)key; (void)keyLength; (void)iv; (void)ivLength; (void)tag; (void)tagLength;
    for (int i = 0; i < inputLength; i++) output[i] = input[i] ^ 0x5A;
    *outputLength = inputLength;
    return true;
}

int enet_initialize(void) { return 0; }
void enet_deinitialize(void) {}

static int check(bool passed, const char* what) {
    printf("%s: %s\n", passed ? "ok" : "FAILED", what);
    return passed ? 0 : 1;
}

static void countOldPacketLogs(const char* format, ...) {
    if (strstr(format, "were queued for") != NULL) oldPacketLogs++;
}
static void terminated(int error) {
    lastTermination = error;
    terminations++;
}
static int setupDecoder(int format, int width, int height, int fps, void* context, int flags) {
    (void)format; (void)width; (void)height; (void)fps; (void)context; (void)flags;
    return 0;
}
static void ignore(void) {}

static char frameByte(int frame, int offset) { return (char)(frame * 31 + offset * 7 + (offset >> 8)); }

static bool waitFor(bool (*condition)(int), int argument, int limitMs) {
    uint64_t deadline = PltGetMicroseconds() + (uint64_t)limitMs * 1000;
    while (!condition(argument)) {
        if (PltGetMicroseconds() > deadline) return false;
        usleep(200);
    }
    return true;
}

static bool hasSentFrame(int frame) { return sentFrames >= frame; }
static bool hasDecoded(int frames) { return decodedFrames >= frames; }
static bool hasInvalidated(int ranges) { return invalidatedRanges >= ranges; }
static bool hasRequestedIdr(int requests) { return idrRequests >= requests; }
static bool hasTerminated(int times) { return terminations >= times; }

// Lasts until the host is far ahead, so the client must receive that much meanwhile however busy the computer is
static void stallDecoder(int frame) {
    int sent = frame + STALL_FRAMES;
    waitFor(hasSentFrame, sent < FRAME_COUNT ? sent : FRAME_COUNT, STALL_LIMIT_MS);
}

static int decodeSlowly(PDECODE_UNIT unit) {
    uint64_t waited = PltGetMicroseconds() - unit->receiveTimeUs;
    if (waited > slowestReceiveToSubmitUs) slowestReceiveToSubmitUs = waited;
    int offset = 0;
    bool damaged = unit->fullLength != FRAME_BYTES;
    for (PLENTRY entry = unit->bufferList; entry != NULL; entry = entry->next) {
        for (int i = 0; i < entry->length; i++, offset++) damaged |= entry->data[i] != frameByte(unit->frameNumber, offset);
    }
    damagedFrames += damaged;
    decodedFrames++;
    if (stallEvery && unit->frameNumber % stallEvery == 0) stallDecoder(unit->frameNumber);
    while (holdDecoder) PltSleepMs(1);
    PltSleepMs(5);
    return DR_OK;
}

static int buildPacket(char* wire, int frame, int index, bool isIdrFrame) {
    bool encrypted = (EncryptionFeaturesEnabled & SS_ENC_VIDEO) != 0;
    char* plain = wire + (encrypted ? sizeof(ENC_VIDEO_HEADER) : 0);
    memset(wire, 0, WIRE_SIZE + sizeof(ENC_VIDEO_HEADER));
    uint32_t sequence = (uint32_t)((frame - 1) * PACKETS_PER_FRAME + index);
    PRTP_PACKET rtp = (PRTP_PACKET)plain;
    rtp->header = 0x80 | FLAG_EXTENSION;
    rtp->sequenceNumber = BE16((uint16_t)sequence);
    rtp->timestamp = BE32((uint32_t)frame * 1500);
    PNV_VIDEO_PACKET video = (PNV_VIDEO_PACKET)(plain + MAX_RTP_HEADER_SIZE);
    video->streamPacketIndex = LE32(sequence << 8);
    video->frameIndex = LE32((uint32_t)frame);
    video->flags = FLAG_CONTAINS_PIC_DATA;
    if (index == 0) video->flags |= FLAG_SOF;
    if (index == PACKETS_PER_FRAME - 1) video->flags |= FLAG_EOF;
    video->fecInfo = LE32(((uint32_t)PACKETS_PER_FRAME << 22) | ((uint32_t)index << 12));
    char* payload = (char*)(video + 1);
    int start = 0;
    if (index == 0) {
        payload[0] = 1;
        payload[3] = isIdrFrame ? 2 : 1;
        payload[4] = (char)(PAYLOAD_SIZE & 0xFF);
        payload[5] = (char)(PAYLOAD_SIZE >> 8);
        start = FRAME_HEADER_SIZE;
    }
    for (int i = start; i < PAYLOAD_SIZE; i++) {
        payload[i] = frameByte(frame, index * PAYLOAD_SIZE + i - FRAME_HEADER_SIZE);
    }
    if (!encrypted) return WIRE_SIZE;
    ((PENC_VIDEO_HEADER)wire)->frameNumber = LE32((uint32_t)frame);
    for (int i = 0; i < WIRE_SIZE; i++) plain[i] ^= 0x5A;
    return WIRE_SIZE + (int)sizeof(ENC_VIDEO_HEADER);
}

static bool socketHasRoom(int unused) {
    (void)unused;
    RTP_VIDEO_STATS stats;
    LiGetRTPVideoStats(&stats);
    uint32_t lostBytes = stats.packetCountDroppedBySocket * WIRE_SIZE;
    return (int32_t)(sentBytes - stats.byteCountReceived - lostBytes) < MAX_PACKETS_IN_FLIGHT * WIRE_SIZE;
}

static bool clientKeepsUpWith(int frame) {
    uint32_t finished, lost;
    LiGetVideoFrameCounts(&finished, &lost);
    return frame - (int)finished <= MAX_FRAMES_AHEAD;
}

// A busy computer may take a while to run the receive thread, so give it time before overflowing the socket.
// A client that doesn't empty the socket at all still loses packets.
static void waitForReceiver(int frame) {
    int patienceMs = senderLostPatience ? 0 : SENDER_PATIENCE_MS;
    senderLostPatience = !waitFor(socketHasRoom, 0, patienceMs) || !waitFor(clientKeepsUpWith, frame, patienceMs);
}

static void sendPacket(int frame, int index, bool isIdrFrame) {
    char wire[WIRE_SIZE + sizeof(ENC_VIDEO_HEADER)];
    int size = buildPacket(wire, frame, index, isIdrFrame);
    sendto(sender, wire, size, 0, (struct sockaddr*)&target, sizeof(target));
    sentBytes += size;
}

// Sends the packets of a frame in groups of 10 and leaves out the lost one, if any
static void sendFrame(int frame, int lostIndex, int pauseUs) {
    bool isIdrFrame = atomic_exchange(&hostOwesIdrFrame, false) || frame == 1;
    for (int index = 0; index < PACKETS_PER_FRAME; index++) {
        if (index % 10 == 0) waitForReceiver(frame);
        if (index != lostIndex) sendPacket(frame, index, isIdrFrame);
        if (index % 10 == 9) usleep(pauseUs);
    }
    sentFrames = frame;
}

#define NOTHING_LOST -1
#define PACING_US 300

static void sendFrames(void) {
    uint64_t start = PltGetMicroseconds();
    for (int frame = 1; frame <= FRAME_COUNT; frame++) {
        sendFrame(frame, loseEvery && frame % loseEvery == 0 ? 50 : NOTHING_LOST, PACING_US);
        uint64_t due = start + (uint64_t)frame * FRAME_INTERVAL_US;
        uint64_t now = PltGetMicroseconds();
        if (due > now) usleep((useconds_t)(due - now));
    }
}

static bool startStream(void) {
    socklen_t length = sizeof(target);
    decodedFrames = damagedFrames = idrRequests = invalidatedRanges = sentFrames = pausesInsideFrames = oldPacketLogs = 0;
    slowestReceiveToSubmitUs = lastReceiveUs = 0;
    receivedPackets = 0;
    sentBytes = 0;
    hostOwesIdrFrame = senderLostPatience = false;
    terminations = lastTermination = 0;
    clockAheadMs = 0;
    packetBufferSize = WIRE_SIZE + sizeof(RTPV_QUEUE_ENTRY) +
                       ((EncryptionFeaturesEnabled & SS_ENC_VIDEO) ? sizeof(ENC_VIDEO_HEADER) : 0);
    packetBuffersAllocated = 0;
    initializeVideoStream();
    if (startVideoStream(NULL, 0) != 0) return false;
    getsockname(receiveSocket, (struct sockaddr*)&target, &length);
    target.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    sender = socket(AF_INET, SOCK_DGRAM, 0);
    return true;
}

static void stopStream(void) {
    stopVideoStream();
    destroyVideoStream();
    close(sender);
}

static int streamThroughStalls(bool encrypted) {
    EncryptionFeaturesEnabled = encrypted ? SS_ENC_VIDEO : 0;
    stallEvery = STALL_EVERY;
    if (!startStream()) return 1;
    sendFrames();
    waitFor(hasDecoded, FRAME_COUNT, DECODER_PATIENCE_MS);
    RTP_VIDEO_STATS stats;
    LiGetRTPVideoStats(&stats);
    stopStream();
    EncryptionFeaturesEnabled = 0;
    stallEvery = 0;
    printf("%s: %d of %d frames decoded, %d damaged, %u packets lost, %d IDR requests, %d pauses, slowest receive to submit %llu ms, %d packet buffers allocated for %d packets\n",
           encrypted ? "encrypted" : "plain", atomic_load(&decodedFrames), FRAME_COUNT, damagedFrames,
           stats.packetCountDroppedLocally, atomic_load(&idrRequests), atomic_load(&pausesInsideFrames),
           (unsigned long long)slowestReceiveToSubmitUs / 1000, atomic_load(&packetBuffersAllocated), receivedPackets);
    return check(stats.packetCountDroppedLocally == 0, "no packet is lost while the decoder stalls") +
           check(decodedFrames == FRAME_COUNT && damagedFrames == 0, "every frame reaches the decoder intact") +
           check(packetBuffersAllocated < receivedPackets / 2, "packet buffers are reused between bursts") +
           check(idrRequests <= pausesInsideFrames && terminations == 0, "no recovery is needed");
}

static int countsLostFramesOnce(void) {
    loseEvery = 40;
    if (!startStream()) return 1;
    sendFrames();
    PltSleepMs(400);
    uint32_t finished, lost;
    LiGetVideoFrameCounts(&finished, &lost);
    stopStream();
    loseEvery = 0;
    printf("lossy: %u frames finished, %u lost, %d decoded, %d IDR requests\n", finished, lost,
           atomic_load(&decodedFrames), atomic_load(&idrRequests));
    return check(finished == FRAME_COUNT - 1 && lost == 2, "only frames the network lost are counted, not the ones skipped after them") +
           check(decodedFrames > FRAME_COUNT - 40, "the stream recovers from every loss");
}

#define FIRST_FRAMES 5
#define ISOLATED_LOSS_MS 1000

static bool startStreamAndDecodeFirstFrames(void) {
    if (!startStream()) return false;
    for (int frame = 1; frame <= FIRST_FRAMES; frame++) sendFrame(frame, NOTHING_LOST, PACING_US);
    return waitFor(hasDecoded, FIRST_FRAMES, SENDER_PATIENCE_MS);
}

static double msSince(uint64_t startUs) { return (double)(int64_t)(lastIdrRequestUs - startUs) / 1000; }

// Repeats a test that depends on timing until the computer was not too busy for it
static int whenNotTooBusy(int (*test)(bool* tooBusy)) {
    for (int attempt = 1;; attempt++) {
        bool tooBusy = false;
        int failures = test(&tooBusy);
        if (failures == 0 || !tooBusy || attempt == MAX_ATTEMPTS) return failures;
        printf("the computer was too busy, trying again\n");
    }
}

static int requestsIdrFrameAtOnceAfterIsolatedLoss(bool* tooBusy) {
    if (!startStreamAndDecodeFirstFrames()) return 1;
    sendFrame(6, 50, PACING_US);
    uint64_t firstLossUs = PltGetMicroseconds();
    sendFrame(7, NOTHING_LOST, 5000);
    bool askedDuringNextFrame = idrRequests == 1 && lastIdrRequestUs < PltGetMicroseconds() - 20000;
    double isolatedMs = msSince(firstLossUs);
    sendFrame(8, NOTHING_LOST, PACING_US);
    bool recovered = waitFor(hasDecoded, FIRST_FRAMES + 1, SENDER_PATIENCE_MS);
    int isolatedRequests = idrRequests;

    sendFrame(9, 50, PACING_US);
    uint64_t secondLossUs = PltGetMicroseconds();
    sendFrame(10, NOTHING_LOST, 5000);
    bool waited = waitFor(hasRequestedIdr, 2, SENDER_PATIENCE_MS) && msSince(secondLossUs) > 40;
    double repeatedMs = msSince(secondLossUs);
    *tooBusy = pausesInsideFrames > 0 || secondLossUs - firstLossUs > ISOLATED_LOSS_MS * 900;
    sendFrame(11, NOTHING_LOST, PACING_US);
    waitFor(hasDecoded, FIRST_FRAMES + 2, SENDER_PATIENCE_MS);
    stopStream();
    printf("loss to IDR request: %.1f ms for the first loss, %.1f ms for one soon after, %d requests, %d frames decoded\n",
           isolatedMs, repeatedMs, atomic_load(&idrRequests), atomic_load(&decodedFrames));
    return check(askedDuringNextFrame, "an isolated loss is reported while the next frame is still arriving") +
           check(recovered && isolatedRequests == 1, "one isolated loss causes one request") +
           check(waited && idrRequests == 2, "a loss soon after another waits for a whole frame, then causes one request") +
           check(decodedFrames == FIRST_FRAMES + 2, "the picture recovers after each request");
}

static int requestsIdrFrameWhenLastFrameStalls(bool* tooBusy) {
    if (!startStreamAndDecodeFirstFrames()) return 1;
    sendFrame(6, 50, PACING_US);
    uint64_t silenceUs = PltGetMicroseconds();
    bool asked = waitFor(hasRequestedIdr, 1, SENDER_PATIENCE_MS);
    double firstMs = msSince(silenceUs);
    PltSleepMs(300);
    int firstRequests = idrRequests;

    sendPacket(6, 50, false);
    bool lateFrameDecoded = waitFor(hasDecoded, FIRST_FRAMES + 1, SENDER_PATIENCE_MS);
    sendFrame(7, NOTHING_LOST, PACING_US);
    waitFor(hasDecoded, FIRST_FRAMES + 2, SENDER_PATIENCE_MS);
    int requestsAfterLatePacket = idrRequests;

    // The recovery frame is hit as well, before the network can be trusted again
    sendFrame(8, 50, PACING_US);
    silenceUs = PltGetMicroseconds();
    bool askedAgain = waitFor(hasRequestedIdr, 2, SENDER_PATIENCE_MS);
    double secondMs = msSince(silenceUs);
    *tooBusy = pausesInsideFrames > 1;

    // The host encoded the next frame before the request reached it
    hostOwesIdrFrame = false;
    sendFrame(9, NOTHING_LOST, PACING_US);
    hostOwesIdrFrame = true;
    sendFrame(10, NOTHING_LOST, PACING_US);
    bool recovered = waitFor(hasDecoded, FIRST_FRAMES + 3, SENDER_PATIENCE_MS);
    PltSleepMs(150);
    stopStream();
    printf("silence to IDR request: %.1f ms for the first loss, %.1f ms for one soon after, %d requests, %d frames decoded\n",
           firstMs, secondMs, atomic_load(&idrRequests), atomic_load(&decodedFrames));
    return check(asked && firstRequests == 1, "a damaged frame before silence causes one request") +
           check(lateFrameDecoded && requestsAfterLatePacket == 1, "a late packet still completes the frame") +
           check(askedAgain && idrRequests == 2, "a damaged frame soon after another also causes one request") +
           check(recovered, "the picture recovers without waiting for another loss");
}

static int invalidatesReferenceFramesWhenLastFrameStalls(bool* tooBusy) {
    invalidatesReferenceFrames = true;
    if (!startStreamAndDecodeFirstFrames()) return 1;
    sendFrame(6, PACKETS_PER_FRAME - 1, PACING_US);
    bool asked = waitFor(hasInvalidated, 1, SENDER_PATIENCE_MS);
    PltSleepMs(50);
    sendFrame(7, NOTHING_LOST, PACING_US);
    bool recovered = waitFor(hasDecoded, FIRST_FRAMES + 1, SENDER_PATIENCE_MS);
    stopStream();
    invalidatesReferenceFrames = false;
    *tooBusy = pausesInsideFrames > 1;
    printf("reference frame invalidation: %d ranges, %d IDR requests\n", atomic_load(&invalidatedRanges), atomic_load(&idrRequests));
    return check(asked && recovered && invalidatedRanges == 1 && idrRequests == 0,
                 "a damaged frame before silence is invalidated once when the host supports that");
}

static int doesNotRequestIdrFrameDuringShortGaps(bool* tooBusy) {
    if (!startStreamAndDecodeFirstFrames()) return 1;
    sendFrame(6, NOTHING_LOST, 5000);
    bool decoded = waitFor(hasDecoded, FIRST_FRAMES + 1, SENDER_PATIENCE_MS);
    PltSleepMs(100);
    stopStream();
    *tooBusy = pausesInsideFrames > 0;
    printf("gaps of 5 ms: %d requests\n", atomic_load(&idrRequests));
    return check(decoded && idrRequests == 0, "gaps of 5 ms inside a frame cause no request");
}

static int logsOldPacketsOnce(void) {
    stallEvery = 6;
    if (!startStreamAndDecodeFirstFrames()) return 1;
    for (int frame = 6; frame < 6 + 2 * STALL_FRAMES; frame++) {
        sendFrame(frame, NOTHING_LOST, PACING_US);
        PltSleepMs(40);
    }
    sentFrames = FRAME_COUNT;
    waitFor(hasDecoded, 5 + 2 * STALL_FRAMES, DECODER_PATIENCE_MS);
    stopStream();
    stallEvery = 0;
    printf("long stalls: %d log lines, %d frames decoded\n", atomic_load(&oldPacketLogs), atomic_load(&decodedFrames));
    return check(oldPacketLogs == 1, "video that waited for the decoder is logged once in a while") +
           check(decodedFrames == 5 + 2 * STALL_FRAMES, "old video is not dropped");
}

static int givesUpWhenTheFirstFrameNeverCompletes(void) {
    if (!startStream()) return 1;
    sendFrame(1, 50, PACING_US);
    bool askedForRepair = waitFor(hasRequestedIdr, 1, SENDER_PATIENCE_MS);
    clockAheadMs = FIRST_FRAME_TIMEOUT_MS / 2;
    PltSleepMs(SILENCE_MS);
    bool gaveItTime = terminations == 0;
    clockAheadMs = FIRST_FRAME_TIMEOUT_MS;
    bool gaveUp = waitFor(hasTerminated, 1, SENDER_PATIENCE_MS);
    PltSleepMs(SILENCE_MS);
    stopStream();
    return check(askedForRepair && gaveItTime, "a damaged first frame gets time to be repaired") +
           check(gaveUp && terminations == 1 && lastTermination == ML_ERROR_NO_VIDEO_FRAME,
                 "silence after a damaged first frame ends the stream once");
}

static int keepsAStillPicture(void) {
    if (!startStream()) return 1;
    sendFrame(1, NOTHING_LOST, PACING_US);
    bool decoded = waitFor(hasDecoded, 1, SENDER_PATIENCE_MS);
    clockAheadMs = FIRST_FRAME_TIMEOUT_MS * 6;
    PltSleepMs(SILENCE_MS);
    sendFrame(2, NOTHING_LOST, PACING_US);
    bool resumed = waitFor(hasDecoded, 2, SENDER_PATIENCE_MS);
    stopStream();
    return check(decoded && resumed && terminations == 0, "a picture that stays still does not end the stream");
}

#define OVERFLOWING_FRAMES 26
#define HOLD_MS 100

// The packet queue has 2048 slots
static int countsQueueDropsApartFromSocketDrops(void) {
    uint32_t p95Us, p99Us;
    if (!startStream()) return 1;
    LiGetVideoQueueAge(&p95Us, &p99Us);
    int failures = check(p95Us == 0 && p99Us == 0, "a new stream has no packet ages");

    holdDecoder = true;
    for (int frame = 1; frame <= OVERFLOWING_FRAMES; frame++) {
        for (int index = 0; index < PACKETS_PER_FRAME; index++) {
            if (index % 10 == 0) waitFor(socketHasRoom, 0, SENDER_PATIENCE_MS);
            sendPacket(frame, index, frame == 1);
        }
    }
    PltSleepMs(HOLD_MS);
    holdDecoder = false;
    bool decoded = waitFor(hasDecoded, 20, DECODER_PATIENCE_MS);

    RTP_VIDEO_STATS stats;
    LiGetRTPVideoStats(&stats);
    LiGetVideoQueueAge(&p95Us, &p99Us);
    stopStream();
    printf("overflow: %u packets lost in the socket, %u in the queue, packet age p95 %u us, p99 %u us\n",
           stats.packetCountDroppedBySocket, stats.packetCountDroppedByQueue, p95Us, p99Us);
    return failures +
           check(stats.packetCountDroppedBySocket == 0 && stats.packetCountDroppedByQueue > 0, "packets lost to a full queue are not blamed on the socket") +
           check(stats.packetCountDroppedLocally == stats.packetCountDroppedByQueue, "the total still includes them") +
           check(decoded && p95Us >= HOLD_MS * 1000 && p99Us >= p95Us, "packet ages include the wait for the decoder");
}

static int drainSocket(SOCKET s, uint32_t* drops) {
    RECEIVED_PACKET batch[PACKET_BATCH_SIZE];
    int total = 0, received;
    for (int i = 0; i < PACKET_BATCH_SIZE; i++) batch[i].buffer = malloc(WIRE_SIZE);
    while ((received = receivePacketBatch(s, batch, PACKET_BATCH_SIZE, WIRE_SIZE, drops)) > 0) total += received;
    for (int i = 0; i < PACKET_BATCH_SIZE; i++) free(batch[i].buffer);
    return total;
}

static int countsPacketsLostInTheSocket(void) {
    struct sockaddr_in address;
    socklen_t length = sizeof(address);
    char wire[WIRE_SIZE] = { 0 };
    uint32_t drops = 0;
    SOCKET s = bindUdpSocket(AF_INET, &LocalAddr, AddrLen, ANDROID_RMEM_MAX, SOCK_QOS_TYPE_VIDEO);
    setNonFatalRecvTimeoutMs(s, 50);
    enableSocketDropCounter(s);
    getsockname(s, (struct sockaddr*)&address, &length);
    address.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    int sender = socket(AF_INET, SOCK_DGRAM, 0);
    for (int i = 0; i < 1000; i++) sendto(sender, wire, sizeof(wire), 0, (struct sockaddr*)&address, sizeof(address));
    int received = drainSocket(s, &drops);
    sendto(sender, wire, sizeof(wire), 0, (struct sockaddr*)&address, sizeof(address));
    received += drainSocket(s, &drops);
    close(sender);
    closeSocket(s);
    printf("socket kept %d of 1001 packets and reported %u drops\n", received, drops);
    return check(drops > 0 && received + (int)drops == 1001, "every packet the socket lost is counted");
}

static bool emptyQueueTimesOut(PPACKET_QUEUE queue, int timeoutMs) {
    RECEIVED_PACKET packet;
    uint64_t start = PltGetMicroseconds();
    int popped = popReceivedPackets(queue, &packet, 1, timeoutMs);
    return popped == 0 && PltGetMicroseconds() - start >= (uint64_t)timeoutMs * 1000 - 1000;
}

static int queueKeepsOrderAndRefusesOverflow(void) {
    PACKET_QUEUE queue;
    RECEIVED_PACKET in[6] = { 0 }, out[6];
    int failures = 0;
    initializePacketBuffers(WIRE_SIZE);
    initializePacketQueue(&queue, 4);
    failures += check(emptyQueueTimesOut(&queue, 30), "waiting for a packet stops after the timeout");
    for (int i = 0; i < 6; i++) in[i] = (RECEIVED_PACKET){ .buffer = allocatePacketBuffer(), .length = i };
    failures += check(pushReceivedPackets(&queue, in, 3) == 3, "queue accepts packets it has room for");
    failures += check(popReceivedPackets(&queue, out, 2, WAIT_FOREVER) == 2 && out[0].length == 0 && out[1].length == 1, "queue returns the oldest packets");
    failures += check(pushReceivedPackets(&queue, in + 3, 3) == 3, "queue wraps around");
    failures += check(pushReceivedPackets(&queue, in, 1) == 0, "full queue refuses packets");
    failures += check(popReceivedPackets(&queue, out + 2, 1, WAIT_FOREVER) == 1 && out[2].length == 2, "queue keeps order after wrapping");
    shutdownPacketQueue(&queue);
    failures += check(popReceivedPackets(&queue, out + 3, 3, WAIT_FOREVER) == -1, "queue stops at once after shutdown");
    for (int i = 0; i < 3; i++) releasePacketBuffer(out[i].buffer);
    destroyPacketQueue(&queue);
    destroyPacketBuffers();
    return failures;
}

static void releaseAll(PRECEIVED_PACKET packets, int count) {
    for (int i = 0; i < count; i++) {
        releasePacketBuffer(packets[i].buffer);
        packets[i].buffer = NULL;
    }
}

static bool buffersAreSeparate(PRECEIVED_PACKET packets, int count) {
    bool separate = true;
    for (int i = 0; i < count; i++) memset(packets[i].buffer, i % 251, WIRE_SIZE);
    for (int i = 0; i < count; i++) {
        for (int offset = 0; offset < WIRE_SIZE; offset++) separate &= (unsigned char)packets[i].buffer[offset] == i % 251;
    }
    return separate;
}

#define EXCESS_BUFFERS 10

static int keepsALimitedNumberOfIdleBuffers(void) {
    static RECEIVED_PACKET packets[MAX_IDLE_PACKET_BUFFERS + EXCESS_BUFFERS];
    int count = MAX_IDLE_PACKET_BUFFERS + EXCESS_BUFFERS;
    packetBufferSize = WIRE_SIZE;
    packetBuffersAllocated = 0;
    initializePacketBuffers(WIRE_SIZE);
    bool allocated = allocateMissingPacketBuffers(packets, count) && packetBuffersAllocated == count;
    releaseAll(packets, count);
    allocated &= allocateMissingPacketBuffers(packets, count);
    int allocatedAgain = packetBuffersAllocated - count;
    bool separate = buffersAreSeparate(packets, count);
    releaseAll(packets, count);
    releasePacketBuffer(NULL);
    destroyPacketBuffers();
    return check(allocated && allocatedAgain == EXCESS_BUFFERS, "released buffers are reused up to the limit") +
           check(separate, "no buffer is handed out twice");
}

#define BURST_PACKETS 500
#define BURSTS 2000

static void allocateBurst(PRECEIVED_PACKET packets, bool pooled) {
    for (int i = 0; i < BURST_PACKETS; i += PACKET_BATCH_SIZE) {
        int count = BURST_PACKETS - i < PACKET_BATCH_SIZE ? BURST_PACKETS - i : PACKET_BATCH_SIZE;
        if (pooled) allocateMissingPacketBuffers(&packets[i], count);
        else for (int j = i; j < i + count; j++) packets[j].buffer = malloc(WIRE_SIZE);
    }
}

static double burstNsPerPacket(bool pooled) {
    static RECEIVED_PACKET packets[BURST_PACKETS];
    uint64_t start = PltGetMicroseconds();
    for (int burst = 0; burst < BURSTS; burst++) {
        allocateBurst(packets, pooled);
        for (int i = 0; i < BURST_PACKETS; i++) *(volatile char*)packets[i].buffer = (char)i;
        if (pooled) releaseAll(packets, BURST_PACKETS);
        else for (int i = 0; i < BURST_PACKETS; i++) {
            free(packets[i].buffer);
            packets[i].buffer = NULL;
        }
    }
    return (double)(PltGetMicroseconds() - start) * 1000 / ((double)BURSTS * BURST_PACKETS);
}

// The times are only printed, because they depend on the computer
static int benchmarksBursts(void) {
    packetBufferSize = WIRE_SIZE;
    packetBuffersAllocated = 0;
    double heapNs = burstNsPerPacket(false);
    int heapAllocations = packetBuffersAllocated;
    packetBuffersAllocated = 0;
    initializePacketBuffers(WIRE_SIZE);
    double pooledNs = burstNsPerPacket(true);
    destroyPacketBuffers();
    printf("%d bursts of %d packets: %d allocations and %.0f ns per packet with reuse, %d and %.0f ns without\n",
           BURSTS, BURST_PACKETS, atomic_load(&packetBuffersAllocated), pooledNs, heapAllocations, heapNs);
    return check(packetBuffersAllocated == BURST_PACKETS, "only the first burst allocates packet buffers");
}

static int reportsPercentilesOfTheLatestPackets(void) {
    static PACKET_AGES ages;
    uint32_t p95Us, p99Us;
    resetPacketAges(&ages);
    for (int age = 1000; age >= 1; age--) recordPacketAge(&ages, age);
    getPacketAgePercentiles(&ages, &p95Us, &p99Us);
    int failures = check(p95Us == 950 && p99Us == 990, "packet age percentiles are exact");
    for (int i = 0; i < PACKET_AGE_SAMPLES; i++) recordPacketAge(&ages, i < 100 ? UINT64_MAX : 7);
    getPacketAgePercentiles(&ages, &p95Us, &p99Us);
    return failures + check(p95Us == 7 && p99Us == UINT32_MAX, "old packet ages make room for new ones and long ones are capped");
}

int main(void) {
    LogMessageCb = countOldPacketLogs;
    RemoteAddr.ss_family = AF_INET;
    ((struct sockaddr_in*)&RemoteAddr)->sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    StreamConfig.packetSize = PACKET_SIZE;
    ListenerCallbacks.connectionTerminated = terminated;
    VideoCallbacks = (DECODER_RENDERER_CALLBACKS){
        .setup = setupDecoder, .start = ignore, .stop = ignore, .cleanup = ignore,
        .submitDecodeUnit = decodeSlowly, .capabilities = CAPABILITY_DIRECT_SUBMIT,
    };
    int failures = queueKeepsOrderAndRefusesOverflow();
    failures += keepsALimitedNumberOfIdleBuffers();
    failures += benchmarksBursts();
    failures += reportsPercentilesOfTheLatestPackets();
    failures += givesUpWhenTheFirstFrameNeverCompletes();
    failures += keepsAStillPicture();
    failures += countsQueueDropsApartFromSocketDrops();
    failures += countsPacketsLostInTheSocket();
    failures += streamThroughStalls(false);
    failures += streamThroughStalls(true);
    failures += countsLostFramesOnce();
    failures += whenNotTooBusy(requestsIdrFrameAtOnceAfterIsolatedLoss);
    failures += whenNotTooBusy(requestsIdrFrameWhenLastFrameStalls);
    failures += whenNotTooBusy(invalidatesReferenceFramesWhenLastFrameStalls);
    failures += whenNotTooBusy(doesNotRequestIdrFrameDuringShortGaps);
    failures += logsOldPacketsOnce();
    return failures ? 1 : 0;
}
