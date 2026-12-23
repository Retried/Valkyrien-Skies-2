package org.valkyrienskies.mod.mixin.mod_compat.create.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.trains.track.TrackTargetingClient;
import com.jozufozu.flywheel.util.transform.TransformStack;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.mod.common.VSClientGameUtils;
import org.valkyrienskies.mod.common.util.VectorConversionsMCKt;

@Mixin(TrackTargetingClient.class)
public class MixinTrackTargetingClient {
    @Shadow
    static BlockPos lastHovered;

    @WrapOperation(
        method = "render",
        at = @At(value = "INVOKE",
            target = "Lcom/jozufozu/flywheel/util/transform/TransformStack;translate(Lnet/minecraft/world/phys/Vec3;)Ljava/lang/Object;")
    )
    private static Object redirectWithShip(TransformStack instance, Vec3 vec3, Operation<Object> original, @Local(argsOnly = true) Vec3 camera) {
        ClientShip ship = VSClientGameUtils.getClientShip(lastHovered.getX(), lastHovered.getY(), lastHovered.getZ());
        if(ship != null) {
            Vector3d inWorldJOML = ship.getRenderTransform().getShipToWorld().transformPosition(VectorConversionsMCKt.toJOML(Vec3.atLowerCornerOf(lastHovered)));
            final PoseStack ms = (PoseStack) instance;
            ms.translate(inWorldJOML.x - camera.x, inWorldJOML.y - camera.y, inWorldJOML.z - camera.z);
            ms.mulPose(VectorConversionsMCKt.toMinecraft(ship.getRenderTransform().getShipToWorldRotation()));
            return instance;
        }
        else return original.call(instance, vec3);
    }
}
