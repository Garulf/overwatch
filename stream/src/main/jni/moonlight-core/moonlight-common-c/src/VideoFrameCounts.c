#include "Limelight-internal.h"

// Only the thread that assembles frames uses these two
static uint32_t currentFrame;
static uint32_t arrivedFrames;

static atomic_uint finishedFrameCount;
static atomic_uint lostFrameCount;

void resetVideoFrameCounts(void) {
    currentFrame = 0;
    arrivedFrames = 0;
    atomic_store_explicit(&finishedFrameCount, 0, memory_order_relaxed);
    atomic_store_explicit(&lostFrameCount, 0, memory_order_relaxed);
}

// The first packet of a frame means the frames before it are finished: they arrived by now or never will
void countVideoFrameStarted(uint32_t frameIndex) {
    if (currentFrame != 0 && isBefore32(currentFrame, frameIndex)) {
        uint32_t finished = frameIndex - currentFrame;
        uint32_t lost = arrivedFrames < finished ? finished - arrivedFrames : 0;
        atomic_fetch_add_explicit(&lostFrameCount, lost, memory_order_relaxed);
        atomic_fetch_add_explicit(&finishedFrameCount, finished, memory_order_relaxed);
        arrivedFrames = 0;
    }
    currentFrame = frameIndex;
}

void countVideoFrameArrived(void) {
    arrivedFrames++;
}

void LiGetVideoFrameCounts(uint32_t* finished, uint32_t* lost) {
    *finished = atomic_load_explicit(&finishedFrameCount, memory_order_relaxed);
    *lost = atomic_load_explicit(&lostFrameCount, memory_order_relaxed);
}
