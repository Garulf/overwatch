#include "Limelight-internal.h"

// Hosts list the control messages they take in this line of their stream description
#define HOST_MESSAGES_ATTRIBUTE "a=x-rl-control:"

#define REPORT_VERSION 1

// Hosts refuse reports about a shorter or longer time
#define FEC_REPORT_INTERVAL_MS 1000
#define FEC_REPORT_MAX_INTERVAL_MS 5000

bool HostTakesPhaseReports;
bool HostTakesFecReports;

// Counted by the thread that assembles frames and taken by the one that sends the reports
static atomic_uint dataPackets;
static atomic_uint parityPackets;
static atomic_uint missingPackets;
static atomic_uint unrecoveredBlocks;

// Only the thread that sends the reports uses these
static uint64_t intervalStartMs;
static uint32_t nextSequence;

static bool listsMessage(const char* sdp, uint16_t type) {
    const char* list = strstr(sdp, HOST_MESSAGES_ATTRIBUTE);
    if (list == NULL) {
        return false;
    }

    const char* next = list + strlen(HOST_MESSAGES_ATTRIBUTE);
    char* end;
    for (;; next = end + 1) {
        unsigned long listed = strtoul(next, &end, 16);
        if (end != next && listed == type) {
            return true;
        }
        if (*end != ',') {
            return false;
        }
    }
}

void readHostMessages(const char* sdp) {
    HostTakesPhaseReports = listsMessage(sdp, PHASE_REPORT_PTYPE);
    HostTakesFecReports = listsMessage(sdp, FEC_REPORT_PTYPE);
}

void resetFecReports(void) {
    atomic_store_explicit(&dataPackets, 0, memory_order_relaxed);
    atomic_store_explicit(&parityPackets, 0, memory_order_relaxed);
    atomic_store_explicit(&missingPackets, 0, memory_order_relaxed);
    atomic_store_explicit(&unrecoveredBlocks, 0, memory_order_relaxed);
    intervalStartMs = 0;
    nextSequence = 0;
}

void countFecBlocks(uint32_t blocks, uint32_t data, uint32_t parity, uint32_t missing, bool unrecovered) {
    atomic_fetch_add_explicit(&dataPackets, blocks * data, memory_order_relaxed);
    atomic_fetch_add_explicit(&parityPackets, blocks * parity, memory_order_relaxed);
    if (unrecovered) {
        atomic_fetch_add_explicit(&unrecoveredBlocks, blocks, memory_order_relaxed);
    }

    // Last, because hosts refuse a report with more packets missing than sent
    atomic_fetch_add_explicit(&missingPackets, blocks * missing, memory_order_release);

    countBlocksInSummary(blocks, data, parity, missing, unrecovered);
}

bool takeFecReport(uint64_t nowMs, PFEC_REPORT report) {
    if (intervalStartMs == 0) {
        intervalStartMs = nowMs;
        return false;
    }

    uint64_t intervalMs = nowMs - intervalStartMs;
    if (intervalMs < FEC_REPORT_INTERVAL_MS) {
        return false;
    }
    intervalStartMs = nowMs;

    uint32_t missing = atomic_exchange_explicit(&missingPackets, 0, memory_order_acquire);
    uint32_t unrecovered = atomic_exchange_explicit(&unrecoveredBlocks, 0, memory_order_relaxed);
    uint32_t data = atomic_exchange_explicit(&dataPackets, 0, memory_order_relaxed);
    uint32_t parity = atomic_exchange_explicit(&parityPackets, 0, memory_order_relaxed);
    if (data == 0 || intervalMs > FEC_REPORT_MAX_INTERVAL_MS) {
        return false;
    }

    *report = (FEC_REPORT){
        .version = REPORT_VERSION,
        .sequence = LE32(nextSequence),
        .dataPackets = LE32(data),
        .parityPackets = LE32(parity),
        .missingPackets = LE32(missing),
        .unrecoveredBlocks = LE16((uint16_t)(unrecovered < UINT16_MAX ? unrecovered : UINT16_MAX)),
        .intervalMs = LE16((uint16_t)intervalMs),
    };
    nextSequence++;
    return true;
}

PHASE_REPORT makePhaseReport(uint16_t frames, uint32_t periodNs, int32_t leadNs, uint32_t spreadNs) {
    return (PHASE_REPORT){
        .version = REPORT_VERSION,
        .frames = LE16(frames),
        .periodNs = LE32(periodNs),
        .leadNs = (int32_t)LE32((uint32_t)leadNs),
        .spreadNs = LE32(spreadNs),
    };
}
