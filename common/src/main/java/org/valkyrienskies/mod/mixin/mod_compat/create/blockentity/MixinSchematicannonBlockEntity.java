package org.valkyrienskies.mod.mixin.mod_compat.create.blockentity;

import net.minecraft.world.phys.Vec3;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.schematics.SchematicPrinter;
import com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.CompatUtil;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

@Mixin(SchematicannonBlockEntity.class)
public class MixinSchematicannonBlockEntity {

    @Redirect(
        method = "initializePrinter",
        at = @At(
            value = "INVOKE",
            target = "Lcom/simibubi/create/content/schematics/SchematicPrinter;getAnchor()Lnet/minecraft/core/BlockPos;"
        )
    )
    private BlockPos redirectGetBlockPos(final SchematicPrinter instance) {
        final BlockEntity thisBE = BlockEntity.class.cast(this);
        final BlockPos original = instance.getAnchor();
        final Ship thisShip = VSGameUtilsKt.getShipObjectManagingPos(thisBE.getLevel(), thisBE.getBlockPos());

        return new BlockPos(
            CompatUtil.INSTANCE.toSameSpaceAs(
                thisBE.getLevel(),
                Vec3.atCenterOf(original),
                thisShip
            )
        );
    }

    @WrapOperation(
        method = {
            "launchBlock",
            "launchEntity",
            "launchBelt"
        },
        at = @At(
            value = "INVOKE",
            target = "Lcom/simibubi/create/content/schematics/cannon/SchematicannonBlockEntity;getBlockPos()Lnet/minecraft/core/BlockPos;"
        )
    )
    private BlockPos useTargetSpacePos(
        SchematicannonBlockEntity instance, Operation<BlockPos> original,
        @Local(argsOnly = true) BlockPos target
    ) {
        return new BlockPos(
            CompatUtil.INSTANCE.toSameSpaceAs(instance.getLevel(), Vec3.atCenterOf(original.call(instance)), target)
        );
    }
}
