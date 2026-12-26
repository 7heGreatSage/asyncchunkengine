package com.asyncchunkengine.pool;

import com.asyncchunkengine.AsyncChunkEngineMod;
import com.asyncchunkengine.config.ModConfig;
import com.asyncchunkengine.metrics.ModMetrics;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Isolated daemon thread pools so terrain noise generation never starves
 * interactive chunk geometry meshing, and neither touches the main game tick.
 */
public final class AsyncWorkerPool {
    private static final AtomicLong SEQUENCE = new AtomicLong();

    private static volatile ThreadPoolExecutor meshExecutor;
    private static volatile PriorityBlockingQueue<Runnable> meshQueue;

    private static volatile ThreadPoolExecutor noiseExecutor;
    private static volatile LinkedBlockingQueue<Runnable> noiseQueue;

    private AsyncWorkerPool() {}

    public static synchronized void initMeshPool(ModConfig config) {
        if (meshExecutor != null && !meshExecutor.isShutdown()) {
            return;
        }
        int threads = config.resolveMeshThreads();
        meshQueue = new PriorityBlockingQueue<>(Math.max(64, config.maxQueuedMeshTasks / 2));
        meshExecutor = new ThreadPoolExecutor(
            threads,
            threads,
            30L,
            TimeUnit.SECONDS,
            meshQueue,
            daemonFactory("asyncchunk-mesh-", Thread.NORM_PRIORITY - 1)
        );
        meshExecutor.prestartAllCoreThreads();
        AsyncChunkEngineMod.LOGGER.info("Started mesh worker pool with {} threads", threads);
    }

    public static synchronized void initNoisePool(ModConfig config) {
        if (noiseExecutor != null && !noiseExecutor.isShutdown()) {
            return;
        }
        int threads = config.resolveNoiseThreads();
        noiseQueue = new LinkedBlockingQueue<>(config.maxQueuedNoiseTasks);
        noiseExecutor = new ThreadPoolExecutor(
            threads,
            threads,
            30L,
            TimeUnit.SECONDS,
            noiseQueue,
            daemonFactory("asyncchunk-noise-", Thread.NORM_PRIORITY - 2),
            new ThreadPoolExecutor.CallerRunsPolicy()
        );
        noiseExecutor.prestartAllCoreThreads();
        AsyncChunkEngineMod.LOGGER.info("Started terrain noise worker pool with {} threads", threads);
    }

    public static boolean submitMesh(MeshTask task) {
        ThreadPoolExecutor exec = meshExecutor;
        if (exec == null || exec.isShutdown()) {
            return false;
        }
        int maxQueue = ModConfig.get().maxQueuedMeshTasks;
        if (!task.isCancelled() && meshQueue != null && meshQueue.size() >= maxQueue) {
            return false;
        }
        ModMetrics.recordMeshSubmitted();
        exec.execute(task);
        return true;
    }

    public static <T> CompletableFuture<T> submitNoise(Supplier<T> supplier) {
        ExecutorService exec = noiseExecutor;
        if (exec == null || exec.isShutdown()) {
            return CompletableFuture.completedFuture(supplier.get());
        }
        ModMetrics.recordNoiseSubmitted();
        return CompletableFuture.supplyAsync(() -> {
            long start = System.nanoTime();
            try {
                return supplier.get();
            } finally {
                ModMetrics.recordNoiseCompleted(System.nanoTime() - start);
            }
        }, exec);
    }

    public static ExecutorService getNoiseExecutor() {
        return noiseExecutor;
    }

    public static long nextSequence() {
        return SEQUENCE.incrementAndGet();
    }

    public static int getMeshQueueSize() {
        PriorityBlockingQueue<Runnable> q = meshQueue;
        return q != null ? q.size() : 0;
    }

    public static int getNoiseQueueSize() {
        LinkedBlockingQueue<Runnable> q = noiseQueue;
        return q != null ? q.size() : 0;
    }

    public static synchronized void shutdownMeshPool() {
        if (meshExecutor != null) {
            meshExecutor.shutdownNow();
            meshExecutor = null;
            meshQueue = null;
        }
        ThreadLocalAllocatorPool.closeAll();
    }

    public static synchronized void shutdownNoisePool() {
        if (noiseExecutor != null) {
            noiseExecutor.shutdownNow();
            noiseExecutor = null;
            noiseQueue = null;
        }
    }

    private static ThreadFactory daemonFactory(String prefix, int priority) {
        AtomicInteger counter = new AtomicInteger(1);
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + counter.getAndIncrement());
            thread.setDaemon(true);
            thread.setPriority(priority);
            return thread;
        };
    }
}
