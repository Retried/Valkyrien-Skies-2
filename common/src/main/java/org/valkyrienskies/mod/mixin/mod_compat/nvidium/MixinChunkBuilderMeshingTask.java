package org.valkyrienskies.mod.mixin.mod_compat.nvidium;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSection;
import me.jellysquid.mods.sodium.client.render.chunk.compile.ChunkBuildBuffers;
import me.jellysquid.mods.sodium.client.render.chunk.compile.ChunkBuildContext;
import me.jellysquid.mods.sodium.client.render.chunk.compile.tasks.ChunkBuilderMeshingTask;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.valkyrienskies.mod.compat.NvidiumCompat;
import org.valkyrienskies.mod.mixinducks.mod_compat.nvidium.ChunkBuildContextDuck;

@Mixin(value = ChunkBuilderMeshingTask.class, remap = false)
public class MixinChunkBuilderMeshingTask {

    @Shadow
    @Final
    private RenderSection render;

    /**
     * Mesh ship sections in Sodium's vertex format, because Sodium's renderer draws them.
     */
    @ModifyExpressionValue(
        method = "execute(Lme/jellysquid/mods/sodium/client/render/chunk/compile/ChunkBuildContext;Lme/jellysquid/mods/sodium/client/util/task/CancellationToken;)Lme/jellysquid/mods/sodium/client/render/chunk/compile/ChunkBuildOutput;",
        at = @At(
            value = "FIELD",
            target = "Lme/jellysquid/mods/sodium/client/render/chunk/compile/ChunkBuildContext;buffers:Lme/jellysquid/mods/sodium/client/render/chunk/compile/ChunkBuildBuffers;"
        )
    )
    private ChunkBuildBuffers useShipBuffers(final ChunkBuildBuffers original,
        @Local(argsOnly = true) final ChunkBuildContext context) {
        if (NvidiumCompat.isShipChunk(this.render.getChunkX(), this.render.getChunkZ())) {
            final ChunkBuildBuffers shipBuffers = ((ChunkBuildContextDuck) context).vs$getShipBuffers();
            if (shipBuffers != null) {
                return shipBuffers;
            }
        }
        return original;
    }
}
