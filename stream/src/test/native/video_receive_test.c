#include "Limelight-internal.h"
#include "VideoReceiver.h"

#include <stdio.h>

#define PACKET_SIZE 1392
#define PAYLOAD_SIZE (PACKET_SIZE - (int)sizeof(NV_VIDEO_PACKET))
#define WIRE_SIZE (PACKET_SIZE + MAX_RTP_HEADER_SIZE)
#define FRAME_HEADER_SIZE 8
#define FRAME_COUNT 120
#define PACKETS_PER_FRAME 100
#define FRAME_INTERVAL_US 16667
#define STALL_EVERY 30
#define STALL_MS 150
#define ANDROID_RMEM_MAX 262144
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
static int decodedFrames;
static int damagedFrames;
static atomic_int idrRequests;
static atomic_int terminations;
static uint64_t slowestReceiveToSubmitUs;
static int loseEvery;

SOCKET __real_bindUdpSocket(int family, struct sockaddr_storage* local, SOCKADDR_LEN length, int bufferSize, int qos);

SOCKET __wrap_bindUdpSocket(int family, struct sockaddr_storage* local, SOCKADDR_LEN length, int bufferSize, int qos) {
    int androidLimit = ANDROID_RMEM_MAX;
    receiveSocket = __real_bindUdpSocket(family, local, length, bufferSize, qos);
    setsockopt(receiveSocket, SOL_SOCKET, SO_RCVBUF, &androidLimit, sizeof(androidLimit));
    return receiveSocket;
}

bool isReferenceFrameInvalidationEnabled(void) { return false; }
bool LiGetCurrentHostDisplayHdrMode(void) { return false; }
void LiRequestIdrFrame(void) { idrRequests++; }
void connectionDetectedFrameLoss(uint32_t start, uint32_t end) { (void)start; (void)end; }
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

static void discardLog(const char* format, ...) { (void)format; }
static void terminated(int error) { (void)error; terminations++; }
static int setupDecoder(int format, int width, int height, int fps, void* context, int flags) {
    (void)format; (void)width; (void)height; (void)fps; (void)context; (void)flags;
    return 0;
}
static void ignore(void) {}

static char frameByte(int frame, int offset) { return (char)(frame * 31 + offset * 7 + (offset >> 8)); }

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
    PltSleepMs(unit->frameNumber % STALL_EVERY == 0 ? STALL_MS : 5);
    return DR_OK;
}

static int buildPacket(char* wire, int frame, int index) {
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
        payload[3] = frame == 1 ? 2 : 1;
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

static void sendFrames(void) {
    struct sockaddr_in target;
    socklen_t length = sizeof(target);
    char wire[WIRE_SIZE + sizeof(ENC_VIDEO_HEADER)];
    getsockname(receiveSocket, (struct sockaddr*)&target, &length);
    target.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    int sender = socket(AF_INET, SOCK_DGRAM, 0);
    uint64_t start = PltGetMicroseconds();
    for (int frame = 1; frame <= FRAME_COUNT; frame++) {
        for (int index = 0; index < PACKETS_PER_FRAME; index++) {
            if (loseEvery && frame % loseEvery == 0 && index == 50) continue;
            int size = buildPacket(wire, frame, index);
            sendto(sender, wire, size, 0, (struct sockaddr*)&target, sizeof(target));
            if (index % 10 == 9) usleep(300);
        }
        uint64_t due = start + (uint64_t)frame * FRAME_INTERVAL_US;
        uint64_t now = PltGetMicroseconds();
        if (due > now) usleep((useconds_t)(due - now));
    }
    close(sender);
}

static int streamThroughStalls(bool encrypted) {
    decodedFrames = damagedFrames = 0;
    slowestReceiveToSubmitUs = 0;
    EncryptionFeaturesEnabled = encrypted ? SS_ENC_VIDEO : 0;
    initializeVideoStream();
    if (startVideoStream(NULL, 0) != 0) return 1;
    sendFrames();
    PltSleepMs(400);
    RTP_VIDEO_STATS stats;
    LiGetRTPVideoStats(&stats);
    stopVideoStream();
    destroyVideoStream();
    printf("%s: %d of %d frames decoded, %d damaged, %d IDR requests, slowest receive to submit %llu ms\n",
           encrypted ? "encrypted" : "plain", decodedFrames, FRAME_COUNT, damagedFrames, atomic_load(&idrRequests),
           (unsigned long long)slowestReceiveToSubmitUs / 1000);
    return check(stats.packetCountDroppedLocally == 0, "no packet is lost while the decoder stalls") +
           check(decodedFrames == FRAME_COUNT && damagedFrames == 0, "every frame reaches the decoder intact") +
           check(idrRequests == 0 && terminations == 0, "no recovery is needed");
}

static int countsLostFramesOnce(void) {
    loseEvery = 40;
    decodedFrames = 0;
    EncryptionFeaturesEnabled = 0;
    initializeVideoStream();
    if (startVideoStream(NULL, 0) != 0) return 1;
    sendFrames();
    PltSleepMs(400);
    uint32_t finished, lost;
    LiGetVideoFrameCounts(&finished, &lost);
    stopVideoStream();
    destroyVideoStream();
    loseEvery = 0;
    printf("lossy: %u frames finished, %u lost, %d decoded\n", finished, lost, decodedFrames);
    return check(finished == FRAME_COUNT - 1 && lost == 2, "only frames the network lost are counted, not the ones skipped after them");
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

static int queueKeepsOrderAndRefusesOverflow(void) {
    PACKET_QUEUE queue;
    RECEIVED_PACKET in[6] = { 0 }, out[6];
    int failures = 0;
    initializePacketQueue(&queue, 4);
    for (int i = 0; i < 6; i++) in[i] = (RECEIVED_PACKET){ .buffer = malloc(1), .length = i };
    failures += check(pushReceivedPackets(&queue, in, 3) == 3, "queue accepts packets it has room for");
    failures += check(popReceivedPackets(&queue, out, 2) == 2 && out[0].length == 0 && out[1].length == 1, "queue returns the oldest packets");
    failures += check(pushReceivedPackets(&queue, in + 3, 3) == 3, "queue wraps around");
    failures += check(pushReceivedPackets(&queue, in, 1) == 0, "full queue refuses packets");
    failures += check(popReceivedPackets(&queue, out + 2, 1) == 1 && out[2].length == 2, "queue keeps order after wrapping");
    shutdownPacketQueue(&queue);
    failures += check(popReceivedPackets(&queue, out + 3, 3) == 0, "queue stops at once after shutdown");
    for (int i = 0; i < 3; i++) free(out[i].buffer);
    destroyPacketQueue(&queue);
    return failures;
}

int main(void) {
    LogMessageCb = discardLog;
    RemoteAddr.ss_family = AF_INET;
    ((struct sockaddr_in*)&RemoteAddr)->sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    StreamConfig.packetSize = PACKET_SIZE;
    ListenerCallbacks.connectionTerminated = terminated;
    VideoCallbacks = (DECODER_RENDERER_CALLBACKS){
        .setup = setupDecoder, .start = ignore, .stop = ignore, .cleanup = ignore,
        .submitDecodeUnit = decodeSlowly, .capabilities = CAPABILITY_DIRECT_SUBMIT,
    };
    int failures = queueKeepsOrderAndRefusesOverflow();
    failures += countsPacketsLostInTheSocket();
    failures += streamThroughStalls(false);
    failures += streamThroughStalls(true);
    failures += countsLostFramesOnce();
    return failures ? 1 : 0;
}
