package org.valkyrienskies.mod.mixin.mod_compat.create;

import com.simibubi.create.foundation.utility.worldWrappers.PlacementSimulationServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.valkyrienskies.mod.mixinducks.world.level.NoVSLevelDuck;

@Mixin(PlacementSimulationServerWorld.class)
public class MixinPlacementSimulationServerWorld implements NoVSLevelDuck {
}
