package com.asyncchunkengine.metrics;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * Lock-free runtime telemetry for mesh workers, noise workers, and GPU uploads.
 */
public final class ModMetrics {
    private static final LongAdder MESH_SUBMITTED = new LongAdder();
    private static final LongAdder MESH_COMPLETED = new LongAdder();
    private static final LongAdder MESH_CANCELLED = new LongAdder();
    private static final LongAdder MESH_TOTAL_NANOS = new LongAdder();

    private static final LongAdder NOISE_SUBMITTED = new LongAdder();
    private static final LongAdder NOISE_COMPLETED = new LongAdder();
    private static final LongAdder NOISE_TOTAL_NANOS = new LongAdder();

    private static final LongAdder GPU_UPLOADED = new LongAdder();
    private static final LongAdder GPU_BYTES_UPLOADED = new LongAdder();
    private static final LongAdder GPU_UPLOAD_NANOS = new LongAdder();
    private static final LongAdder GPU_BUDGET_YIELDS = new LongAdder();

    private static final AtomicLong LAST_FRAME_UPLOAD_COUNT = new AtomicLong();
    private static final AtomicLong LAST_FRAME_UPLOAD_NANOS = new AtomicLong();

    private ModMetrics() {}

    public static void recordMeshSubmitted() { MESH_SUBMITTED.increment(); }
    public static void recordMeshCancelled() { MESH_CANCELLED.increment(); }
    public static void recordMeshCompleted(long nanos) {
        MESH_COMPLETED.increment();
        MESH_TOTAL_NANOS.add(nanos);
    }

    public static void recordNoiseSubmitted() { NOISE_SUBMITTED.increment(); }
    public static void recordNoiseCompleted(long nanos) {
        NOISE_COMPLETED.increment();
        NOISE_TOTAL_NANOS.add(nanos);
    }

    public static void recordGpuUpload(long bytes, long nanos) {
        GPU_UPLOADED.increment();
        GPU_BYTES_UPLOADED.add(bytes);
        GPU_UPLOAD_NANOS.add(nanos);
    }

    public static void recordGpuBudgetYield() { GPU_BUDGET_YIELDS.increment(); }

    public static void recordFrameUploadBatch(long count, long nanos) {
        LAST_FRAME_UPLOAD_COUNT.set(count);
        LAST_FRAME_UPLOAD_NANOS.set(nanos);
    }

    public static String formatSummary(int meshQueued, int noiseQueued, int gpuQueued) {
        long meshDone = MESH_COMPLETED.sum();
        double avgMeshMs = meshDone > 0 ? (MESH_TOTAL_NANOS.sum() / 1_000_000.0) / meshDone : 0.0;

        long noiseDone = NOISE_COMPLETED.sum();
        double avgNoiseMs = noiseDone > 0 ? (NOISE_TOTAL_NANOS.sum() / 1_000_000.0) / noiseDone : 0.0;

        long gpuDone = GPU_UPLOADED.sum();
        double avgGpuMs = gpuDone > 0 ? (GPU_UPLOAD_NANOS.sum() / 1_000_000.0) / gpuDone : 0.0;
        double gpuMiB = GPU_BYTES_UPLOADED.sum() / (1024.0 * 1024.0);

        return String.format(
            "Mesh[q=%d done=%d cancel=%d avg=%.2fms] Noise[q=%d done=%d avg=%.2fms] GPU[q=%d up=%d last=%d(%.2fms) avg=%.2fms %.1fMiB yields=%d]",
            meshQueued, meshDone, MESH_CANCELLED.sum(), avgMeshMs,
            noiseQueued, noiseDone, avgNoiseMs,
            gpuQueued, gpuDone, LAST_FRAME_UPLOAD_COUNT.get(), LAST_FRAME_UPLOAD_NANOS.get() / 1_000_000.0,
            avgGpuMs, gpuMiB, GPU_BUDGET_YIELDS.sum()
        );
    }
}
