package com.asyncchunkengine.mesh;

import com.asyncchunkengine.gpu.AsyncGpuUploader;
import com.asyncchunkengine.metrics.ModMetrics;
import com.asyncchunkengine.pool.AsyncWorkerPool;
import com.asyncchunkengine.pool.MeshTask;
import com.asyncchunkengine.pool.ThreadLocalAllocatorPool;
import com.mojang.blaze3d.systems.VertexSorter;
import net.minecraft.client.render.BlockRenderLayer;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.chunk.BlockBufferAllocatorStorage;
import net.minecraft.client.render.chunk.ChunkRendererRegion;
import net.minecraft.client.render.chunk.SectionBuilder;
import net.minecraft.util.math.ChunkSectionPos;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Decouples SectionBuilder geometry generation from the main game tick and
 * dispatches finished vertex buffers directly to AsyncGpuUploader.
 */
public final class AsyncMeshPipeline {
    private static final ConcurrentHashMap<Long, AtomicInteger> SECTION_EPOCHS =
        new ConcurrentHashMap<>();

    private AsyncMeshPipeline() {}

    /**
     * Advances the generation epoch for a section so any older in-flight
     * mesh build or queued GPU upload for that section is discarded cleanly.
     */
    public static int bumpEpoch(long sectionKey) {
        return SECTION_EPOCHS.computeIfAbsent(sectionKey, k -> new AtomicInteger()).incrementAndGet();
    }

    public static int currentEpoch(long sectionKey) {
        AtomicInteger counter = SECTION_EPOCHS.get(sectionKey);
        return counter != null ? counter.get() : 0;
    }

    public static void forgetSection(long sectionKey) {
        SECTION_EPOCHS.remove(sectionKey);
    }

    public static boolean submitSectionRebuild(
        SectionBuilder sectionBuilder,
        ChunkSectionPos sectionPos,
        ChunkRendererRegion region,
        VertexSorter vertexSorter,
        double cameraDistanceSq,
        boolean priority,
        Consumer<SectionBuilder.RenderData> onRenderDataBuilt,
        Runnable onUploaded
    ) {
        long sectionKey = sectionPos.asLong();
        int epoch = bumpEpoch(sectionKey);
        AtomicBoolean cancelled = new AtomicBoolean(false);

        MeshTask task = new MeshTask(
            sectionKey,
            cameraDistanceSq,
            priority,
            AsyncWorkerPool.nextSequence(),
            cancelled,
            () -> {
                if (cancelled.get() || currentEpoch(sectionKey) != epoch) {
                    ModMetrics.recordMeshCancelled();
                    return;
                }

                long startNanos = System.nanoTime();
                BlockBufferAllocatorStorage allocator = ThreadLocalAllocatorPool.acquire();
                SectionBuilder.RenderData renderData;
                try {
                    renderData = sectionBuilder.build(sectionPos, region, vertexSorter, allocator);
                } catch (Throwable t) {
                    ModMetrics.recordMeshCancelled();
                    return;
                }

                if (cancelled.get() || currentEpoch(sectionKey) != epoch) {
                    renderData.close();
                    ModMetrics.recordMeshCancelled();
                    return;
                }

                ModMetrics.recordMeshCompleted(System.nanoTime() - startNanos);
                if (onRenderDataBuilt != null) {
                    onRenderDataBuilt.accept(renderData);
                }

                Map<BlockRenderLayer, BuiltBuffer> buffers = renderData.buffers;
                if (buffers != null && !buffers.isEmpty()) {
                    PendingMeshUpload upload = new PendingMeshUpload(
                        sectionKey,
                        epoch,
                        priority,
                        buffers,
                        onUploaded,
                        cancelled
                    );
                    AsyncGpuUploader.getInstance().enqueue(upload);
                } else if (onUploaded != null) {
                    onUploaded.run();
                }
            }
        );

        return AsyncWorkerPool.submitMesh(task);
    }
}
