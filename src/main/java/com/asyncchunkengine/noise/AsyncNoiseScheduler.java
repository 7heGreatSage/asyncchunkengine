package com.asyncchunkengine.noise;

import com.asyncchunkengine.config.ModConfig;
import com.asyncchunkengine.pool.AsyncWorkerPool;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.Chunk;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Deduplicates and schedules terrain noise calculations on the dedicated
 * asyncchunk-noise-* pool instead of blocking the main tick or shared workers.
 */
public final class AsyncNoiseScheduler {
    private static final ConcurrentHashMap<Long, CompletableFuture<Chunk>> IN_FLIGHT =
        new ConcurrentHashMap<>();

    private AsyncNoiseScheduler() {}

    public static CompletableFuture<Chunk> schedulePopulateNoise(Chunk chunk, Supplier<Chunk> task) {
        if (!ModConfig.get().enableAsyncNoise) {
            return CompletableFuture.completedFuture(task.get());
        }

        ChunkPos pos = chunk.getPos();
        long key = pos.toLong();

        CompletableFuture<Chunk> existing = IN_FLIGHT.get(key);
        if (existing != null && !existing.isDone()) {
            return existing;
        }

        CompletableFuture<Chunk> future = AsyncWorkerPool.submitNoise(() -> {
            if (ModConfig.get().enableNoiseScratchPooling) {
                NoiseScratchBuffers.get().resetSurface();
            }
            return task.get();
        });

        IN_FLIGHT.put(key, future);
        future.whenComplete((result, err) -> IN_FLIGHT.remove(key, future));
        return future;
    }

    public static int getInFlightCount() {
        return IN_FLIGHT.size();
    }

    public static void cancelAll() {
        for (CompletableFuture<Chunk> future : IN_FLIGHT.values()) {
            future.cancel(false);
        }
        IN_FLIGHT.clear();
    }
}
