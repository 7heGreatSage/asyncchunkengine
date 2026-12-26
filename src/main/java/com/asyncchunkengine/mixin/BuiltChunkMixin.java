package com.asyncchunkengine.mixin;

import com.asyncchunkengine.mesh.AsyncMeshPipeline;
import net.minecraft.client.render.chunk.ChunkBuilder;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkSectionPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tracks BuiltChunk invalidation and deletion so stale off-thread mesh builds
 * and queued GPU uploads for superseded sections are aborted promptly.
 */
@Mixin(ChunkBuilder.BuiltChunk.class)
public abstract class BuiltChunkMixin {
    @Shadow
    @Final
    BlockPos.Mutable origin;

    @Inject(method = "cancel", at = @At("HEAD"))
    private void asyncchunkengine$onCancel(CallbackInfo ci) {
        if (this.origin != null) {
            long sectionKey = ChunkSectionPos.toLong(this.origin);
            AsyncMeshPipeline.bumpEpoch(sectionKey);
        }
    }

    @Inject(method = "delete", at = @At("HEAD"))
    private void asyncchunkengine$onDelete(CallbackInfo ci) {
        if (this.origin != null) {
            long sectionKey = ChunkSectionPos.toLong(this.origin);
            AsyncMeshPipeline.forgetSection(sectionKey);
        }
    }
}
