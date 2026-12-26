package com.asyncchunkengine;

import com.asyncchunkengine.config.ModConfig;
import com.asyncchunkengine.pool.AsyncWorkerPool;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Common entrypoint: initializes configuration and dedicated terrain noise pool.
 */
public final class AsyncChunkEngineMod implements ModInitializer {
    public static final String MOD_ID = "asyncchunkengine";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        ModConfig.load();
        AsyncWorkerPool.initNoisePool(ModConfig.get());

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            LOGGER.info("Shutting down AsyncChunkEngine noise worker pool...");
            AsyncWorkerPool.shutdownNoisePool();
        });

        LOGGER.info("AsyncChunkEngine initialized (noiseWorkers={}, meshWorkers={})",
            ModConfig.get().resolveNoiseThreads(), ModConfig.get().resolveMeshThreads());
    }
}
