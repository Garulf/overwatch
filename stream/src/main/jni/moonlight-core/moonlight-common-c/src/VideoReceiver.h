#pragma once

#include "Platform.h"
#include "PlatformSockets.h"
#include "PlatformThreads.h"

#include <stdatomic.h>

#define PACKET_BATCH_SIZE 64

typedef struct _RECEIVED_PACKET {
    char* buffer;
    int length;
    uint64_t receiveTimeUs;
} RECEIVED_PACKET, *PRECEIVED_PACKET;

// Buffers for received and repaired packets. Up to MAX_IDLE_PACKET_BUFFERS released ones are kept for the next
// burst, which covers a large frame. Any thread may allocate and release between initialize and destroy.
#define MAX_IDLE_PACKET_BUFFERS 512

void initializePacketBuffers(int bufferSize);

// Every buffer must have been released, or be freed by the caller.
void destroyPacketBuffers(void);

// Returns NULL when out of memory.
char* allocatePacketBuffer(void);

// Gives each packet without a buffer a new one. Returns false when out of memory.
bool allocateMissingPacketBuffers(PRECEIVED_PACKET packets, int count);

// Only takes buffers from the two functions above. Ignores NULL.
void releasePacketBuffer(void* buffer);

// How long the latest packets waited between the socket and assembly. One thread records, any thread reads.
#define PACKET_AGE_SAMPLES 4096

typedef struct _PACKET_AGES {
    atomic_uint samplesUs[PACKET_AGE_SAMPLES];
    atomic_uint recorded;
} PACKET_AGES, *PPACKET_AGES;

void resetPacketAges(PPACKET_AGES ages);
void recordPacketAge(PPACKET_AGES ages, uint64_t ageUs);

// Both are 0 before the first packet.
void getPacketAgePercentiles(PPACKET_AGES ages, uint32_t* p95Us, uint32_t* p99Us);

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
