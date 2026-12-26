package com.asyncchunkengine.mesh;

import net.minecraft.client.render.BlockRenderLayer;
import net.minecraft.client.render.BuiltBuffer;

import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Immutable handoff container produced by a mesh worker thread and consumed
 * asynchronously on the render thread within the per-frame GPU upload budget.
 */
public final class PendingMeshUpload implements AutoCloseable {
    private final long sectionKey;
    private final int epoch;
    private final boolean priority;
    private final Map<BlockRenderLayer, BuiltBuffer> buffers;
    private final Runnable onCommit;
    private final AtomicBoolean cancelled;
    private final long estimatedBytes;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    public PendingMeshUpload(
        long sectionKey,
        int epoch,
        boolean priority,
        Map<BlockRenderLayer, BuiltBuffer> buffers,
        Runnable onCommit,
        AtomicBoolean cancelled
    ) {
        this.sectionKey = sectionKey;
        this.epoch = epoch;
        this.priority = priority;
        this.buffers = buffers;
        this.onCommit = onCommit;
        this.cancelled = cancelled;
        this.estimatedBytes = computeBytes(buffers);
    }

    public long getSectionKey() {
        return sectionKey;
    }

    public int getEpoch() {
        return epoch;
    }

    public boolean isPriority() {
        return priority;
    }

    public boolean isCancelled() {
        return cancelled.get() || closed.get();
    }

    public Map<BlockRenderLayer, BuiltBuffer> getBuffers() {
        return buffers;
    }

    public long getEstimatedBytes() {
        return estimatedBytes;
    }

    public void runCommitCallback() {
        if (onCommit != null) {
            onCommit.run();
        }
    }

    private static long computeBytes(Map<BlockRenderLayer, BuiltBuffer> map) {
        long total = 0L;
        if (map == null) {
            return total;
        }
        for (BuiltBuffer buf : map.values()) {
            if (buf != null && buf.getBuffer() != null) {
                total += buf.getBuffer().remaining();
            }
        }
        return total;
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        if (buffers == null) {
            return;
        }
        for (BuiltBuffer buf : buffers.values()) {
            if (buf != null) {
                buf.close();
            }
        }
    }
}
