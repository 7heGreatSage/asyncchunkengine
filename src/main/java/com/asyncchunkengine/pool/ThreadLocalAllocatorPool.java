package com.asyncchunkengine.pool;

import net.minecraft.client.render.chunk.BlockBufferAllocatorStorage;

import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Per-worker reusable BlockBufferAllocatorStorage pool.
 * Eliminates global allocator lock contention and avoids off-heap churn per section rebuild.
 */
public final class ThreadLocalAllocatorPool {
    private static final ConcurrentLinkedQueue<BlockBufferAllocatorStorage> ALL_ALLOCATORS =
        new ConcurrentLinkedQueue<>();

    private static final ThreadLocal<BlockBufferAllocatorStorage> THREAD_ALLOCATOR =
        ThreadLocal.withInitial(() -> {
            BlockBufferAllocatorStorage storage = new BlockBufferAllocatorStorage();
            ALL_ALLOCATORS.add(storage);
            return storage;
        });

    private ThreadLocalAllocatorPool() {}

    public static BlockBufferAllocatorStorage acquire() {
        BlockBufferAllocatorStorage storage = THREAD_ALLOCATOR.get();
        storage.reset();
        return storage;
    }

    public static void closeAll() {
        BlockBufferAllocatorStorage storage;
        while ((storage = ALL_ALLOCATORS.poll()) != null) {
            storage.close();
        }
        THREAD_ALLOCATOR.remove();
    }
}
