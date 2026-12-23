package org.valkyrienskies.mod.mixin.feature.sculk;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.VibrationParticleOption;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.BlockPositionSource;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gameevent.PositionSource;
import net.minecraft.world.level.gameevent.vibrations.VibrationListener;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.common.util.VectorConversionsMCKt;

@Mixin(VibrationListener.class)
public abstract class MixinVibrationListener {
    @WrapMethod(
            method = "scheduleSignal"
    )
    private void scheduleSignal(
        ServerLevel level, GameEvent gameEvent, GameEvent.Context context, Vec3 pos, Vec3 sensorPos,
        Operation<Void> original
    ) {
        original.call(level, gameEvent, context,
            VectorConversionsMCKt.toMinecraft(VSGameUtilsKt.getWorldCoordinates(level, new BlockPos(pos), VectorConversionsMCKt.toJOML(pos))),
            VectorConversionsMCKt.toMinecraft(VSGameUtilsKt.getWorldCoordinates(level, new BlockPos(sensorPos), VectorConversionsMCKt.toJOML(sensorPos)))
        );
    }

    /**
     * The particle flies to the listener's position source, which is in the shipyard for a sensor on a ship.
     */
    @WrapOperation(method = "scheduleSignal", at = @At(value = "NEW",
        target = "(Lnet/minecraft/world/level/gameevent/PositionSource;I)Lnet/minecraft/core/particles/VibrationParticleOption;"))
    private VibrationParticleOption particleToWorldPos(final PositionSource source, final int arrivalInTicks,
        final Operation<VibrationParticleOption> original, @Local(argsOnly = true) final ServerLevel level) {
        final Optional<Vec3> pos = source.getPosition(level);
        if (pos.isEmpty() || VSGameUtilsKt.getShipManagingPos(level, pos.get()) == null) {
            return original.call(source, arrivalInTicks);
        }
        // There is no position source for a Vec3, so this is off by up to half a block.
        return original.call(
            new BlockPositionSource(new BlockPos(VSGameUtilsKt.toWorldCoordinates(level, pos.get()))), arrivalInTicks);
    }

    @WrapMethod(method = "isOccluded")
    private static boolean adjustOcclusionForWorldPosition(Level level, Vec3 pos1, Vec3 pos2, Operation<Boolean> original) {
        Ship ship1 = VSGameUtilsKt.getShipManagingPos(level, pos1);
        Ship ship2 = VSGameUtilsKt.getShipManagingPos(level, pos2);
        if (ship1 == ship2) {
            // Use vanilla behavior if and only if ships match.
            // Otherwise, we risk traversing millions of blocks from one shipyard to another.
            return original.call(level, pos1, pos2);
        }
        // Transform both positions to world and check occlusion.
        Vec3 pos1InWorld = VectorConversionsMCKt.toMinecraft(VSGameUtilsKt.getWorldCoordinates(level, new BlockPos(pos1), VectorConversionsMCKt.toJOML(pos1)));
        Vec3 pos2InWorld = VectorConversionsMCKt.toMinecraft(VSGameUtilsKt.getWorldCoordinates(level, new BlockPos(pos2), VectorConversionsMCKt.toJOML(pos2)));
        if (original.call(level, pos1InWorld, pos2InWorld)) {
            return true;
        }
        // For both ships, check occlusion as if the event has fired on the same ship.
        boolean result = false;
        if (ship2 != null) {
            Vec3 pos1InShip2 = VectorConversionsMCKt.toMinecraft(ship2.getWorldToShip().transformPosition(VectorConversionsMCKt.toJOML(pos1InWorld)));
            result |= original.call(level, pos1InShip2, pos2);
        }
        if (ship1 != null) {
            Vec3 pos2InShip1 = VectorConversionsMCKt.toMinecraft(ship1.getWorldToShip().transformPosition(VectorConversionsMCKt.toJOML(pos2InWorld)));
            result |= original.call(level, pos1, pos2InShip1);
        }
        return result;
    }
}
