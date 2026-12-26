package com.asyncchunkengine.mixin;

import com.asyncchunkengine.metrics.ModMetrics;
import com.mojang.blaze3d.systems.VertexSorter;
import net.minecraft.client.render.chunk.BlockBufferAllocatorStorage;
import net.minecraft.client.render.chunk.ChunkRendererRegion;
import net.minecraft.client.render.chunk.SectionBuilder;
import net.minecraft.util.math.ChunkSectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Instruments SectionBuilder.build timing so off-thread geometry throughput
 * is visible in /asyncchunk stats without touching global render state.
 */
@Mixin(SectionBuilder.class)
public abstract class SectionBuilderMixin {
    @Unique
    private static final ThreadLocal<Long> BUILD_START_NANOS = new ThreadLocal<>();

    @Inject(method = "build", at = @At("HEAD"))
    private void asyncchunkengine$onBuildStart(
        ChunkSectionPos sectionPos,
        ChunkRendererRegion renderRegion,
        VertexSorter vertexSorter,
        BlockBufferAllocatorStorage allocatorStorage,
        CallbackInfoReturnable<SectionBuilder.RenderData> cir
    ) {
        BUILD_START_NANOS.set(System.nanoTime());
    }

    @Inject(method = "build", at = @At("RETURN"))
    private void asyncchunkengine$onBuildReturn(
        ChunkSectionPos sectionPos,
        ChunkRendererRegion renderRegion,
        VertexSorter vertexSorter,
        BlockBufferAllocatorStorage allocatorStorage,
        CallbackInfoReturnable<SectionBuilder.RenderData> cir
    ) {
        Long start = BUILD_START_NANOS.get();
        if (start != null) {
            BUILD_START_NANOS.remove();
            ModMetrics.recordMeshCompleted(System.nanoTime() - start);
        }
    }
}
