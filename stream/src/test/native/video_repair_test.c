#include "Limelight-internal.h"
#include "VideoReceiver.h"

#include <rs.h>
#include <stdio.h>

#define PACKET_SIZE 1392
#define WIRE_SIZE (PACKET_SIZE + MAX_RTP_HEADER_SIZE)
#define BUFFER_SIZE (WIRE_SIZE + sizeof(RTPV_QUEUE_ENTRY))
#define HEADER_SIZE (MAX_RTP_HEADER_SIZE + sizeof(NV_VIDEO_PACKET))
#define MAX_PACKETS 1023

STREAM_CONFIGURATION StreamConfig = { .packetSize = PACKET_SIZE };
CONNECTION_LISTENER_CALLBACKS ListenerCallbacks;
LiLogMessage LogMessageCb;

typedef struct {
    int frame;
    int block;
    int lastBlock;
    int dataPackets;
    int parityPercentage;
    uint16_t firstSequence;
    int packetCount;
    char packets[MAX_PACKETS][WIRE_SIZE];
} FEC_BLOCK;

static RTP_VIDEO_QUEUE queue;
static FEC_BLOCK block;
static int submitted;
static int damaged;
static int outOfOrder;
static uint16_t lastSequence;
static int packetBuffersAllocated;
static int otherAllocations;
static uint32_t missingBeforeRepair;

void* __real_malloc(size_t size);

void* __wrap_malloc(size_t size) {
    otherAllocations++;
    return __real_malloc(size);
}

void* __real_calloc(size_t count, size_t size);

void* __wrap_calloc(size_t count, size_t size) {
    otherAllocations++;
    return __real_calloc(count, size);
}

char* allocatePacketBuffer(void) {
    packetBuffersAllocated++;
    return __real_malloc(BUFFER_SIZE);
}

void releasePacketBuffer(void* buffer) { free(buffer); }

bool isReferenceFrameInvalidationEnabled(void) { return false; }
void notifyFrameLost(unsigned int frame, bool speculative) { (void)frame; (void)speculative; }
bool notifyFrameStalled(uint32_t frame, bool networkIsQuiet) { (void)frame; (void)networkIsQuiet; return true; }
void connectionSawFrame(uint32_t frame) { (void)frame; }
void countVideoFrameStarted(uint32_t frame) { (void)frame; }
void connectionSendFrameFecStatus(PSS_FRAME_FEC_STATUS status) {
    missingBeforeRepair = BE16(status->missingPacketsBeforeHighestReceived);
}

void queueRtpPacket(PRTPV_QUEUE_ENTRY entry) {
    char* received = (char*)entry->packet;
    char* sent = block.packets[submitted % block.dataPackets];
    PNV_VIDEO_PACKET video = (PNV_VIDEO_PACKET)(received + MAX_RTP_HEADER_SIZE);
    bool intact = entry->packet->sequenceNumber == U16(block.firstSequence + submitted) &&
                  video->frameIndex == (uint32_t)block.frame && entry->length == WIRE_SIZE &&
                  memcmp(received + HEADER_SIZE, sent + HEADER_SIZE, WIRE_SIZE - HEADER_SIZE) == 0;
    damaged += !intact;
    outOfOrder += submitted > 0 && !isBefore16(lastSequence, entry->packet->sequenceNumber);
    lastSequence = entry->packet->sequenceNumber;
    submitted++;
    releasePacketBuffer(entry->packet);
}

static void writeHeaders(int index) {
    PRTP_PACKET rtp = (PRTP_PACKET)block.packets[index];
    PNV_VIDEO_PACKET video = (PNV_VIDEO_PACKET)(block.packets[index] + MAX_RTP_HEADER_SIZE);
    rtp->header = 0x80 | FLAG_EXTENSION;
    rtp->sequenceNumber = U16(block.firstSequence + index);
    rtp->timestamp = block.frame * 1500;
    video->frameIndex = block.frame;
    video->multiFecBlocks = ((block.lastBlock << 2) | block.block) << 4;
    video->fecInfo = ((uint32_t)block.dataPackets << 22) | ((uint32_t)index << 12) | ((uint32_t)block.parityPercentage << 4);
}

static void buildBlock(int dataPackets, int parityPercentage) {
    int parityPackets = (dataPackets * parityPercentage + 99) / 100;
    unsigned char* shards[MAX_PACKETS];

    block.dataPackets = dataPackets;
    block.parityPercentage = parityPercentage;
    block.packetCount = dataPackets + parityPackets;
    memset(block.packets, 0, sizeof(block.packets));
    for (int index = 0; index < block.packetCount; index++) shards[index] = (unsigned char*)block.packets[index];
    for (int index = 0; index < dataPackets; index++) {
        PNV_VIDEO_PACKET video = (PNV_VIDEO_PACKET)(block.packets[index] + MAX_RTP_HEADER_SIZE);
        video->flags = FLAG_CONTAINS_PIC_DATA | (index == 0 ? FLAG_SOF : 0) | (index == dataPackets - 1 ? FLAG_EOF : 0);
        for (int i = HEADER_SIZE; i < WIRE_SIZE; i++) block.packets[index][i] = (char)rand();
    }
    if (parityPackets > 0) {
        reed_solomon* rs = reed_solomon_new(dataPackets, parityPackets);
        reed_solomon_encode(rs, shards, block.packetCount, WIRE_SIZE);
        reed_solomon_release(rs);
    }
    for (int index = 0; index < block.packetCount; index++) writeHeaders(index);
}

static int receive(int index) {
    char* buffer = __real_malloc(BUFFER_SIZE);
    PRTPV_QUEUE_ENTRY entry = (PRTPV_QUEUE_ENTRY)(buffer + WIRE_SIZE);
    memcpy(buffer, block.packets[index], WIRE_SIZE);
    entry->receiveTimeUs = 1;
    int result = RtpvAddPacket(&queue, (PRTP_PACKET)buffer, WIRE_SIZE, entry);
    if (result == RTPF_RET_REJECTED) free(buffer);
    return result;
}

static void startStream(uint16_t firstSequence) {
    RtpvCleanupQueue(&queue);
    RtpvInitializeQueue(&queue);
    queue.nextContiguousSequenceNumber = firstSequence;
    submitted = damaged = outOfOrder = packetBuffersAllocated = otherAllocations = 0;
    block.frame = 1;
    block.block = block.lastBlock = 0;
    block.firstSequence = firstSequence;
}

static int check(bool passed, const char* what) {
    printf("%s: %s\n", passed ? "ok" : "FAILED", what);
    return passed ? 0 : 1;
}

static bool frameArrived(void) { return submitted == block.dataPackets && damaged == 0 && outOfOrder == 0; }

static int repairsLostPackets(void) {
    bool repaired = true;
    for (int lost = 1; lost <= 40; lost += 13) {
        startStream(100);
        buildBlock(200, 20);
        for (int index = 0; index < block.packetCount; index++) {
            bool isLost = index % 5 == 2 && index / 5 < lost;
            if (!isLost) receive(index);
        }
        RTP_VIDEO_STATS stats;
        RtpvGetStats(&queue, &stats);
        repaired &= frameArrived() && stats.packetCountFecRecovered == (uint32_t)lost && missingBeforeRepair == (uint32_t)lost;
    }
    return check(repaired, "lost packets are rebuilt and submitted in order");
}

static int swapWithNeighbour(int index, int packets) {
    int neighbour = index ^ 1;
    return neighbour < packets ? neighbour : index;
}

static int ordersPackets(int packets, uint16_t firstSequence, const char* what) {
    startStream(firstSequence);
    buildBlock(packets, 0);
    int rejectedDuplicates = 0;
    for (int index = packets - 1; index >= 0; index--) {
        int swapped = swapWithNeighbour(index, packets);
        receive(swapped);
        if (index > 0) rejectedDuplicates += receive(swapped) == RTPF_RET_REJECTED;
    }
    return check(frameArrived() && rejectedDuplicates == packets - 1, what);
}

static int repairsEveryBlockOfAFrame(void) {
    startStream(65500);
    block.lastBlock = 2;
    bool waited = true;
    for (block.block = 0; block.block <= block.lastBlock; block.block++) {
        waited &= submitted == 0;
        buildBlock(60, 20);
        for (int index = 0; index < block.packetCount; index++) if (index != 7) receive(index);
        block.firstSequence += block.packetCount;
    }
    return check(waited && submitted == 180 && outOfOrder == 0, "a frame in several blocks is submitted once all of them are repaired");
}

static int keepsGoingAfterALostFrame(void) {
    startStream(10);
    buildBlock(50, 20);
    for (int index = 20; index < 50; index++) receive(index);
    block.frame = 2;
    block.firstSequence += block.packetCount;
    buildBlock(30, 20);
    for (int index = 0; index < block.packetCount; index++) if (index != 3) receive(index);
    return check(frameArrived(), "packets of a lost frame don't end up in the next one");
}

static int allocatesOnlyWhatItRebuilds(void) {
    startStream(1);
    buildBlock(100, 20);
    for (int index = 0; index < block.packetCount; index++) if (index != 50) receive(index);
    printf("%d buffers and %d other allocations for 1 lost packet\n", packetBuffersAllocated, otherAllocations);
    return check(frameArrived() && packetBuffersAllocated == 1, "parity that never arrived gets no buffer") +
           check(otherAllocations == 0, "a repair does not allocate its scratch arrays");
}

static FEC_REPORT report;

static void startCounting(void) {
    startStream(10);
    resetFecReports();
    takeFecReport(1, &report);
}

static bool counted(uint32_t data, uint32_t parity, uint32_t missing, uint16_t unrecovered) {
    return takeFecReport(1001, &report) && report.dataPackets == data && report.parityPackets == parity &&
           report.missingPackets == missing && report.unrecoveredBlocks == unrecovered;
}

static int countsRepairedBlocks(void) {
    startCounting();
    buildBlock(50, 20);
    for (int index = 0; index < block.packetCount; index++) if (index != 7 && index != 9) receive(index);
    return check(counted(50, 2, 2, 0), "a repaired block counts what was lost and not the parity still on its way");
}

static int countsCleanBlocks(void) {
    startCounting();
    buildBlock(50, 20);
    for (int index = 0; index < block.packetCount; index++) receive(index);
    return check(counted(50, 0, 0, 0), "a block without losses counts no parity");
}

static int countsBlocksBeyondRepair(void) {
    startCounting();
    buildBlock(50, 20);
    for (int index = 20; index < 50; index++) receive(index);
    block.frame = 2;
    block.firstSequence += block.packetCount;
    buildBlock(30, 20);
    for (int index = 0; index < 30; index++) receive(index);
    return check(counted(80, 10, 30, 1), "a block beyond repair counts whole");
}

static int countsBlocksThatNeverArrived(void) {
    startCounting();
    block.lastBlock = 2;
    buildBlock(60, 20);
    for (int index = 0; index < 60; index++) receive(index);
    block.frame = 2;
    block.block = 1;
    block.firstSequence += 3 * block.packetCount;
    buildBlock(60, 20);
    receive(0);
    return check(counted(240, 36, 216, 3), "the blocks missing before and after a seen one count as lost");
}

static int summarizesDamagedBlocks(void) {
    char summary[512];
    startStream(10);
    resetLossSummary();
    takeLossSummary(1, summary, sizeof(summary));
    buildBlock(50, 20);
    for (int index = 0; index < block.packetCount; index++) if (index != 7 && index != 9) receive(index);
    block.frame = 2;
    block.firstSequence += block.packetCount;
    buildBlock(50, 20);
    for (int index = 20; index < 50; index++) receive(index);
    block.frame = 3;
    block.firstSequence += block.packetCount;
    buildBlock(50, 20);
    receive(0);
    return check(takeLossSummary(5001, summary, sizeof(summary)) &&
                 strstr(summary, "2 with loss, 1 repaired, 1 lost") != NULL, "the log tells repaired blocks from lost ones");
}

int main(void) {
    int failures = countsRepairedBlocks() +
                   summarizesDamagedBlocks() +
                   countsCleanBlocks() +
                   countsBlocksBeyondRepair() +
                   countsBlocksThatNeverArrived() +
                   repairsLostPackets() +
                   ordersPackets(200, 300, "reordered packets are submitted in order and duplicates rejected") +
                   ordersPackets(MAX_PACKETS, 65000, "the largest frame without parity survives reordering and sequence wrap") +
                   repairsEveryBlockOfAFrame() +
                   keepsGoingAfterALostFrame() +
                   allocatesOnlyWhatItRebuilds();
    RtpvCleanupQueue(&queue);
    return failures == 0 ? 0 : 1;
}
