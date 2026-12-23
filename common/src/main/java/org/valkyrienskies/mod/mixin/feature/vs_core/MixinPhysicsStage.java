package org.valkyrienskies.mod.mixin.feature.vs_core;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import kotlin.Pair;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.core.util.datastructures.BlockPos2IntOpenHashMap;

/**
 * Fixes ships that stay frozen in the air forever.
 *
 * <p>The physics stage of vs-core remembers which chunk sections of a new ship it still waits for, together with the
 * last known "all voxels are loaded" flag, and applies that flag once the last section arrives. It also does so for
 * every section that arrives later, but by then the flag is no longer kept up to date. When it was stored as false, a
 * late section marks the ship as not loaded again. The stage believes it already marked the ship as loaded, so nothing
 * ever corrects this.
 *
 * <p>This mostly happens when a player gets close to a ship that was assembled with nobody around. Once no sections
 * are pending, the per-tick ship update handles the flag, so there is nothing left to do here.
 *
 * <p>The names come from the obfuscated vs-core jar. Check them when changing {@code vs_core_version}.
 */
@Pseudo // The annotation processor does not see the obfuscated classes
@Mixin(targets = "org.valkyrienskies.core.impl.shadow.FN", remap = false)
public abstract class MixinPhysicsStage {

    /**
     * Ship id to the sections it waits for and the "all voxels are loaded" flag
     */
    @Shadow
    @Final
    private Long2ObjectMap<Pair<BlockPos2IntOpenHashMap, Boolean>> x;

    @Inject(
        method = "a(JLorg/valkyrienskies/core/impl/shadow/Hp;III)V",
        at = @At("HEAD"),
        cancellable = true
    )
    private void vs$ignoreSectionsAfterFullyLoaded(
        final long shipId, @Coerce final Object voxelShape, final int sectionX, final int sectionY, final int sectionZ,
        final CallbackInfo ci
    ) {
        final Pair<BlockPos2IntOpenHashMap, Boolean> pending = x.get(shipId);
        if (pending != null && pending.getFirst().getSize() == 0) {
            ci.cancel();
        }
    }
}
