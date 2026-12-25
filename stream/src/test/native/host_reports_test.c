#include "Limelight-internal.h"

#include <stdio.h>

static int check(bool passed, const char* what) {
    printf("%s: %s\n", passed ? "ok" : "FAILED", what);
    return passed ? 0 : 1;
}

static bool takes(const char* sdp, bool phase, bool fec) {
    readHostMessages(sdp);
    return HostTakesPhaseReports == phase && HostTakesFecReports == fec;
}

static int readsWhatTheHostTakes(void) {
    return check(takes("a=x-rl-roaming:1\na=x-rl-control:0x5532,0x5530,0x5539\na=other:1\n", true, true), "finds both messages") +
           check(takes("a=x-rl-control:0x5530\r\na=other:0x5539\r\n", true, false), "stops at the end of the line") +
           check(takes("a=x-rl-control:0x5539", false, true), "the list may end the description") +
           check(takes("a=x-rl-control:0x55301,junk,0x5539\n", false, false), "ignores other numbers and stops at junk") +
           check(takes("a=x-rl-control:\n", false, false), "an empty list has no messages") +
           check(takes("a=x-ow-video.liveBitrate:1\n", false, false), "other hosts take none");
}

static int describesTheDisplay(void) {
    static const uint8_t expected[] = { 1, 0, 30, 0, 0x2B, 0x50, 0xFE, 0, 0xE0, 0x5E, 0xF8, 0xFF, 0x80, 0x84, 0x1E, 0 };
    PHASE_REPORT report = makePhaseReport(30, 16666667, -500000, 2000000);
    return check(sizeof(report) == sizeof(expected) && memcmp(&report, expected, sizeof(expected)) == 0,
                 "a phase report has the layout the host reads");
}

static int reportsOnceASecond(void) {
    static const uint8_t expected[] = { 1, 0, 0, 0, 1, 0, 0, 0, 0xE8, 3, 0, 0, 200, 0, 0, 0, 30, 0, 0, 0, 2, 0, 0xDC, 5 };
    FEC_REPORT report;
    resetFecReports();
    int failures = check(!takeFecReport(5000, &report), "the first call starts the interval");
    countFecBlocks(1, 10, 2, 1, false);
    failures += check(!takeFecReport(5999, &report), "waits for a full second");
    failures += check(takeFecReport(6000, &report) && report.sequence == 0, "then reports");
    countFecBlocks(2, 500, 100, 15, true);
    failures += check(takeFecReport(7500, &report) && sizeof(report) == sizeof(expected) &&
                      memcmp(&report, expected, sizeof(expected)) == 0, "an FEC report has the layout the host reads");
    failures += check(!takeFecReport(8500, &report), "says nothing without video");
    countFecBlocks(1, 10, 2, 1, false);
    failures += check(!takeFecReport(14000, &report), "drops counts from too long an interval");
    failures += check(!takeFecReport(15000, &report), "and does not carry them over");
    return failures;
}

int main(void) {
    return readsWhatTheHostTakes() + describesTheDisplay() + reportsOnceASecond() == 0 ? 0 : 1;
}
