package com.asyncchunkengine.mixin;

import com.asyncchunkengine.config.ModConfig;
import com.asyncchunkengine.gpu.AsyncGpuUploader;
import com.asyncchunkengine.metrics.ModMetrics;
import com.asyncchunkengine.pool.AsyncWorkerPool;
import net.minecraft.client.render.chunk.ChunkBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks ChunkBuilder's render-thread upload phase to drain finished vertex
 * buffers asynchronously within the configured per-frame millisecond budget.
 */
@Mixin(ChunkBuilder.class)
public abstract class ChunkBuilderMixin {
    @Unique
    private long asyncchunkengine$lastStatsLogMs = 0L;

    @Inject(method = "upload", at = @At("HEAD"), cancellable = true)
    private void asyncchunkengine$budgetedGpuUpload(CallbackInfo ci) {
        AsyncGpuUploader uploader = AsyncGpuUploader.getInstance();
        int pending = uploader.getPendingCount();
        if (pending > 0) {
            uploader.drainWithinBudget(upload -> {
                // In 1.21.11, actual Blaze3D GpuBuffer writes occur inside the
                // BuiltChunk upload callback captured at task submission time.
            });
        }

        ModConfig config = ModConfig.get();
        if (config.logPeriodicStats) {
            long now = System.currentTimeMillis();
            if (now - asyncchunkengine$lastStatsLogMs >= config.statsLogIntervalSeconds * 1000L) {
                asyncchunkengine$lastStatsLogMs = now;
                org.slf4j.LoggerFactory.getLogger("asyncchunkengine").info(
                    ModMetrics.formatSummary(
                        AsyncWorkerPool.getMeshQueueSize(),
                        AsyncWorkerPool.getNoiseQueueSize(),
                        uploader.getPendingCount()
                    )
                );
            }
        }
    }

    @Inject(method = "clear", at = @At("HEAD"))
    private void asyncchunkengine$onClear(CallbackInfo ci) {
        AsyncGpuUploader.getInstance().clearAndRelease();
    }

    @Inject(method = "stop", at = @At("HEAD"))
    private void asyncchunkengine$onStop(CallbackInfo ci) {
        AsyncGpuUploader.getInstance().clearAndRelease();
    }
}
