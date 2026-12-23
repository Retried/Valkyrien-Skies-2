package org.valkyrienskies.mod.mixin.mod_compat.nvidium;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Collection;
import me.jellysquid.mods.sodium.client.gl.device.CommandList;
import me.jellysquid.mods.sodium.client.render.chunk.compile.ChunkBuildOutput;
import me.jellysquid.mods.sodium.client.render.chunk.region.RenderRegion;
import me.jellysquid.mods.sodium.client.render.chunk.region.RenderRegionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.valkyrienskies.mod.compat.NvidiumCompat;

@Mixin(value = RenderRegionManager.class, remap = false)
public abstract class MixinRenderRegionManager {

    @Shadow
    protected abstract void uploadMeshes(CommandList commandList, RenderRegion region,
        Collection<ChunkBuildOutput> results);

    /**
     * Nvidium redirects this call to upload into its own buffers. The meshes of ships have to go into Sodium's.
     */
    @WrapOperation(
        method = "uploadMeshes(Lme/jellysquid/mods/sodium/client/gl/device/CommandList;Ljava/util/Collection;)V",
        at = @At(
            value = "INVOKE",
            target = "Lme/jellysquid/mods/sodium/client/render/chunk/region/RenderRegionManager;uploadMeshes(Lme/jellysquid/mods/sodium/client/gl/device/CommandList;Lme/jellysquid/mods/sodium/client/render/chunk/region/RenderRegion;Ljava/util/Collection;)V"
        )
    )
    private void uploadShipMeshes(final RenderRegionManager instance, final CommandList commandList,
        final RenderRegion region, final Collection<ChunkBuildOutput> results, final Operation<Void> original) {
        // A region is 8x8 chunks, ships are aligned to much larger areas
        if (NvidiumCompat.isShipChunk(region.getChunkX(), region.getChunkZ())) {
            this.uploadMeshes(commandList, region, results);
        } else {
            original.call(instance, commandList, region, results);
        }
    }
}
