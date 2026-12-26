package com.asyncchunkengine.config;

import com.asyncchunkengine.AsyncChunkEngineMod;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Persistent JSON configuration for AsyncChunkEngine.
 * Thread counts auto-scale to the host CPU when left at 0.
 */
public final class ModConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = "asyncchunkengine.json";

    private static volatile ModConfig instance = new ModConfig();

    // Worker pool sizing (0 = auto-detect based on CPU cores)
    public int meshWorkerThreads = 0;
    public int noiseWorkerThreads = 0;
    public int maxQueuedMeshTasks = 1024;
    public int maxQueuedNoiseTasks = 512;

    // Async GPU upload budgeting
    public double gpuUploadBudgetMs = 2.5;
    public int maxGpuUploadsPerFrame = 24;
    public boolean prioritizePlayerEdits = true;
    public int stagingBufferPoolSize = 16;
    public int stagingBufferInitialBytes = 256 * 1024;

    // Noise decoupling
    public boolean enableAsyncNoise = true;
    public boolean enableNoiseScratchPooling = true;

    // Diagnostics
    public boolean logPeriodicStats = false;
    public int statsLogIntervalSeconds = 30;

    public static ModConfig get() {
        return instance;
    }

    public int resolveMeshThreads() {
        if (meshWorkerThreads > 0) {
            return meshWorkerThreads;
        }
        int cpus = Runtime.getRuntime().availableProcessors();
        return Math.max(2, Math.min(8, cpus - 2));
    }

    public int resolveNoiseThreads() {
        if (noiseWorkerThreads > 0) {
            return noiseWorkerThreads;
        }
        int cpus = Runtime.getRuntime().availableProcessors();
        return Math.max(2, Math.min(6, cpus / 2));
    }

    public long gpuUploadBudgetNanos() {
        return Math.max(250_000L, (long) (gpuUploadBudgetMs * 1_000_000.0));
    }

    public static void load() {
        Path configPath = FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
        if (Files.exists(configPath)) {
            try (Reader reader = Files.newBufferedReader(configPath)) {
                ModConfig loaded = GSON.fromJson(reader, ModConfig.class);
                if (loaded != null) {
                    loaded.sanitize();
                    instance = loaded;
                }
            } catch (IOException | RuntimeException e) {
                AsyncChunkEngineMod.LOGGER.warn("Failed to read {}, using defaults: {}", FILE_NAME, e.getMessage());
                instance = new ModConfig();
            }
        }
        save();
    }

    public static void save() {
        Path configPath = FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
        try {
            Files.createDirectories(configPath.getParent());
            try (Writer writer = Files.newBufferedWriter(configPath)) {
                GSON.toJson(instance, writer);
            }
        } catch (IOException e) {
            AsyncChunkEngineMod.LOGGER.warn("Failed to save {}: {}", FILE_NAME, e.getMessage());
        }
    }

    private void sanitize() {
        maxQueuedMeshTasks = Math.max(64, maxQueuedMeshTasks);
        maxQueuedNoiseTasks = Math.max(32, maxQueuedNoiseTasks);
        gpuUploadBudgetMs = Math.max(0.25, Math.min(12.0, gpuUploadBudgetMs));
        maxGpuUploadsPerFrame = Math.max(1, Math.min(256, maxGpuUploadsPerFrame));
        stagingBufferPoolSize = Math.max(4, Math.min(128, stagingBufferPoolSize));
        stagingBufferInitialBytes = Math.max(64 * 1024, Math.min(4 * 1024 * 1024, stagingBufferInitialBytes));
        statsLogIntervalSeconds = Math.max(5, statsLogIntervalSeconds);
    }
}
