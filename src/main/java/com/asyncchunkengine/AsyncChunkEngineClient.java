package com.asyncchunkengine;

import com.asyncchunkengine.config.ModConfig;
import com.asyncchunkengine.gpu.AsyncGpuUploader;
import com.asyncchunkengine.metrics.ModMetrics;
import com.asyncchunkengine.pool.AsyncWorkerPool;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.minecraft.text.Text;

/**
 * Client entrypoint: initializes geometry worker pool, async GPU upload queue,
 * and /asyncchunk diagnostics command.
 */
public final class AsyncChunkEngineClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        AsyncWorkerPool.initMeshPool(ModConfig.get());
        AsyncGpuUploader.getInstance().configure(ModConfig.get());

        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            AsyncChunkEngineMod.LOGGER.info("Shutting down AsyncChunkEngine client pipelines...");
            AsyncGpuUploader.getInstance().clearAndRelease();
            AsyncWorkerPool.shutdownMeshPool();
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
            dispatcher.register(ClientCommandManager.literal("asyncchunk")
                .then(ClientCommandManager.literal("stats").executes(ctx -> {
                    String summary = ModMetrics.formatSummary(
                        AsyncWorkerPool.getMeshQueueSize(),
                        AsyncWorkerPool.getNoiseQueueSize(),
                        AsyncGpuUploader.getInstance().getPendingCount()
                    );
                    ctx.getSource().sendFeedback(Text.literal("[AsyncChunkEngine] " + summary));
                    return 1;
                }))
                .then(ClientCommandManager.literal("reload").executes(ctx -> {
                    ModConfig.load();
                    AsyncGpuUploader.getInstance().configure(ModConfig.get());
                    ctx.getSource().sendFeedback(Text.literal(
                        "[AsyncChunkEngine] Config reloaded (GPU budget=" +
                            ModConfig.get().gpuUploadBudgetMs + "ms, maxUploads=" +
                            ModConfig.get().maxGpuUploadsPerFrame + ")."
                    ));
                    return 1;
                }))
            )
        );
    }
}
