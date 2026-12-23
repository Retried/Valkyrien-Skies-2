package org.valkyrienskies.mod.mixin.feature.world_weather;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.IceBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.valkyrienskies.mod.common.CompatUtil;

// Snow! Real Magic overwrites randomTick with the default priority
@Mixin(value = { IceBlock.class, SnowLayerBlock.class }, priority = 1500)
public class MixinMeltingBlocks {
    // Lighting from world blocks can melt snow / ice on ships.
    @WrapOperation(method = "randomTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;getBrightness(Lnet/minecraft/world/level/LightLayer;Lnet/minecraft/core/BlockPos;)I"), require = 0)
    int useCombinedBrightness(ServerLevel instance, LightLayer lightLayer, BlockPos pos, Operation<Integer> original) {
        return CompatUtil.INSTANCE.getCompoundBrightness(instance, lightLayer, pos, null);
    }
}
