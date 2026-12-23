package org.valkyrienskies.mod.mixin.mod_compat.nvidium;

import me.jellysquid.mods.sodium.client.render.chunk.compile.ChunkBuildBuffers;
import me.jellysquid.mods.sodium.client.render.chunk.compile.ChunkBuildContext;
import me.jellysquid.mods.sodium.client.render.chunk.vertex.format.ChunkVertexType;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.mod.compat.NvidiumCompat;
import org.valkyrienskies.mod.mixinducks.mod_compat.nvidium.ChunkBuildContextDuck;

@Mixin(value = ChunkBuildContext.class, remap = false)
public class MixinChunkBuildContext implements ChunkBuildContextDuck {

    @Unique
    private boolean vs$needsShipBuffers;

    @Unique
    private ChunkBuildBuffers vs$shipBuffers;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void rememberVertexType(final ClientLevel world, final ChunkVertexType vertexType, final CallbackInfo ci) {
        this.vs$needsShipBuffers = NvidiumCompat.isNvidiumVertexType(vertexType);
    }

    @Override
    public ChunkBuildBuffers vs$getShipBuffers() {
        if (this.vs$needsShipBuffers && this.vs$shipBuffers == null) {
            this.vs$shipBuffers = new ChunkBuildBuffers(NvidiumCompat.getShipVertexType());
        }
        return this.vs$shipBuffers;
    }

    @Inject(method = "cleanup", at = @At("HEAD"))
    private void destroyShipBuffers(final CallbackInfo ci) {
        if (this.vs$shipBuffers != null) {
            this.vs$shipBuffers.destroy();
            this.vs$shipBuffers = null;
        }
    }
}
