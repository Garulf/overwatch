#include "InputStream.c"

#include <limits.h>
#include <pthread.h>
#include <stdio.h>
#include <time.h>
#include <unistd.h>

#define MAX_SENT 512
#define PATIENCE_SECONDS 10
#define HANG_LIMIT_SECONDS 90
#define HAPTICS_PACKETS 1

LiLogMessage LogMessageCb;
int AppVersionQuad[4] = { 7, 1, 450, -1 };
CONNECTION_LISTENER_CALLBACKS ListenerCallbacks;
uint32_t SunshineFeatureFlags;

static pthread_mutex_t hostLock = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t hostChanged = PTHREAD_COND_INITIALIZER;
static int sendsAllowed;
static int sendsStarted;
static int sentCount;
static int controllerCount;
static int terminations;
static bool sendsFail;
static NV_MULTI_CONTROLLER_PACKET controllerPackets[MAX_SENT];

static int failures;

int sendInputPacketOnControlStream(unsigned char* data, unsigned int length, uint8_t channelId, uint32_t flags, bool moreData) {
    int result = -1;
    pthread_mutex_lock(&hostLock);
    sendsStarted++;
    pthread_cond_broadcast(&hostChanged);
    while (sendsAllowed == 0) pthread_cond_wait(&hostChanged, &hostLock);
    sendsAllowed--;
    if (!sendsFail) {
        if (((PNV_INPUT_HEADER)data)->magic == LE32(MULTI_CONTROLLER_MAGIC) && controllerCount < MAX_SENT) {
            memcpy(&controllerPackets[controllerCount++], data, sizeof(NV_MULTI_CONTROLLER_PACKET));
        }
        sentCount++;
        result = 0;
    }
    pthread_cond_broadcast(&hostChanged);
    pthread_mutex_unlock(&hostLock);
    return result;
}

void flushInputOnControlStream(void) {}
bool isControlDataInTransit(void) { return false; }

static void connectionTerminated(int errorCode) {
    pthread_mutex_lock(&hostLock);
    terminations++;
    pthread_cond_broadcast(&hostChanged);
    pthread_mutex_unlock(&hostLock);
}

static void quietLog(const char* format, ...) {}

static void check(bool passed, const char* what) {
    printf("%s: %s\n", passed ? "ok" : "FAILED", what);
    if (!passed) failures++;
}

static bool waitUntil(const int* counter, int target) {
    struct timespec deadline;
    bool reached;
    clock_gettime(CLOCK_REALTIME, &deadline);
    deadline.tv_sec += PATIENCE_SECONDS;
    pthread_mutex_lock(&hostLock);
    while (*counter < target && pthread_cond_timedwait(&hostChanged, &hostLock, &deadline) == 0) {}
    reached = *counter >= target;
    pthread_mutex_unlock(&hostLock);
    return reached;
}

static void allowSends(int count) {
    pthread_mutex_lock(&hostLock);
    sendsAllowed = count;
    pthread_cond_broadcast(&hostChanged);
    pthread_mutex_unlock(&hostLock);
}

// Starts a connection whose first send is stuck, so nothing leaves the queue until the test allows it.
static void connectToStuckHost(void) {
    sendsAllowed = sendsStarted = sentCount = controllerCount = terminations = 0;
    sendsFail = false;
    initializeInputStream();
    startInputStream();
    check(waitUntil(&sendsStarted, HAPTICS_PACKETS), "the host holds up the first packet");
}

static void disconnect(void) {
    stopInputStream();
    destroyInputStream();
}

static int pad(int controller, int mask, int buttons, short leftStickX) {
    return LiSendMultiControllerEvent(controller, mask, buttons, 0, 0, leftStickX, 0, 0, 0);
}

static void fillQueue(void) {
    int queued = 0;
    while (queued <= MAX_QUEUED_INPUT_PACKETS && LiSendMouseButtonEvent(BUTTON_ACTION_PRESS, BUTTON_LEFT) == 0) queued++;
    check(LbqGetItemCount(&packetQueue) == MAX_QUEUED_INPUT_PACKETS, "the input queue is full");
}

static bool sawController(int index, int controller, int mask, int buttons, short leftStickX) {
    PNV_MULTI_CONTROLLER_PACKET packet = &controllerPackets[index];
    return index < controllerCount && packet->controllerNumber == LE16(controller) &&
           packet->activeGamepadMask == LE16(mask) && packet->buttonFlags == LE16(buttons) &&
           packet->leftStickX == LE16(leftStickX);
}

static void finalReleaseArrives(void) {
    connectToStuckHost();
    pad(0, 1, A_FLAG, 0);
    fillQueue();
    check(pad(0, 1, 0, 0) == 0, "a release is accepted while the queue is full");
    allowSends(INT_MAX);
    check(waitUntil(&sentCount, HAPTICS_PACKETS + MAX_QUEUED_INPUT_PACKETS + 1), "the release is sent without more input");
    disconnect();
    check(controllerCount == 2 && sawController(0, 0, 1, A_FLAG, 0) && sawController(1, 0, 1, 0, 0),
          "the host sees the press, then the release");
}

static void latestStateOfEachControllerArrives(void) {
    connectToStuckHost();
    pad(0, 3, A_FLAG, 0);
    pad(1, 3, B_FLAG, 0);
    fillQueue();
    pad(0, 3, A_FLAG | B_FLAG, 100);
    pad(0, 3, 0, 200);
    pad(0, 3, 0, 300);
    pad(1, 1, 0, 0);
    allowSends(INT_MAX);
    check(waitUntil(&sentCount, HAPTICS_PACKETS + MAX_QUEUED_INPUT_PACKETS + 2), "both controllers catch up");
    disconnect();
    check(controllerCount == 4 && sawController(2, 0, 1, 0, 300) && sawController(3, 1, 1, 0, 0),
          "the host gets only the latest state and the current controllers");
}

static void newerStateStaysLast(void) {
    connectToStuckHost();
    pad(0, 1, A_FLAG, 0);
    fillQueue();
    pad(0, 1, 0, 0);
    allowSends(1);
    check(waitUntil(&sendsStarted, HAPTICS_PACKETS + 1), "one packet leaves the queue");
    check(LbqGetItemCount(&packetQueue) == MAX_QUEUED_INPUT_PACKETS, "the release takes the free place");
    pad(0, 1, B_FLAG, 0);
    allowSends(INT_MAX);
    check(waitUntil(&sentCount, HAPTICS_PACKETS + MAX_QUEUED_INPUT_PACKETS + 2), "the next press is sent too");
    disconnect();
    check(controllerCount == 3 && sawController(0, 0, 1, A_FLAG, 0) && sawController(1, 0, 1, 0, 0) &&
              sawController(2, 0, 1, B_FLAG, 0),
          "the host sees every change in order");
}

static void* stopStream(void* context) {
    stopInputStream();
    return NULL;
}

static bool isDraining(void) {
    bool draining;
    PltLockMutex(&packetQueue.mutex);
    draining = packetQueue.draining;
    PltUnlockMutex(&packetQueue.mutex);
    return draining;
}

static void releaseArrivesWhileStopping(void) {
    pthread_t stopper;
    connectToStuckHost();
    pad(0, 1, A_FLAG, 0);
    fillQueue();
    pad(0, 1, 0, 0);
    pthread_create(&stopper, NULL, stopStream, NULL);
    while (!isDraining()) usleep(1000);
    allowSends(INT_MAX);
    pthread_join(stopper, NULL);
    destroyInputStream();
    check(sentCount == HAPTICS_PACKETS + MAX_QUEUED_INPUT_PACKETS + 1 && controllerCount == 2 &&
              sawController(1, 0, 1, 0, 0),
          "a waiting release is sent before the stream stops");
}

static void reconnectStartsClean(void) {
    connectToStuckHost();
    pad(0, 1, A_FLAG, 0);
    fillQueue();
    pad(0, 1, 0, 0);
    sendsFail = true;
    allowSends(INT_MAX);
    check(waitUntil(&terminations, 1), "the connection fails");
    check(pad(0, 1, B_FLAG, 0) == 0, "input after the failure doesn't block");
    disconnect();

    connectToStuckHost();
    allowSends(INT_MAX);
    LiSendMouseButtonEvent(BUTTON_ACTION_PRESS, BUTTON_LEFT);
    check(waitUntil(&sentCount, HAPTICS_PACKETS + 1), "the new connection sends input");
    disconnect();
    check(sentCount == HAPTICS_PACKETS + 1 && controllerCount == 0, "nothing from the old connection is sent");
}

int main(void) {
    setvbuf(stdout, NULL, _IOLBF, 0);
    alarm(HANG_LIMIT_SECONDS);
    LogMessageCb = quietLog;
    ListenerCallbacks.connectionTerminated = connectionTerminated;
    finalReleaseArrives();
    latestStateOfEachControllerArrives();
    newerStateStaysLast();
    releaseArrivesWhileStopping();
    reconnectStartsClean();
    return failures ? 1 : 0;
}
