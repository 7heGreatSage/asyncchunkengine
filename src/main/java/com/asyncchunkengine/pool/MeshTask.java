package com.asyncchunkengine.pool;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Prioritized mesh rebuild task executed on the dedicated geometry worker pool.
 * Immediate player edits always preempt background distance-ordered exploration chunks.
 */
public final class MeshTask implements Runnable, Comparable<MeshTask> {
    private final long sectionKey;
    private final double distanceSq;
    private final boolean priority;
    private final long sequence;
    private final AtomicBoolean cancelled;
    private final Runnable work;

    public MeshTask(
        long sectionKey,
        double distanceSq,
        boolean priority,
        long sequence,
        AtomicBoolean cancelled,
        Runnable work
    ) {
        this.sectionKey = sectionKey;
        this.distanceSq = distanceSq;
        this.priority = priority;
        this.sequence = sequence;
        this.cancelled = cancelled;
        this.work = work;
    }

    public long getSectionKey() {
        return sectionKey;
    }

    public boolean isCancelled() {
        return cancelled.get();
    }

    public void cancel() {
        cancelled.set(true);
    }

    @Override
    public void run() {
        if (cancelled.get()) {
            return;
        }
        work.run();
    }

    @Override
    public int compareTo(MeshTask other) {
        if (this.priority != other.priority) {
            return this.priority ? -1 : 1;
        }
        int distCmp = Double.compare(this.distanceSq, other.distanceSq);
        if (distCmp != 0) {
            return distCmp;
        }
        return Long.compare(this.sequence, other.sequence);
    }
}
