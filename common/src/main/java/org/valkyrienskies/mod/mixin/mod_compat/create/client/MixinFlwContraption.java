package org.valkyrienskies.mod.mixin.mod_compat.create.client;


import com.simibubi.create.content.contraptions.render.ContraptionMatrices;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import com.mojang.math.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.mod.common.VSClientGameUtils;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

@Mixin(ContraptionMatrices.class)
public abstract class MixinFlwContraption {


    @Inject(at = @At("HEAD"), method = "translateToEntity", cancellable = true, remap = false)
    private static void beforeSetupModelViewPartial(Matrix4f matrix, Entity entity, float pt, CallbackInfo ci) {

        if (VSGameUtilsKt.getShipManaging(entity) instanceof final ClientShip ship) {
            matrix.setIdentity();
            VSClientGameUtils.transformRenderWithShip(ship.getRenderTransform(),
                matrix,
                Mth.lerp(pt, entity.xOld, entity.getX()),
                Mth.lerp(pt, entity.yOld, entity.getY()),
                Mth.lerp(pt, entity.zOld, entity.getZ()),
                0.0, 0.0, 0.0
            );

            ci.cancel();
        }
    }
}

