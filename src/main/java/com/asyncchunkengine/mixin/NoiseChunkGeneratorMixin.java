package com.asyncchunkengine.mixin;

import com.asyncchunkengine.config.ModConfig;
import com.asyncchunkengine.noise.AsyncNoiseScheduler;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.Blender;
import net.minecraft.world.gen.chunk.NoiseChunkGenerator;
import net.minecraft.world.gen.noise.NoiseConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

/**
 * Decouples NoiseChunkGenerator.populateNoise from the main tick thread and
 * generic shared worker pool by routing density evaluation onto the dedicated
 * asyncchunk-noise-* pool with in-flight deduplication.
 */
@Mixin(NoiseChunkGenerator.class)
public abstract class NoiseChunkGeneratorMixin {
    private static final ThreadLocal<Boolean> REENTRANT_GUARD =
        ThreadLocal.withInitial(() -> Boolean.FALSE);

    @Inject(method = "populateNoise", at = @At("HEAD"), cancellable = true)
    private void asyncchunkengine$offloadPopulateNoise(
        Blender blender,
        NoiseConfig noiseConfig,
        StructureAccessor structureAccessor,
        Chunk chunk,
        CallbackInfoReturnable<CompletableFuture<Chunk>> cir
    ) {
        if (!ModConfig.get().enableAsyncNoise || Boolean.TRUE.equals(REENTRANT_GUARD.get())) {
            return;
        }

        NoiseChunkGenerator self = (NoiseChunkGenerator) (Object) this;
        CompletableFuture<Chunk> asyncFuture = AsyncNoiseScheduler.schedulePopulateNoise(chunk, () -> {
            REENTRANT_GUARD.set(Boolean.TRUE);
            try {
                return self.populateNoise(blender, noiseConfig, structureAccessor, chunk).join();
            } finally {
                REENTRANT_GUARD.set(Boolean.FALSE);
            }
        });

        cir.setReturnValue(asyncFuture);
    }
}
