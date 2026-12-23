#pragma once

#include "Platform.h"
#include "PlatformSockets.h"
#include "PlatformThreads.h"

#define PACKET_BATCH_SIZE 64

typedef struct _RECEIVED_PACKET {
    char* buffer;
    int length;
    uint64_t receiveTimeUs;
} RECEIVED_PACKET, *PRECEIVED_PACKET;

// Hands packets from the thread that drains the socket to the one that decrypts, repairs and decodes them.
typedef struct _PACKET_QUEUE {
    PLT_MUTEX mutex;
    PLT_COND available;
    PRECEIVED_PACKET slots;
    int capacity;
    int head;
    int count;
    bool shutdown;
} PACKET_QUEUE, *PPACKET_QUEUE;

int initializePacketQueue(PPACKET_QUEUE queue, int capacity);
void destroyPacketQueue(PPACKET_QUEUE queue);
void shutdownPacketQueue(PPACKET_QUEUE queue);

// Takes ownership of the buffers of the packets it accepts and returns how many that was.
int pushReceivedPackets(PPACKET_QUEUE queue, const RECEIVED_PACKET* packets, int count);

#define WAIT_FOREVER -1

// Waits for at least one packet. Returns the number of packets, 0 on timeout or -1 once the queue is shut
// down. The caller owns the buffers.
int popReceivedPackets(PPACKET_QUEUE queue, PRECEIVED_PACKET packets, int maxCount, int timeoutMs);

void enableSocketDropCounter(SOCKET s);

// Fills the packets' buffers with whatever has arrived, waiting for the first one. Returns the number of
// packets, 0 on timeout or -1 on error. socketDrops gets the number of packets the kernel has discarded
// since the socket was opened because its buffer was full.
int receivePacketBatch(SOCKET s, PRECEIVED_PACKET packets, int count, int bufferSize, uint32_t* socketDrops);
