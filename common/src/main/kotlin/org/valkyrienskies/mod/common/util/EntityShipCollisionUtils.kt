package org.valkyrienskies.mod.common.util

import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.SectionPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.util.Mth
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.Level
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.VoxelShape
import org.joml.primitives.AABBd
import org.joml.primitives.AABBdc
import org.joml.primitives.AABBi
import org.valkyrienskies.core.api.ships.Ship
import org.valkyrienskies.core.internal.collision.VsiConvexPolygonc
import org.valkyrienskies.core.util.extend
import org.valkyrienskies.core.util.toAABBd
import org.valkyrienskies.core.api.ships.properties.ShipId
import org.valkyrienskies.mod.common.allShips
import org.valkyrienskies.mod.common.dimensionId
import org.valkyrienskies.mod.common.getLoadedShipManagingPos
import org.valkyrienskies.mod.common.shipObjectWorld
import org.valkyrienskies.mod.common.vsCore
import org.valkyrienskies.mod.mixinducks.feature.tickets.PlayerKnownShipsDuck
import org.valkyrienskies.mod.util.BugFixUtil
import java.util.concurrent.ConcurrentHashMap
import java.util.stream.Stream

object EntityShipCollisionUtils {

    /**
     * Tracks recently-spawned ships by their ID and the time ([System.nanoTime]) they were created.
     * Ships in this grace period are excluded from unloaded-ship collision checks
     * to prevent freezing the player when a new ship is assembled nearby but its
     * chunks haven't loaded yet.
     *
     * This uses the real time because the client and every integrated server share it, and their tick counts differ.
     * The grace period has to end, otherwise players fall through these ships when they rejoin the world.
     */
    private val recentlySpawnedShips = ConcurrentHashMap<ShipId, Long>()
    private const val SPAWN_GRACE_PERIOD_NANOS = 5_000_000_000L

    @JvmStatic
    fun markShipAsRecentlySpawned(shipId: ShipId) {
        recentlySpawnedShips[shipId] = System.nanoTime()
    }

    @JvmStatic
    fun isInSpawnGracePeriod(shipId: ShipId): Boolean {
        val spawnTime = recentlySpawnedShips[shipId] ?: return false
        if (System.nanoTime() - spawnTime <= SPAWN_GRACE_PERIOD_NANOS) return true
        recentlySpawnedShips.remove(shipId, spawnTime)
        return false
    }

    // Items lying on the ground only move every 4 ticks, so this has to be longer than that
    private const val MAX_TICKS_TO_LIFT_AFTER_SHIP = 10
    // Snapping to the block grid moves blocks by up to half a block, and a bit more if the ship was slightly tilted
    private const val MAX_LIFT_AFTER_SHIP = 0.9
    private const val LIFT_EPSILON = 1.0e-7

    /**
     * When a ship is disassembled, its blocks snap to the block grid of the world and end up slightly inside of the
     * entities that stood on it. Minecraft ignores blocks that an entity is already inside of, so the entity would fall
     * through the deck. Put it on top of these blocks instead.
     */
    @JvmStatic
    fun liftOutOfDisassembledShip(entity: Entity) {
        if (entity !is IEntityDraggingInformationProvider) return
        if (entity.draggingInformation.ticksSinceSupportedByShip > MAX_TICKS_TO_LIFT_AFTER_SHIP) return
        // The client decides where a player is
        if (entity.noPhysics || entity.isPassenger || entity is ServerPlayer) return
        val level = entity.level
        val box = entity.boundingBox
        // Deflated, because touching a block is fine
        if (level.noBlockCollisionAt(entity, box)) return
        // Still on a ship, which merely moved next to these blocks
        if (getShipPolygonsCollidingWithEntity(entity, Vec3(0.0, -0.5, 0.0), box, level).isNotEmpty()) return

        // Ignore everything higher, such as a wall next to the entity. It does not support the entity.
        var lift = 0.0
        while (true) {
            val lifted = box.move(0.0, lift, 0.0).deflate(LIFT_EPSILON)
            val top = level.getBlockCollisions(entity, lifted)
                .flatMap { it.toAabbs() }
                .filter { it.intersects(lifted) && it.maxY - box.minY <= MAX_LIFT_AFTER_SHIP }
                .maxOfOrNull { it.maxY } ?: break
            lift = top - box.minY
        }
        if (lift == 0.0) return
        entity.setPos(entity.x, entity.y + lift, entity.z)
    }

    private fun Level.noBlockCollisionAt(entity: Entity, box: AABB) =
        getBlockCollisions(entity, box.deflate(LIFT_EPSILON)).all { it.isEmpty }

    private const val PARTICLE_COLLISION_BOX_EXPANSION = 0.00390625 //1.0 / 256.0

    private val collider = vsCore.entityPolygonCollider

    private fun getShipyardChunkAABBAround(ship: Ship): AABBi {
        val box = AABBi()
        // Since we don't know how big the ship is vertically we'll just have to trust the shipAABB and add some margin of error.
        val minY = (ship.shipAABB?.minY() ?: Mth.floor(ship.transform.position.y())) - 16
        val maxY = (ship.shipAABB?.maxY() ?: Mth.ceil(ship.transform.position.y())) + 16
        ship.activeChunksSet.forEach { x, z ->
            val minX = SectionPos.sectionToBlockCoord(x)
            val minZ = SectionPos.sectionToBlockCoord(z)
            val maxX = SectionPos.sectionToBlockCoord(x, 15)
            val maxZ = SectionPos.sectionToBlockCoord(z, 15)
            box.union(minX, minY, minZ).union(maxX, maxY, maxZ)
        }
        return box
    }

    private fun getAllShipsIntersectingEvenIfNotYetFullyLoaded(level: Level, aabb: AABBd): Stream<Ship> {
        // shipAABB and worldAABB are sometimes too small when ship was just loaded for the first time.
        // To circumvent this, we use activeChunksSet to find a rougher bounding box which should always contain the entire ship.
        return level.allShips.stream().filter { ship ->
            ship.chunkClaimDimension == level.dimensionId &&
            getShipyardChunkAABBAround(ship).toAABBd(AABBd()).transform(ship.shipToWorld).intersectsAABB(aabb)
        }
    }

    @JvmStatic
    fun isCollidingWithUnloadedShips(entity: Entity): Boolean {
        val level = entity.level

        if (level is ServerLevel || (level.isClientSide && level is ClientLevel)) {
            if (level.isClientSide && level is ClientLevel && !level.shipObjectWorld.isSyncedWithServer) {
                return true
            }

            val aabb = entity.boundingBox.toJOML()
            return getAllShipsIntersectingEvenIfNotYetFullyLoaded(level, aabb)
                .allMatch { ship ->
                    // Skip collision check for recently-spawned ships whose chunks are still
                    // loading. Without this, spawning a new ship near a player would freeze
                    // them because isCollidingWithUnloadedShips returns true (the new ship's
                    // chunks haven't loaded yet), which cancels all entity movement.
                    // This must be checked BEFORE vs_isKnownShip, because the player won't
                    // know about a brand-new ship yet either.
                    if (isInSpawnGracePeriod(ship.id)) {
                        return@allMatch true // pretend it's loaded → don't block movement
                    }
                    if (entity is PlayerKnownShipsDuck && !entity.vs_isKnownShip(ship.id)) {
                        return@allMatch false
                    }
                    val aabbInShip = AABBd(aabb).transform(ship.worldToShip)
                    areAllChunksLoaded(ship, aabbInShip, level)
                }
                .not()
        }

        return false
    }

    private fun areAllChunksLoaded(ship: Ship, aABB: AABBdc, level: Level): Boolean {
        val minX = (Mth.floor(aABB.minX() - 1.0E-7) - 1) shr 4
        val maxX = (Mth.floor(aABB.maxX() + 1.0E-7) + 1) shr 4
        val minZ = (Mth.floor(aABB.minZ() - 1.0E-7) - 1) shr 4
        val maxZ = (Mth.floor(aABB.maxZ() + 1.0E-7) + 1) shr 4

        for (chunkX in minX..maxX) {
            for (chunkZ in minZ..maxZ) {
                if (ship.activeChunksSet.contains(chunkX, chunkZ) &&
                    level.getChunkForCollisions(chunkX, chunkZ) == null
                ) {
                    return false
                }
            }
        }

        return true
    }

    /**
     * @return [movement] modified such that the entity collides with ships.
     */
    fun adjustEntityMovementForShipCollisions(
        entity: Entity?,
        movement: Vec3,
        entityBoundingBox: AABB,
        world: Level
    ): Vec3 {
        // Inflate the bounding box more for players than other entities, to give players a better collision result.
        // Note that this increases the cost of doing collision, so we only do it for the players
        val inflation = if (entity is Player) 0.5 else 0.1
        val stepHeight: Double = entity?.maxUpStep?.toDouble() ?: 0.0
        // Add [max(stepHeight - inflation, 0.0)] to search for polygons we might collide with while stepping

        // This part was slightly changed to inflate the bounding box in y-axis and adjust the center point. - Bunting_chj
        val collidingShipPolygons =
            getShipPolygonsCollidingWithEntity(
                entity, Vec3(movement.x(), movement.y() + stepHeight / 2, movement.z()),
                entityBoundingBox.inflate(inflation, inflation + stepHeight / 2, inflation), world
            )

        if (collidingShipPolygons.isEmpty()) {
            return movement
        }

        val collisionBoundingBox = if (entity == null) {
            entityBoundingBox.inflate(PARTICLE_COLLISION_BOX_EXPANSION)
        } else {
            entityBoundingBox
        }

        val (newMovement, shipCollidingWith) = collider.adjustEntityMovementForPolygonCollisions(
            movement.toJOML(), collisionBoundingBox.toJOML(), stepHeight, collidingShipPolygons
        )
        if (entity != null) {
            val standingOnShip = entity.level.getLoadedShipManagingPos(entity.onPos)
            if (shipCollidingWith != null && standingOnShip != null && standingOnShip.id == shipCollidingWith) {
                // Update the [IEntity.lastShipStoodOn]
                (entity as IEntityDraggingInformationProvider).draggingInformation.lastShipStoodOn = shipCollidingWith
                for (entityRiding in entity.indirectPassengers) {
                    (entityRiding as IEntityDraggingInformationProvider).draggingInformation.lastShipStoodOn = shipCollidingWith
                }
            }
        }
        return newMovement.toMinecraft()
    }

    /**
     * It takes a moment until a new ship is part of the loaded ships. The blocks are already gone from the world by then,
     * so entities would fall during that time.
     */
    private fun getAssembledButNotYetLoadedShips(world: Level): List<Ship> {
        if (world !is ServerLevel || recentlySpawnedShips.isEmpty()) return emptyList()
        val shipWorld = world.shipObjectWorld
        return recentlySpawnedShips.keys.filter { isInSpawnGracePeriod(it) && !shipWorld.loadedShips.contains(it) }
            .mapNotNull { shipWorld.allShips.getById(it) }
            .filter { it.chunkClaimDimension == world.dimensionId }
    }

    fun getShipPolygonsCollidingWithEntity(
        entity: Entity?,
        movement: Vec3,
        entityBoundingBox: AABB,
        world: Level
    ): List<VsiConvexPolygonc> {
        val entityBoxWithMovement = entityBoundingBox.expandTowards(movement)
        val collidingPolygons: MutableList<VsiConvexPolygonc> = ArrayList()
        val entityBoundingBoxExtended = entityBoundingBox.toJOML().extend(movement.toJOML())
        val loadedShips = world.shipObjectWorld.loadedShips
        val ships: Iterable<Ship> = loadedShips.getIntersecting(entityBoundingBoxExtended, world.dimensionId)
        for (shipObject in ships + getAssembledButNotYetLoadedShips(world)) {
            val shipTransform = shipObject.transform
            val entityPolyInShipCoordinates: VsiConvexPolygonc = collider.createPolygonFromAABB(
                entityBoxWithMovement.toJOML(),
                shipTransform.worldToShip
            )
            val entityBoundingBoxInShipCoordinates: AABBdc = entityPolyInShipCoordinates.getEnclosingAABB(AABBd())
            if (BugFixUtil.isCollisionBoxTooBig(entityBoundingBoxInShipCoordinates.toMinecraft())) {
                // Box too large, skip it
                continue
            }
            val shipBlockCollisionStream =
                world.getBlockCollisions(entity, entityBoundingBoxInShipCoordinates.toMinecraft())
            shipBlockCollisionStream.forEach { voxelShape: VoxelShape ->
                voxelShape.forAllBoxes { minX, minY, minZ, maxX, maxY, maxZ ->
                    val shipPolygon: VsiConvexPolygonc = vsCore.entityPolygonCollider.createPolygonFromAABB(
                        AABBd(minX, minY, minZ, maxX, maxY, maxZ),
                        shipTransform.shipToWorld,
                        shipObject.id
                    )
                    collidingPolygons.add(shipPolygon)
                }
            }
        }
        return collidingPolygons
    }
}
