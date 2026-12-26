package com.asyncchunkengine.gpu;

import com.asyncchunkengine.config.ModConfig;
import com.asyncchunkengine.mesh.AsyncMeshPipeline;
import com.asyncchunkengine.mesh.PendingMeshUpload;
import com.asyncchunkengine.metrics.ModMetrics;

import java.nio.ByteBuffer;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Lock-free asynchronous GPU upload queue with strict per-frame time budgeting.
 *
 * OpenGL/Blaze3D device state is owned by the render thread, so worker threads
 * enqueue finished vertex buffers here and the render thread drains them within
 * a configurable millisecond budget each frame to prevent frame-time spikes.
 */
public final class AsyncGpuUploader {
    private static final AsyncGpuUploader INSTANCE = new AsyncGpuUploader();

    private final ConcurrentLinkedQueue<PendingMeshUpload> priorityQueue = new ConcurrentLinkedQueue<>();
    private final ConcurrentLinkedQueue<PendingMeshUpload> backgroundQueue = new ConcurrentLinkedQueue<>();
    private final AtomicInteger pendingCount = new AtomicInteger();

    private final StagingBufferPool stagingPool = new StagingBufferPool(16, 256 * 1024);

    private volatile long frameBudgetNanos = 2_500_000L;
    private volatile int maxUploadsPerFrame = 24;
    private volatile boolean prioritizeEdits = true;

    private AsyncGpuUploader() {}

    public static AsyncGpuUploader getInstance() {
        return INSTANCE;
    }

    public void configure(ModConfig config) {
        this.frameBudgetNanos = config.gpuUploadBudgetNanos();
        this.maxUploadsPerFrame = config.maxGpuUploadsPerFrame;
        this.prioritizeEdits = config.prioritizePlayerEdits;
        this.stagingPool.configure(config.stagingBufferPoolSize, config.stagingBufferInitialBytes);
    }

    public void enqueue(PendingMeshUpload upload) {
        if (upload == null) {
            return;
        }
        if (upload.isCancelled()) {
            upload.close();
            return;
        }
        pendingCount.incrementAndGet();
        if (prioritizeEdits && upload.isPriority()) {
            priorityQueue.offer(upload);
        } else {
            backgroundQueue.offer(upload);
        }
    }

    /**
     * Drains completed vertex buffers on the render thread up to the configured
     * millisecond budget and per-frame cap.
     *
     * @param uploadExecutor callback performing the actual Blaze3D / BuiltChunk buffer upload
     * @return number of sections uploaded this frame
     */
    public int drainWithinBudget(Consumer<PendingMeshUpload> uploadExecutor) {
        long batchStart = System.nanoTime();
        long deadline = batchStart + frameBudgetNanos;
        int uploaded = 0;

        while (uploaded < maxUploadsPerFrame) {
            PendingMeshUpload next = pollNext();
            if (next == null) {
                break;
            }
            pendingCount.decrementAndGet();

            if (next.isCancelled() || next.getEpoch() != AsyncMeshPipeline.currentEpoch(next.getSectionKey())) {
                next.close();
                continue;
            }

            long itemStart = System.nanoTime();
            try {
                uploadExecutor.accept(next);
                next.runCommitCallback();
                ModMetrics.recordGpuUpload(next.getEstimatedBytes(), System.nanoTime() - itemStart);
                uploaded++;
            } finally {
                next.close();
            }

            if (System.nanoTime() >= deadline) {
                if (pendingCount.get() > 0) {
                    ModMetrics.recordGpuBudgetYield();
                }
                break;
            }
        }

        if (uploaded > 0) {
            ModMetrics.recordFrameUploadBatch(uploaded, System.nanoTime() - batchStart);
        }
        return uploaded;
    }

    /**
     * Copies a source vertex buffer into a reusable direct staging buffer for safe handoff.
     */
    public ByteBuffer copyToStaging(ByteBuffer source) {
        ByteBuffer staging = stagingPool.acquire(source.remaining());
        int savedPos = source.position();
        staging.put(source);
        staging.flip();
        source.position(savedPos);
        return staging;
    }

    public void releaseStaging(ByteBuffer staging) {
        stagingPool.release(staging);
    }

    public int getPendingCount() {
        return pendingCount.get();
    }

    public void clearAndRelease() {
        PendingMeshUpload upload;
        while ((upload = priorityQueue.poll()) != null) {
            upload.close();
        }
        while ((upload = backgroundQueue.poll()) != null) {
            upload.close();
        }
        pendingCount.set(0);
        stagingPool.clear();
    }

    private PendingMeshUpload pollNext() {
        PendingMeshUpload priority = priorityQueue.poll();
        if (priority != null) {
            return priority;
        }
        return backgroundQueue.poll();
    }
}
