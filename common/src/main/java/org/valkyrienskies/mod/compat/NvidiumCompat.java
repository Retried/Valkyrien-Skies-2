package org.valkyrienskies.mod.compat;

import me.cortex.nvidium.sodiumCompat.NvidiumCompactChunkVertex;
import me.jellysquid.mods.sodium.client.SodiumClientMod;
import me.jellysquid.mods.sodium.client.render.chunk.vertex.format.ChunkMeshFormats;
import me.jellysquid.mods.sodium.client.render.chunk.vertex.format.ChunkVertexType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

/**
 * Nvidium draws the terrain with its own mesh shaders, which cannot move single chunks around. So with Nvidium:
 * <ul>
 *     <li>ship sections are meshed in Sodium's vertex format instead of Nvidium's,</li>
 *     <li>their meshes go into Sodium's buffers and not into Nvidium's,</li>
 *     <li>ships are drawn by a Sodium chunk renderer of our own (see {@link SodiumCompat}).</li>
 * </ul>
 */
public final class NvidiumCompat {

    private NvidiumCompat() {
    }

    /**
     * @return Whether the vertex type is Nvidium's, that is, whether Nvidium draws the terrain
     */
    public static boolean isNvidiumVertexType(final ChunkVertexType vertexType) {
        // Do not touch Nvidium's classes unless it is installed
        return LoadedMods.getNvidium() && Impl.isNvidiumVertexType(vertexType);
    }

    /**
     * The vertex type for ship sections while Nvidium draws the terrain. It is the one Sodium itself would use, because
     * the buffers of Sodium's render regions are made for that one.
     */
    public static ChunkVertexType getShipVertexType() {
        return SodiumClientMod.canUseVanillaVertices() ? ChunkMeshFormats.VANILLA_LIKE : ChunkMeshFormats.COMPACT;
    }

    /**
     * Also called from Sodium's chunk builder threads.
     */
    public static boolean isShipChunk(final int chunkX, final int chunkZ) {
        final ClientLevel level = Minecraft.getInstance().level;
        return level != null && VSGameUtilsKt.isChunkInShipyard(level, chunkX, chunkZ);
    }

    private static final class Impl {
        static boolean isNvidiumVertexType(final ChunkVertexType vertexType) {
            return vertexType == NvidiumCompactChunkVertex.INSTANCE;
        }
    }
}
