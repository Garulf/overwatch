#include "Limelight-internal.h"
#include "VideoReceiver.h"

#define FIRST_FRAME_TIMEOUT_SEC 10

static RTP_VIDEO_QUEUE rtpQueue;

static SOCKET rtpSocket = INVALID_SOCKET;

static PPLT_CRYPTO_CONTEXT decryptionCtx;

static PLT_THREAD udpPingThread;
static PLT_THREAD receiveThread;
static PLT_THREAD assemblyThread;
static PLT_THREAD decoderThread;

static PACKET_QUEUE packetQueue;
static atomic_uint packetsDroppedBySocket;
static atomic_uint packetsDroppedByQueue;
static PACKET_AGES packetAges; // Recorded by the assembly thread

static atomic_bool receivedDataFromPeer; // Read by stopVideoStream()
static uint64_t firstDataTimeMs; // Only used by the receive thread while streaming
static atomic_bool receivedFullFrame; // Written by the assembly thread, read by the receive thread

// We can't request an IDR frame until the depacketizer knows
// that a packet was lost. This timeout bounds the time that
// the RTP queue will wait for missing/reordered packets.
#define RTP_QUEUE_DELAY 10

// This is the desired number of video packets that can be
// stored in the socket's receive buffer. Android caps that
// buffer far below this, so the packet queue has the same
// number of slots. 2048 is chosen
// because it should be large enough for all reasonable
// frame sizes (probably 2 or 3 frames) without using too
// much kernel memory with larger packet sizes. It also
// can smooth over transient pauses in network traffic
// and subsequent packet/frame bursts that follow.
#define RTP_RECV_PACKETS_BUFFERED 2048

// A frame with packets missing counts as stalled when nothing arrives for this long. Packets of one frame
// are normally sent within a few milliseconds.
#define STALLED_FRAME_MS 20

// After this long without packets, asking for an IDR frame can't add to congestion
#define QUIET_NETWORK_MS 100

#define OLD_PACKET_US 250000
#define OLD_PACKET_LOG_INTERVAL_US 5000000
static uint64_t lastOldPacketLogTimeUs; // Only used by the assembly thread while streaming

static bool videoIsEncrypted(void) {
    return (EncryptionFeaturesEnabled & SS_ENC_VIDEO) != 0;
}

static int maxDecryptedPacketSize(void) {
    return StreamConfig.packetSize + MAX_RTP_HEADER_SIZE;
}

static int maxReceivedPacketSize(void) {
    return maxDecryptedPacketSize() + (videoIsEncrypted() ? (int)sizeof(ENC_VIDEO_HEADER) : 0);
}

// Initialize the video stream
void initializeVideoStream(void) {
    // The RTP queue keeps its entry behind the packet, so unencrypted packets are never copied
    initializePacketBuffers(maxReceivedPacketSize() + sizeof(RTPV_QUEUE_ENTRY));
    initializeVideoDepacketizer(StreamConfig.packetSize);
    RtpvInitializeQueue(&rtpQueue);
    resetVideoFrameCounts();
    resetFecReports();
    resetLossSummary();
    decryptionCtx = PltCreateCryptoContext(0);
    atomic_store_explicit(&receivedDataFromPeer, false, memory_order_relaxed);
    firstDataTimeMs = 0;
    atomic_store_explicit(&receivedFullFrame, false, memory_order_relaxed);
    atomic_store_explicit(&packetsDroppedBySocket, 0, memory_order_relaxed);
    atomic_store_explicit(&packetsDroppedByQueue, 0, memory_order_relaxed);
    resetPacketAges(&packetAges);
    lastOldPacketLogTimeUs = 0;
}

// Clean up the video stream
void destroyVideoStream(void) {
    PltDestroyCryptoContext(decryptionCtx);
    destroyVideoDepacketizer();
    RtpvCleanupQueue(&rtpQueue);
    destroyPacketBuffers();
}

// UDP Ping proc
static void VideoPingThreadProc(void* context) {
    char legacyPingData[] = { 0x50, 0x49, 0x4E, 0x47 };
    LC_SOCKADDR saddr;

    LC_ASSERT(VideoPortNumber != 0);

    memcpy(&saddr, &RemoteAddr, sizeof(saddr));
    SET_PORT(&saddr, VideoPortNumber);

    // We do not check for errors here. Socket errors will be handled
    // on the read-side in ReceiveThreadProc(). This avoids potential
    // issues related to receiving ICMP port unreachable messages due
    // to sending a packet prior to the host PC binding to that port.
    int pingCount = 0;
    while (!PltIsThreadInterrupted(&udpPingThread)) {
        if (VideoPingPayload.payload[0] != 0) {
            pingCount++;
            VideoPingPayload.sequenceNumber = BE32(pingCount);

            sendto(rtpSocket, (char*)&VideoPingPayload, sizeof(VideoPingPayload), 0, (struct sockaddr*)&saddr, AddrLen);
        }
        else {
            sendto(rtpSocket, legacyPingData, sizeof(legacyPingData), 0, (struct sockaddr*)&saddr, AddrLen);
        }

        PltSleepMsInterruptible(&udpPingThread, 500);
    }
}

static bool videoNeverArrived(int waitedMs) {
    return !atomic_load_explicit(&receivedDataFromPeer, memory_order_relaxed) && waitedMs >= FIRST_FRAME_TIMEOUT_SEC * 1000;
}

static bool firstFrameIsOverdue(void) {
#ifdef LC_FUZZING
    return false;
#else
    return atomic_load_explicit(&receivedDataFromPeer, memory_order_relaxed) &&
           !atomic_load_explicit(&receivedFullFrame, memory_order_relaxed) &&
           PltGetMillis() - firstDataTimeMs >= FIRST_FRAME_TIMEOUT_SEC * 1000;
#endif
}

static void countReceivedPackets(const RECEIVED_PACKET* packets, int received, int accepted, uint32_t socketDrops) {
    unsigned int bytes = 0;
    for (int i = 0; i < received; i++) {
        bytes += packets[i].length;
    }
    atomic_fetch_add_explicit(&rtpQueue.stats.byteCountReceived, bytes, memory_order_relaxed);
    atomic_fetch_add_explicit(&packetsDroppedByQueue, received - accepted, memory_order_relaxed);
    atomic_store_explicit(&packetsDroppedBySocket, socketDrops, memory_order_relaxed);
}

// Only moves packets out of the kernel's small socket buffer. Anything slower belongs in
// VideoAssemblyThreadProc(), because packets that arrive while this thread is busy can be lost.
static void VideoReceiveThreadProc(void* context) {
    RECEIVED_PACKET batch[PACKET_BATCH_SIZE] = { 0 };
    uint32_t socketDrops = 0;
    int waitedMs = 0;

    while (!PltIsThreadInterrupted(&receiveThread)) {
        if (!allocateMissingPacketBuffers(batch, PACKET_BATCH_SIZE)) {
            Limelog("Video Receive: malloc() failed\n");
            ListenerCallbacks.connectionTerminated(-1);
            break;
        }

        int received = receivePacketBatch(rtpSocket, batch, PACKET_BATCH_SIZE, maxReceivedPacketSize(), &socketDrops);
        if (received < 0) {
            Limelog("Video Receive: recvmmsg() failed: %d\n", (int)LastSocketError());
            ListenerCallbacks.connectionTerminated(LastSocketFail());
            break;
        }
        if (received == 0) {
            waitedMs += UDP_RECV_POLL_TIMEOUT_MS;
            if (videoNeverArrived(waitedMs)) {
                Limelog("Terminating connection due to lack of video traffic\n");
                ListenerCallbacks.connectionTerminated(ML_ERROR_NO_VIDEO_TRAFFIC);
                break;
            }
        }
        else if (!atomic_exchange_explicit(&receivedDataFromPeer, true, memory_order_relaxed)) {
            Limelog("Received first video packet after %d ms\n", waitedMs);
            firstDataTimeMs = PltGetMillis();
        }
        if (firstFrameIsOverdue()) {
            Limelog("Terminating connection due to lack of a successful video frame\n");
            ListenerCallbacks.connectionTerminated(ML_ERROR_NO_VIDEO_FRAME);
            break;
        }
        if (received == 0) {
            continue;
        }

        int accepted = pushReceivedPackets(&packetQueue, batch, received);
        countReceivedPackets(batch, received, accepted, socketDrops);
        for (int i = 0; i < accepted; i++) {
            batch[i].buffer = NULL;
        }
    }

    for (int i = 0; i < PACKET_BATCH_SIZE; i++) {
        releasePacketBuffer(batch[i].buffer);
    }
}

// Replaces the packet's buffer with a decrypted one. Returns false if the packet should be dropped.
static bool decryptPacket(PRECEIVED_PACKET received) {
    PENC_VIDEO_HEADER encHeader = (PENC_VIDEO_HEADER)received->buffer;

    // Discard packets of finished frames before decryption to save CPU time on FEC shards we no longer need.
    //
    // The packet is not trusted yet, so this must not change any state. A spoofed frame number gains an
    // attacker nothing: the packet is dropped here, by the decryption, or as a replay by the RTP queue.
    if (encHeader->frameNumber && LE32(encHeader->frameNumber) < RtpvGetCurrentFrameNumber(&rtpQueue)) {
        return false;
    }

    char* decrypted = allocatePacketBuffer();
    if (decrypted == NULL) {
        Limelog("Video Assembly: malloc() failed\n");
        return false;
    }

    // Replay detection is handled by the check above and in the RTP queue
    if (!PltDecryptMessage(decryptionCtx, ALGORITHM_AES_GCM, CIPHER_FLAG_NO_REPLAY_CHECK, 0, 0,
                           (unsigned char*)StreamConfig.remoteInputAesKey, sizeof(StreamConfig.remoteInputAesKey),
                           encHeader->iv, sizeof(encHeader->iv),
                           encHeader->tag, sizeof(encHeader->tag),
                           (unsigned char*)(encHeader + 1), received->length - sizeof(ENC_VIDEO_HEADER),
                           (unsigned char*)decrypted, &received->length)) {
        Limelog("Failed to decrypt video packet!\n");
        releasePacketBuffer(decrypted);
        return false;
    }

    releasePacketBuffer(received->buffer);
    received->buffer = decrypted;
    return true;
}

// Returns true if the RTP queue took ownership of the packet's buffer.
static bool assemblePacket(PRECEIVED_PACKET received) {
    int minSize = sizeof(RTP_PACKET) + (videoIsEncrypted() ? sizeof(ENC_VIDEO_HEADER) : 0);
    if (received->length < minSize || (videoIsEncrypted() && !decryptPacket(received))) {
        return false;
    }

    // Convert fields to host byte-order
    PRTP_PACKET packet = (PRTP_PACKET)received->buffer;
    packet->sequenceNumber = BE16(packet->sequenceNumber);
    packet->timestamp = BE32(packet->timestamp);
    packet->ssrc = BE32(packet->ssrc);

    PRTPV_QUEUE_ENTRY entry = (PRTPV_QUEUE_ENTRY)&received->buffer[maxDecryptedPacketSize()];
    entry->receiveTimeUs = received->receiveTimeUs;
    return RtpvAddPacket(&rtpQueue, packet, received->length, entry) == RTPF_RET_QUEUED;
}

static void logOldPacket(const RECEIVED_PACKET* oldest, uint64_t now) {
    if (now - oldest->receiveTimeUs > OLD_PACKET_US &&
        (lastOldPacketLogTimeUs == 0 || now - lastOldPacketLogTimeUs >= OLD_PACKET_LOG_INTERVAL_US)) {
        Limelog("Video packets were queued for %d ms before they were processed\n", (int)((now - oldest->receiveTimeUs) / 1000));
        lastOldPacketLogTimeUs = now;
    }
}

// Only a finished frame can take long enough to matter to the rest of the batch, because it may wait on the
// decoder. Reading the clock for every packet would cost more than it adds.
static void assemblePackets(PRECEIVED_PACKET packets, int count) {
    uint64_t now = PltGetMicroseconds();
    logOldPacket(&packets[0], now);

    for (int i = 0; i < count; i++) {
        uint32_t frameNumber = RtpvGetCurrentFrameNumber(&rtpQueue);
        recordPacketAge(&packetAges, now - packets[i].receiveTimeUs);
        if (!assemblePacket(&packets[i])) {
            releasePacketBuffer(packets[i].buffer);
        }
        if (RtpvGetCurrentFrameNumber(&rtpQueue) != frameNumber) {
            now = PltGetMicroseconds();
        }
    }
}

// Returns how long to wait for the next packet
static int handleSilence(int waitedMs) {
    bool networkIsQuiet = waitedMs == QUIET_NETWORK_MS;
    return RtpvReportStalledFrame(&rtpQueue, networkIsQuiet) ? WAIT_FOREVER : QUIET_NETWORK_MS;
}

// Decrypts packets, repairs and reassembles frames and, for direct submit decoders, waits on the decoder.
static void VideoAssemblyThreadProc(void* context) {
    RECEIVED_PACKET batch[PACKET_BATCH_SIZE];
    int waitMs = WAIT_FOREVER;
    int count;

    while ((count = popReceivedPackets(&packetQueue, batch, PACKET_BATCH_SIZE, waitMs)) >= 0) {
        if (count == 0) {
            waitMs = handleSilence(waitMs);
            continue;
        }

        assemblePackets(batch, count);
        waitMs = RtpvHasIncompleteFrame(&rtpQueue) ? STALLED_FRAME_MS : WAIT_FOREVER;
    }
}

void notifyKeyFrameReceived(void) {
    // Remember that we got a full frame successfully
    atomic_store_explicit(&receivedFullFrame, true, memory_order_relaxed);
}

// Decoder thread proc
static void VideoDecoderThreadProc(void* context) {
    while (!PltIsThreadInterrupted(&decoderThread)) {
        VIDEO_FRAME_HANDLE frameHandle;
        PDECODE_UNIT decodeUnit;

        if (!LiWaitForNextVideoFrame(&frameHandle, &decodeUnit)) {
            return;
        }

        LiCompleteVideoFrame(frameHandle, VideoCallbacks.submitDecodeUnit(decodeUnit));
    }
}

static bool usesDecoderThread(void) {
    return (VideoCallbacks.capabilities & (CAPABILITY_DIRECT_SUBMIT | CAPABILITY_PULL_RENDERER)) == 0;
}

static int startReceivePipeline(void) {
    int err = initializePacketQueue(&packetQueue, RTP_RECV_PACKETS_BUFFERED);
    if (err != 0) {
        return err;
    }

    err = PltCreateThread("VideoAssembly", VideoAssemblyThreadProc, NULL, &assemblyThread);
    if (err != 0) {
        destroyPacketQueue(&packetQueue);
        return err;
    }

    err = PltCreateThread("VideoRecv", VideoReceiveThreadProc, NULL, &receiveThread);
    if (err != 0) {
        shutdownPacketQueue(&packetQueue);
        PltJoinThread(&assemblyThread);
        destroyPacketQueue(&packetQueue);
    }
    return err;
}

static void stopReceivePipeline(void) {
    PltInterruptThread(&receiveThread);
    shutdownPacketQueue(&packetQueue);
    PltJoinThread(&receiveThread);
    PltJoinThread(&assemblyThread);
    destroyPacketQueue(&packetQueue);
}

static void stopDecoderThread(void) {
    if (usesDecoderThread()) {
        PltInterruptThread(&decoderThread);
        PltJoinThread(&decoderThread);
    }
}

static void closeRtpSocket(void) {
    if (rtpSocket != INVALID_SOCKET) {
        closeSocket(rtpSocket);
        rtpSocket = INVALID_SOCKET;
    }
}

// Terminate the video stream
void stopVideoStream(void) {
    if (!atomic_load_explicit(&receivedDataFromPeer, memory_order_relaxed)) {
        Limelog("No video traffic was ever received from the host!\n");
    }

    VideoCallbacks.stop();

    // Wake up client code that may be waiting on the decode unit queue
    stopVideoDepacketizer();

    PltInterruptThread(&udpPingThread);
    stopReceivePipeline();
    stopDecoderThread();
    PltJoinThread(&udpPingThread);

    closeRtpSocket();
    VideoCallbacks.cleanup();
}

static int openRtpSocket(void) {
    rtpSocket = bindUdpSocket(RemoteAddr.ss_family, &LocalAddr, AddrLen,
                              RTP_RECV_PACKETS_BUFFERED * maxReceivedPacketSize(),
                              SOCK_QOS_TYPE_VIDEO);
    if (rtpSocket == INVALID_SOCKET) {
        return LastSocketFail();
    }

    // Without a timeout the receive thread would never notice that it should stop
    if (setNonFatalRecvTimeoutMs(rtpSocket, UDP_RECV_POLL_TIMEOUT_MS) < 0) {
        int err = LastSocketFail();
        closeRtpSocket();
        return err;
    }

    enableSocketDropCounter(rtpSocket);
    return 0;
}

// On failure the renderer is stopped first, because it may be what the other threads are waiting on
static int startVideoThreads(void) {
    int err = startReceivePipeline();
    if (err != 0) {
        VideoCallbacks.stop();
        return err;
    }

    if (usesDecoderThread()) {
        err = PltCreateThread("VideoDec", VideoDecoderThreadProc, NULL, &decoderThread);
        if (err != 0) {
            VideoCallbacks.stop();
            stopReceivePipeline();
            return err;
        }
    }

    // Start pinging before reading the first frame so GFE knows where
    // to send UDP data
    err = PltCreateThread("VideoPing", VideoPingThreadProc, NULL, &udpPingThread);
    if (err != 0) {
        VideoCallbacks.stop();
        stopVideoDepacketizer();
        stopReceivePipeline();
        stopDecoderThread();
    }
    return err;
}

// Start the video stream
int startVideoStream(void* rendererContext, int drFlags) {
    int err;

    // This must be called before the decoder thread starts submitting
    // decode units
    LC_ASSERT(NegotiatedVideoFormat != 0);
    err = VideoCallbacks.setup(NegotiatedVideoFormat, StreamConfig.width,
        StreamConfig.height, StreamConfig.fps, rendererContext, drFlags);
    if (err != 0) {
        return err;
    }

    err = openRtpSocket();
    if (err != 0) {
        VideoCallbacks.cleanup();
        return err;
    }

    VideoCallbacks.start();

    err = startVideoThreads();
    if (err != 0) {
        closeRtpSocket();
        VideoCallbacks.cleanup();
    }
    return err;
}

void LiGetRTPVideoStats(PRTP_VIDEO_STATS stats) {
    RtpvGetStats(&rtpQueue, stats);
    stats->packetCountDroppedBySocket = atomic_load_explicit(&packetsDroppedBySocket, memory_order_relaxed);
    stats->packetCountDroppedByQueue = atomic_load_explicit(&packetsDroppedByQueue, memory_order_relaxed);
    stats->packetCountDroppedLocally = stats->packetCountDroppedBySocket + stats->packetCountDroppedByQueue;
}

void LiGetVideoQueueAge(uint32_t* p95Us, uint32_t* p99Us) {
    getPacketAgePercentiles(&packetAges, p95Us, p99Us);
}
