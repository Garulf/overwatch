#include "Limelight-internal.h"

#define SUMMARY_INTERVAL_MS 5000

// Blocks sorted by the share of their packets that was missing, in steps of 10%. The last one takes the rest.
#define SHARES 6

#define LONGEST_RECOVERY_MS 2000

typedef struct _MISSING_SHARES {
    atomic_uint blocks[SHARES];
} MISSING_SHARES;

// Counted by the threads that receive video and request recovery, and taken by the one that logs the summary
static atomic_uint cleanBlocks;
static MISSING_SHARES repaired;
static MISSING_SHARES lost;
static atomic_uint dataPackets;
static atomic_uint parityPackets;
static atomic_uint missingPackets;
static atomic_uint recoveriesByMs[LONGEST_RECOVERY_MS + 1];
static atomic_uint_least64_t recoveryStartMs; // 0 when there is nothing to recover from
static atomic_bool pictureStarted;

// Only the thread that logs the summary uses this
static uint64_t intervalStartMs;

static uint32_t take(atomic_uint* count) {
    return atomic_exchange_explicit(count, 0, memory_order_relaxed);
}

static void add(atomic_uint* count, uint32_t amount) {
    atomic_fetch_add_explicit(count, amount, memory_order_relaxed);
}

void resetLossSummary(void) {
    take(&cleanBlocks);
    take(&dataPackets);
    take(&parityPackets);
    take(&missingPackets);
    for (int i = 0; i < SHARES; i++) {
        take(&repaired.blocks[i]);
        take(&lost.blocks[i]);
    }
    for (int i = 0; i <= LONGEST_RECOVERY_MS; i++) {
        take(&recoveriesByMs[i]);
    }
    atomic_store(&recoveryStartMs, 0);
    atomic_store(&pictureStarted, false);
    intervalStartMs = 0;
}

void countBlocksInSummary(uint32_t blocks, uint32_t data, uint32_t parity, uint32_t missing, bool unrecovered) {
    add(&dataPackets, blocks * data);
    add(&parityPackets, blocks * parity);
    add(&missingPackets, blocks * missing);
    if (missing == 0 && !unrecovered) {
        add(&cleanBlocks, blocks);
        return;
    }

    uint32_t share = missing * 10 / (data + parity);
    MISSING_SHARES* shares = unrecovered ? &lost : &repaired;
    add(&shares->blocks[share < SHARES ? share : SHARES - 1], blocks);
}

// Later requests for the same loss don't start it over. The request for the first picture is no recovery.
void videoRecoveryRequested(uint64_t nowMs) {
    uint_least64_t none = 0;
    if (atomic_load(&pictureStarted)) {
        atomic_compare_exchange_strong(&recoveryStartMs, &none, nowMs);
    }
}

void videoFrameUsable(uint64_t nowMs) {
    atomic_store(&pictureStarted, true);
    uint64_t startMs = atomic_exchange(&recoveryStartMs, 0);
    if (startMs != 0) {
        uint64_t tookMs = nowMs > startMs ? nowMs - startMs : 0;
        add(&recoveriesByMs[tookMs < LONGEST_RECOVERY_MS ? tookMs : LONGEST_RECOVERY_MS], 1);
    }
}

static uint32_t takeShares(MISSING_SHARES* shares, char* text, size_t size) {
    uint32_t counts[SHARES];
    uint32_t total = 0;
    for (int i = 0; i < SHARES; i++) {
        counts[i] = take(&shares->blocks[i]);
        total += counts[i];
    }
    snprintf(text, size, "<10%% %u, <20%% %u, <30%% %u, <40%% %u, <50%% %u, more %u",
             counts[0], counts[1], counts[2], counts[3], counts[4], counts[5]);
    return total;
}

static void takeRecoveries(char* text, size_t size) {
    static uint32_t counts[LONGEST_RECOVERY_MS + 1];
    uint32_t total = 0;
    int worst = 0;
    for (int ms = 0; ms <= LONGEST_RECOVERY_MS; ms++) {
        counts[ms] = take(&recoveriesByMs[ms]);
        total += counts[ms];
        worst = counts[ms] > 0 ? ms : worst;
    }
    if (total == 0) {
        snprintf(text, size, "no recoveries");
        return;
    }

    int median = 0;
    for (uint32_t seen = counts[0]; seen * 2 < total; seen += counts[median]) {
        median++;
    }
    snprintf(text, size, "%u recoveries, median %d ms, worst %d ms", total, median, worst);
}

bool takeLossSummary(uint64_t nowMs, char* text, size_t size) {
    if (intervalStartMs == 0) {
        intervalStartMs = nowMs;
        return false;
    }

    uint64_t intervalMs = nowMs - intervalStartMs;
    if (intervalMs < SUMMARY_INTERVAL_MS) {
        return false;
    }
    intervalStartMs = nowMs;

    char repairedShares[96], lostShares[96], recoveries[64];
    uint32_t repairedBlocks = takeShares(&repaired, repairedShares, sizeof(repairedShares));
    uint32_t lostBlocks = takeShares(&lost, lostShares, sizeof(lostShares));
    uint32_t damaged = repairedBlocks + lostBlocks;
    uint32_t blocks = take(&cleanBlocks) + damaged;
    uint32_t missing = take(&missingPackets);
    uint32_t data = take(&dataPackets);
    uint32_t parity = take(&parityPackets);
    takeRecoveries(recoveries, sizeof(recoveries));
    if (blocks == 0) {
        return false;
    }

    snprintf(text, size, "Losses in %u.%u s: %u blocks, %u with loss, %u repaired, %u lost; "
             "packets %u data + %u parity, %u received; missing share repaired %s; lost %s; %s",
             (uint32_t)(intervalMs / 1000), (uint32_t)(intervalMs % 1000 / 100), blocks, damaged, repairedBlocks, lostBlocks,
             data, parity, data + parity - missing, repairedShares, lostShares, recoveries);
    return true;
}
