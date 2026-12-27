#include "Limelight-internal.h"

#include <stdio.h>

static char text[512];

static int check(bool passed, const char* what) {
    printf("%s: %s\n", passed ? "ok" : "FAILED", what);
    return passed ? 0 : 1;
}

static bool says(const char* part) {
    bool found = strstr(text, part) != NULL;
    if (!found) printf("missing \"%s\" in \"%s\"\n", part, text);
    return found;
}

static void start(void) {
    resetLossSummary();
    takeLossSummary(1000, text, sizeof(text));
}

static int summarizesBlocks(void) {
    start();
    countBlocksInSummary(3, 30, 0, 0, false);
    countBlocksInSummary(1, 30, 2, 3, false);
    countBlocksInSummary(1, 30, 10, 10, false);
    countBlocksInSummary(1, 30, 12, 21, true);
    int failures = check(!takeLossSummary(5999, text, sizeof(text)), "waits five seconds");
    failures += check(takeLossSummary(6000, text, sizeof(text)) &&
                      says("Losses in 5.0 s: 6 blocks, 3 with loss, 2 repaired, 1 lost;"), "tells repaired blocks from lost ones");
    failures += check(says("packets 180 data + 24 parity, 170 received;"), "counts the packets");
    failures += check(says("missing share repaired <10% 1, <20% 0, <30% 1, <40% 0, <50% 0, more 0;") &&
                      says("lost <10% 0, <20% 0, <30% 0, <40% 0, <50% 0, more 1;"), "sorts blocks by the share that was missing");
    failures += check(says("no recoveries"), "says when nothing had to recover");
    failures += check(!takeLossSummary(11000, text, sizeof(text)), "says nothing without video");
    return failures;
}

static int timesRecoveries(void) {
    start();
    countBlocksInSummary(1, 30, 0, 0, false);
    videoRecoveryRequested(1000);
    videoFrameUsable(1900);
    videoFrameUsable(2000);
    videoRecoveryRequested(2100);
    videoRecoveryRequested(2130);
    videoFrameUsable(2149);
    videoFrameUsable(2166);
    videoRecoveryRequested(3000);
    videoFrameUsable(3128);
    videoRecoveryRequested(4000);
    videoFrameUsable(4030);
    int failures = check(takeLossSummary(6000, text, sizeof(text)) && says("3 recoveries, median 49 ms, worst 128 ms"),
                         "times each recovery from its first request, without the one that starts the stream");
    countBlocksInSummary(1, 30, 0, 0, false);
    videoRecoveryRequested(6500);
    failures += check(takeLossSummary(11000, text, sizeof(text)) && says("no recoveries"), "leaves out a recovery that goes on");
    countBlocksInSummary(1, 30, 0, 0, false);
    videoFrameUsable(12500);
    failures += check(takeLossSummary(16000, text, sizeof(text)) && says("1 recoveries, median 2000 ms, worst 2000 ms"),
                      "counts it once it is over, as at most two seconds");
    return failures;
}

static int startsOver(void) {
    start();
    videoFrameUsable(1000);
    videoRecoveryRequested(1100);
    countBlocksInSummary(1, 30, 10, 20, true);
    start();
    countBlocksInSummary(1, 30, 0, 0, false);
    videoFrameUsable(1200);
    return check(takeLossSummary(6000, text, sizeof(text)) && says("1 blocks, 0 with loss") && says("no recoveries"),
                 "a new stream forgets the last one");
}

int main(void) {
    return summarizesBlocks() + timesRecoveries() + startsOver() == 0 ? 0 : 1;
}
