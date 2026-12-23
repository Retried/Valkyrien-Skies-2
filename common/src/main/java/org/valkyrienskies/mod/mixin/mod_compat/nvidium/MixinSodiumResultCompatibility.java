package org.valkyrienskies.mod.mixin.mod_compat.nvidium;

import me.cortex.nvidium.sodiumCompat.RepackagedSectionOutput;
import me.cortex.nvidium.sodiumCompat.SodiumResultCompatibility;
import me.jellysquid.mods.sodium.client.render.chunk.compile.ChunkBuildOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.valkyrienskies.mod.compat.NvidiumCompat;

@Mixin(value = SodiumResultCompatibility.class, remap = false)
public class MixinSodiumResultCompatibility {

    /**
     * Ship sections are not in Nvidium's vertex format and never uploaded by Nvidium, so there is nothing to repackage.
     */
    @Inject(method = "repackage", at = @At("HEAD"), cancellable = true)
    private static void skipShips(final ChunkBuildOutput result,
        final CallbackInfoReturnable<RepackagedSectionOutput> cir) {
        if (NvidiumCompat.isShipChunk(result.render.getChunkX(), result.render.getChunkZ())) {
            cir.setReturnValue(null);
        }
    }
}
