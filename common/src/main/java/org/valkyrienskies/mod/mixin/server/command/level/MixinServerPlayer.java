package org.valkyrienskies.mod.mixin.server.command.level;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.common.util.IEntityDraggingInformationProvider;

@Mixin(ServerPlayer.class)
public abstract class MixinServerPlayer extends Player {

    public MixinServerPlayer(Level level, BlockPos blockPos, float f,
        GameProfile gameProfile) {
        super(level, blockPos, f, gameProfile, null);
    }

    @Shadow
    public abstract void teleportTo(double d, double e, double f);

    @Shadow
    public ServerGamePacketListenerImpl connection;

    @Inject(
        at = @At("HEAD"),
        method = "teleportTo(DDD)V",
        cancellable = true
    )
    private void beforeTeleportTo(final double x, final double y, final double z, final CallbackInfo ci) {
        ServerLevel level = ((ServerPlayer) (Object) this).getLevel();
        final Ship ship = VSGameUtilsKt.getShipManagingPos(level, x, y, z);
        if (ship != null) {
            ci.cancel();
            final Vector3d inWorld = VSGameUtilsKt.toWorldCoordinates(ship, x, y, z);
            this.teleportTo(inWorld.x, inWorld.y, inWorld.z);
        }
    }

    @Inject(
        at = @At("HEAD"),
        method = "dismountTo",
        cancellable = true
    )
    private void beforeDismountTo(final double x, final double y, final double z, final CallbackInfo ci) {
        ServerLevel level = ((ServerPlayer) (Object) this).getLevel();
        final Ship ship = VSGameUtilsKt.getShipManagingPos(level, x, y, z);
        if (ship != null) {
            ci.cancel();

            //Predict the position 2 ticks ahead for dismount
            final Vector3d inWorld = ship.getTransform().getShipToWorld().transformPosition(x, y, z, new Vector3d());
            final Vector3d inWorldPrev = ship.getPrevTickTransform().getShipToWorld().transformPosition(x, y, z, new Vector3d());
            final Vector3d inWorldNext = inWorld.mul(3, new Vector3d()).sub(inWorldPrev.mul(2, new Vector3d()));
            this.removeVehicle();
            if (this.connection != null) {
                this.connection.dismount(inWorldNext.x, inWorldNext.y, inWorldNext.z, this.getYRot(), this.getXRot());
            }
            ((IEntityDraggingInformationProvider)this).vs$dragImmediately(ship);
        }
    }
}
