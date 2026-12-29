package org.valkyrienskies.mod.common.assembly

import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.multiplayer.ClientPacketListener
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket
import net.minecraft.world.level.ChunkPos
import org.valkyrienskies.core.api.ships.ClientShip
import org.valkyrienskies.core.api.ships.properties.ChunkClaim
import org.valkyrienskies.core.util.pollUntilEmpty
import org.valkyrienskies.mod.api.vsApi
import org.valkyrienskies.mod.common.getShipManagingPos
import org.valkyrienskies.mod.common.isChunkInShipyard
import org.valkyrienskies.mod.common.networking.PacketRestartChunkUpdates
import org.valkyrienskies.mod.common.networking.PacketStopChunkUpdates
import org.valkyrienskies.mod.common.util.toMinecraft
import org.valkyrienskies.mod.common.vsCore
import org.valkyrienskies.mod.mixin.accessors.network.protocol.game.ClientboundSectionBlocksUpdatePacketAccessor
import org.valkyrienskies.mod.mixinducks.client.world.ClientChunkCacheDuck
import org.valkyrienskies.mod.mixinducks.feature.seamless_copy.SeamlessCopyClientPacketListenerDuck
import org.valkyrienskies.mod.mixinducks.feature.tickets.PlayerKnownShipsDuck
import org.valkyrienskies.mod.util.logger
import java.util.Queue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * @see createNewShipWithBlocks
 * @see org.valkyrienskies.mod.mixin.feature.seamless_copy.MixinClientPacketListener
 */
class SeamlessChunksManager(private val listener: ClientPacketListener) {

    companion object {
        private val logger by logger()

        // How long to wait for the blocks of a new ship. They never arrive if the ship is too far away to be tracked.
        private const val MAX_RESTART_DELAY_NANOS = 3_000_000_000L

        @JvmStatic
        fun get() = (Minecraft.getInstance().connection as? SeamlessCopyClientPacketListenerDuck)?.vs_getChunks()
    }

    private val shipQueuedUpdates = ConcurrentHashMap<ChunkClaim, ConcurrentLinkedQueue<Packet<*>>>()
    private val queuedUpdates = ConcurrentHashMap<ChunkPos, ConcurrentLinkedQueue<Packet<*>>>()
    // How many unfinished [PacketStopChunkUpdates] each chunk has. Two assemblies can share a chunk.
    private val stalledChunks = ConcurrentHashMap<Long, Int>()
    // Shipyard chunks that were not on the client yet when their updates were stopped
    private val missingChunks = LongOpenHashSet()
    private val pendingRestarts = ArrayList<PendingRestart>()

    /**
     * Chunks that may update again as soon as the client received all the [missing] ones
     */
    private class PendingRestart(val chunks: Set<ChunkPos>, val missing: Set<ChunkPos>) {
        val deadline = System.nanoTime() + MAX_RESTART_DELAY_NANOS
    }

    // Guard flag to prevent re-entrant throttling when drainDeferredBatch dispatches packets
    private var dispatching = false

    init {
        with(vsCore.simplePacketNetworking) {
            PacketStopChunkUpdates::class.registerClientHandler { (chunks) ->
                val stopped = chunks.map { it.toMinecraft() }.toSet()
                stopped.forEach { stalledChunks.merge(it.toLong(), 1, Int::plus) }
                Minecraft.getInstance().execute {
                    val level = Minecraft.getInstance().level ?: return@execute
                    stopped.forEach {
                        if (level.isChunkInShipyard(it.x, it.z) && !hasShipChunk(level, it)) {
                            missingChunks.add(it.toLong())
                        }
                    }
                }
            }
            PacketRestartChunkUpdates::class.registerClientHandler { packet ->
                Minecraft.getInstance().execute {
                    onRestartUpdates(packet)
                }
            }
        }

        vsApi.shipLoadEventClient.on { ev ->
            onShipLoad(ev.ship)
        }
    }

    private fun onShipLoad(ship: ClientShip) {
        val packets = shipQueuedUpdates.remove(ship.chunkClaim)
        if (!packets.isNullOrEmpty()) {
            logger.debug("Executing ${packets.size} deferred updates for ship ID=${ship.id} at ${ship.chunkClaim}")
            packets.pollUntilEmpty { defer(it) }
        }
        val player = Minecraft.getInstance().player
        if (player is PlayerKnownShipsDuck) {
            player.vs_addKnownShip(ship.id)
        }
    }

    private fun onRestartUpdates(packet: PacketRestartChunkUpdates) {
        val chunks = packet.chunks.map { it.toMinecraft() }.toSet()
        pendingRestarts.add(PendingRestart(chunks, chunks.filter { missingChunks.remove(it.toLong()) }.toSet()))
        processPendingRestarts()
    }

    /**
     * The server sends [PacketRestartChunkUpdates] as soon as the blocks have moved, which can be several ticks before
     * it sends the chunks of a new ship. Removing the old blocks before those chunks are here would leave nothing to
     * stand on in between, so keep the old blocks until then.
     */
    private fun processPendingRestarts() {
        if (pendingRestarts.isEmpty()) return
        val level = Minecraft.getInstance().level ?: return
        val now = System.nanoTime()
        val ready = pendingRestarts.filter { restart ->
            now - restart.deadline >= 0 || restart.missing.all { hasReceivedChunk(level, it) }
        }
        pendingRestarts.removeAll(ready)
        ready.forEach { restart(it, level) }
    }

    // Not [ClientLevel.getChunk], which returns an empty placeholder for missing ship chunks
    private fun hasShipChunk(level: ClientLevel, pos: ChunkPos) =
        (level.chunkSource as ClientChunkCacheDuck).`vs$getShipChunks`().containsKey(pos.toLong())

    private fun hasReceivedChunk(level: ClientLevel, pos: ChunkPos) =
        hasShipChunk(level, pos) || queuedUpdates[pos]?.any { it is ClientboundLevelChunkWithLightPacket } == true

    private fun restart(restart: PendingRestart, level: ClientLevel) {
        // The deferred packets are applied in order and possibly over several frames, so blocks have to appear in their
        // new place before they disappear from the old one: first new ships, then the world, then existing ships.
        val ordered = restart.chunks.sortedBy {
            when {
                it in restart.missing -> 0
                !level.isChunkInShipyard(it.x, it.z) -> 1
                else -> 2
            }
        }

        ordered.forEach { pos ->
            val stillStalled = stalledChunks.computeIfPresent(pos.toLong()) { _, n -> if (n > 1) n - 1 else null }
            if (stillStalled != null) return@forEach
            val packets = queuedUpdates.remove(pos)
            if (!packets.isNullOrEmpty()) {
                logger.debug("Executing ${packets.size} deferred updates at <${pos.x}, ${pos.z}>")
                packets.pollUntilEmpty { defer(it) }
            }
        }
    }

    // Time budget per frame for processing deferred chunk packets (in milliseconds).
    // Adapts automatically to frame rate: at 60fps we get ~16ms/frame so 5ms is ~30%;
    // at 30fps we get ~33ms/frame so 5ms is ~15%. This replaces the old fixed count
    // of 5 chunks/frame which was too slow for worlds with 1000+ ships.
    private val CHUNK_BUDGET_MS = 5L

    // Queue of packets waiting to be dispatched, processed in batches each frame
    private val deferredDispatch = ConcurrentLinkedQueue<Packet<*>>()
    // How many packets each chunk has in deferredDispatch
    private val deferredCounts = ConcurrentHashMap<Long, Int>()

    private fun defer(packet: Packet<*>) {
        deferredCounts.merge(chunkOf(packet), 1, Int::plus)
        deferredDispatch.add(packet)
    }

    private fun chunkOf(packet: Packet<*>): Long = when (packet) {
        is ClientboundBlockUpdatePacket -> ChunkPos.asLong(packet.pos)
        is ClientboundSectionBlocksUpdatePacket ->
            (packet as ClientboundSectionBlocksUpdatePacketAccessor).sectionPos.chunk().toLong()
        is ClientboundLevelChunkWithLightPacket -> ChunkPos.asLong(packet.x, packet.z)
        else -> throw IllegalStateException("Didn't know how to dispatch packet: ${packet::class}")
    }

    /**
     * Called once per render frame from setupRender to process deferred chunk packets.
     * This is the ONLY place that drains the deferred queue, ensuring exactly one
     * batch per frame regardless of how many packets arrive.
     *
     * Uses a time budget instead of a fixed count so throughput scales with how
     * fast the client can actually process chunks (affected by render chunk pooling,
     * light engine optimizations, etc.).
     */
    fun drainDeferredBatch() {
        processPendingRestarts()
        if (deferredDispatch.isEmpty()) return
        dispatching = true
        val deadline = System.currentTimeMillis() + CHUNK_BUDGET_MS
        try {
            while (deferredDispatch.isNotEmpty()) {
                val packet = deferredDispatch.peek() ?: break
                // Check time budget before processing expensive chunk packets
                if (packet is ClientboundLevelChunkWithLightPacket && System.currentTimeMillis() >= deadline) {
                    return
                }
                deferredDispatch.poll()
                deferredCounts.computeIfPresent(chunkOf(packet)) { _, n -> if (n > 1) n - 1 else null }
                when (packet) {
                    is ClientboundBlockUpdatePacket -> listener.handleBlockUpdate(packet)
                    is ClientboundSectionBlocksUpdatePacket -> listener.handleChunkBlocksUpdate(packet)
                    is ClientboundLevelChunkWithLightPacket -> listener.handleLevelChunkWithLight(packet)
                    else -> throw IllegalStateException("Didn't know how to dispatch packet: ${packet::class}")
                }
            }
        } finally {
            dispatching = false
        }
    }

    fun cleanup() {
        stalledChunks.clear()
        missingChunks.clear()
        pendingRestarts.clear()
        queuedUpdates.clear()
        shipQueuedUpdates.clear()
        deferredDispatch.clear()
        deferredCounts.clear()
    }

    /**
     * Attempt to defer a chunk update
     *
     * @return true if the chunk update was deferred, false if otherwise
     */
    fun queue(chunkX: Int, chunkZ: Int, packet: Packet<*>, level: ClientLevel): Boolean {
        // note, this will get re-called when we're processing the shipQueuedUpdates queue,
        // so if any updates in there are actually still stalled by a [PacketStopChunkUpdates] it will
        // be added to the queuedUpdates queue here (and vice versa)

        // The chunk is in the shipyard, but we don't know what ship
        if (level.isChunkInShipyard(chunkX, chunkZ) &&
            level.getShipManagingPos(chunkX, chunkZ) == null
        ) {
            logger.debug("Deferring ship update at <$chunkX, $chunkZ> for ${packet::class}")
            shipQueuedUpdates
                .computeIfAbsent(vsCore.newChunkClaimFromChunkPos(chunkX, chunkZ)) { ConcurrentLinkedQueue() }
                .add(packet)

            return true
        }

        // The chunk prevented from updating by a [PacketStopChunkUpdates]
        if (stalledChunks.containsKey(ChunkPos.asLong(chunkX, chunkZ))) {
            logger.debug("Deferring update at <$chunkX, $chunkZ> for ${packet::class}")
            queuedUpdates
                .computeIfAbsent(ChunkPos(chunkX, chunkZ)) { ConcurrentLinkedQueue() }
                .add(packet)

            return true
        }

        // Older packets of this chunk are still waiting for the next frame. Applying this one before them would
        // let them overwrite it with outdated blocks, so it has to wait behind them.
        if (!dispatching && deferredCounts.containsKey(ChunkPos.asLong(chunkX, chunkZ))) {
            defer(packet)
            return true
        }

        // Throttle shipyard chunk packets even when the ship is already loaded.
        // Without this, spawning 100 ships sends ~500 chunk packets that are all processed
        // in a single frame (each running toDenseVoxelUpdate with 4096 block lookups),
        // causing a massive client-side lag spike.
        // Skip this check when we're dispatching from the deferred queue (re-entrant call).
        if (!dispatching &&
            packet is ClientboundLevelChunkWithLightPacket &&
            level.isChunkInShipyard(chunkX, chunkZ)
        ) {
            defer(packet)
            return true
        }

        logger.trace("Received update at <$chunkX, $chunkZ> for ${packet::class}")

        return false
    }
}
