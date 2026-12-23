package org.valkyrienskies.mod.mixinducks.mod_compat.nvidium;

import me.jellysquid.mods.sodium.client.render.chunk.compile.ChunkBuildBuffers;

public interface ChunkBuildContextDuck {

    /**
     * @return The buffers to mesh ship sections into, or null if the normal ones are to be used
     */
    ChunkBuildBuffers vs$getShipBuffers();

}
