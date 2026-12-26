package com.asyncchunkengine.noise;

/**
 * Thread-local scratch arrays reused across terrain noise evaluations
 * to reduce GC pressure inside density function sampling loops.
 */
public final class NoiseScratchBuffers {
    private static final int COLUMN_SAMPLES = 16 * 16;

    private static final ThreadLocal<Scratch> LOCAL = ThreadLocal.withInitial(Scratch::new);

    private NoiseScratchBuffers() {}

    public static Scratch get() {
        return LOCAL.get();
    }

    public static void clear() {
        LOCAL.remove();
    }

    public static final class Scratch {
        public final double[] densitySlice = new double[COLUMN_SAMPLES];
        public final int[] surfaceHeights = new int[COLUMN_SAMPLES];
        public final int[] biomeCache = new int[COLUMN_SAMPLES];

        public void resetSurface() {
            java.util.Arrays.fill(surfaceHeights, Integer.MIN_VALUE);
        }
    }
}
