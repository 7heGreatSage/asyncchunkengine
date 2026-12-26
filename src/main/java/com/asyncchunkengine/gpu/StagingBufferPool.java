package com.asyncchunkengine.gpu;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Reusable direct ByteBuffer staging ring used to decouple worker buffer
 * lifetimes from GPU transfer staging on the render thread.
 */
public final class StagingBufferPool {
    private final ConcurrentLinkedQueue<ByteBuffer> pool = new ConcurrentLinkedQueue<>();
    private final AtomicInteger poolCount = new AtomicInteger();
    private volatile int maxPoolSize;
    private volatile int defaultCapacity;

    public StagingBufferPool(int maxPoolSize, int defaultCapacity) {
        this.maxPoolSize = maxPoolSize;
        this.defaultCapacity = defaultCapacity;
    }

    public void configure(int maxPoolSize, int defaultCapacity) {
        this.maxPoolSize = maxPoolSize;
        this.defaultCapacity = defaultCapacity;
    }

    public ByteBuffer acquire(int minBytes) {
        ByteBuffer buf = pool.poll();
        if (buf != null) {
            poolCount.decrementAndGet();
            if (buf.capacity() >= minBytes) {
                buf.clear();
                return buf;
            }
        }
        int allocSize = Math.max(defaultCapacity, nextPowerOfTwo(minBytes));
        return ByteBuffer.allocateDirect(allocSize).order(ByteOrder.nativeOrder());
    }

    public void release(ByteBuffer buf) {
        if (buf == null) {
            return;
        }
        if (poolCount.get() < maxPoolSize && buf.capacity() <= defaultCapacity * 8) {
            buf.clear();
            pool.offer(buf);
            poolCount.incrementAndGet();
        }
    }

    public void clear() {
        pool.clear();
        poolCount.set(0);
    }

    private static int nextPowerOfTwo(int v) {
        int n = Math.max(1, v - 1);
        n |= n >>> 1;
        n |= n >>> 2;
        n |= n >>> 4;
        n |= n >>> 8;
        n |= n >>> 16;
        return n + 1;
    }
}
