#define _GNU_SOURCE
#include "Limelight-internal.h"
#include "VideoReceiver.h"

int initializePacketQueue(PPACKET_QUEUE queue, int capacity) {
    memset(queue, 0, sizeof(*queue));
    queue->slots = calloc(capacity, sizeof(*queue->slots));
    if (queue->slots == NULL) {
        return -1;
    }
    queue->capacity = capacity;

    int err = PltCreateMutex(&queue->mutex);
    if (err != 0) {
        free(queue->slots);
        return err;
    }

    err = PltCreateConditionVariable(&queue->available, &queue->mutex);
    if (err != 0) {
        PltDeleteMutex(&queue->mutex);
        free(queue->slots);
    }
    return err;
}

void destroyPacketQueue(PPACKET_QUEUE queue) {
    for (int i = 0; i < queue->count; i++) {
        free(queue->slots[(queue->head + i) % queue->capacity].buffer);
    }
    free(queue->slots);
    PltDeleteConditionVariable(&queue->available);
    PltDeleteMutex(&queue->mutex);
}

void shutdownPacketQueue(PPACKET_QUEUE queue) {
    PltLockMutex(&queue->mutex);
    queue->shutdown = true;
    PltUnlockMutex(&queue->mutex);
    PltBroadcastConditionVariable(&queue->available);
}

int pushReceivedPackets(PPACKET_QUEUE queue, const RECEIVED_PACKET* packets, int count) {
    PltLockMutex(&queue->mutex);
    bool wasEmpty = queue->count == 0;
    int room = queue->capacity - queue->count;
    int accepted = count < room ? count : room;
    for (int i = 0; i < accepted; i++) {
        queue->slots[(queue->head + queue->count++) % queue->capacity] = packets[i];
    }
    PltUnlockMutex(&queue->mutex);

    if (wasEmpty && accepted > 0) {
        PltSignalConditionVariable(&queue->available);
    }
    return accepted;
}

// Returns false if the timeout passed
static bool waitForPacketOrShutdown(PPACKET_QUEUE queue, int timeoutMs) {
    if (timeoutMs == WAIT_FOREVER) {
        PltWaitForConditionVariable(&queue->available, &queue->mutex);
        return true;
    }
    return PltTimedWaitForConditionVariable(&queue->available, &queue->mutex, timeoutMs);
}

int popReceivedPackets(PPACKET_QUEUE queue, PRECEIVED_PACKET packets, int maxCount, int timeoutMs) {
    int count = -1;
    bool timedOut = false;

    PltLockMutex(&queue->mutex);
    while (queue->count == 0 && !queue->shutdown && !timedOut) {
        timedOut = !waitForPacketOrShutdown(queue, timeoutMs);
    }
    if (!queue->shutdown) {
        count = queue->count < maxCount ? queue->count : maxCount;
        for (int i = 0; i < count; i++) {
            packets[i] = queue->slots[(queue->head + i) % queue->capacity];
        }
        queue->head = (queue->head + count) % queue->capacity;
        queue->count -= count;
    }
    PltUnlockMutex(&queue->mutex);
    return count;
}

void enableSocketDropCounter(SOCKET s) {
    int enabled = 1;
    if (setsockopt(s, SOL_SOCKET, SO_RXQ_OVFL, &enabled, sizeof(enabled)) < 0) {
        Limelog("setsockopt(SO_RXQ_OVFL) failed: %d\n", LastSocketError());
    }
}

static void readSocketDrops(struct msghdr* message, uint32_t* socketDrops) {
    for (struct cmsghdr* control = CMSG_FIRSTHDR(message); control != NULL; control = CMSG_NXTHDR(message, control)) {
        if (control->cmsg_level == SOL_SOCKET && control->cmsg_type == SO_RXQ_OVFL) {
            memcpy(socketDrops, CMSG_DATA(control), sizeof(*socketDrops));
        }
    }
}

int receivePacketBatch(SOCKET s, PRECEIVED_PACKET packets, int count, int bufferSize, uint32_t* socketDrops) {
    struct mmsghdr messages[PACKET_BATCH_SIZE];
    struct iovec vectors[PACKET_BATCH_SIZE];
    union {
        struct cmsghdr alignment;
        char bytes[CMSG_SPACE(sizeof(uint32_t))];
    } controls[PACKET_BATCH_SIZE];
    int received;

    LC_ASSERT(count <= PACKET_BATCH_SIZE);
    memset(messages, 0, sizeof(*messages) * count);
    for (int i = 0; i < count; i++) {
        vectors[i].iov_base = packets[i].buffer;
        vectors[i].iov_len = bufferSize;
        messages[i].msg_hdr.msg_iov = &vectors[i];
        messages[i].msg_hdr.msg_iovlen = 1;
        messages[i].msg_hdr.msg_control = &controls[i];
        messages[i].msg_hdr.msg_controllen = sizeof(controls[i]);
    }

    // An earlier ICMP Port Unreachable is reported here. The control stream detects a dead host, so ignore it.
    do {
        received = recvmmsg(s, messages, count, MSG_WAITFORONE, NULL);
    } while (received < 0 && LastSocketError() == ECONNREFUSED);

    if (received < 0) {
        int err = LastSocketError();
        return err == EAGAIN || err == EWOULDBLOCK || err == EINTR || err == ETIMEDOUT ? 0 : -1;
    }

    uint64_t now = PltGetMicroseconds();
    for (int i = 0; i < received; i++) {
        packets[i].length = (int)messages[i].msg_len;
        packets[i].receiveTimeUs = now;
        readSocketDrops(&messages[i].msg_hdr, socketDrops);
    }
    return received;
}
