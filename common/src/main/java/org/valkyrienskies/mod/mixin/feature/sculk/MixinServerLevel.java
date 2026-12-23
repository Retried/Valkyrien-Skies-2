package org.valkyrienskies.mod.mixin.feature.sculk;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gameevent.GameEventListener;
import net.minecraft.world.phys.Vec3;
import org.joml.primitives.AABBd;
import org.joml.primitives.AABBic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

@Mixin(ServerLevel.class)
public abstract class MixinServerLevel {
    @Shadow
    private List<GameEvent.Message> gameEventMessages;

    @Shadow
    protected abstract void handleGameEventMessagesInQueue(List<GameEvent.Message> list);

    @WrapMethod(method = "gameEvent")
    private void visitShipListeners(GameEvent gameEvent, Vec3 vec3, GameEvent.Context context, Operation<Void> original) {
        final ServerLevel level = ServerLevel.class.cast(this);
        int i = gameEvent.getNotificationRadius();

        // Treat on-ship events as in-world events.
        Ship sourceShip = VSGameUtilsKt.getShipManagingPos(level, vec3);
        if (sourceShip != null) {
            vec3 = VSGameUtilsKt.toWorldCoordinates(sourceShip, vec3);
        }
        Vec3 finalVec = vec3;

        // Wrap original behavior
        original.call(gameEvent, finalVec, context);

        // Then check the ships
        BlockPos blockPos = new BlockPos(vec3);
        AABBd sourceAABB = new AABBd(
                blockPos.getX() - i, blockPos.getY() - i, blockPos.getZ() - i,
                blockPos.getX() + i, blockPos.getY() + i, blockPos.getZ() + i
        );
        VSGameUtilsKt.getAllShips(level).stream().filter(
                ship -> ship.getWorldAABB().intersectsSphere(finalVec.x, finalVec.y, finalVec.z, Math.pow(i, 2))
        ).forEach(
                ship -> {
                    AABBic temp = ship.getShipAABB();
                    if (temp == null) return;
                    AABBd shipAABB = new AABBd(
                            temp.minX(), temp.minY(), temp.minZ(),
                            temp.maxX(), temp.maxY(), temp.maxZ()
                    );
                    // When dealing with ships in a loop, always use .transform(..., dest) instead of .transform(...)
                    // Otherwise you'll modify your out-of-loop AABBs and stuff like that!
                    AABBd intersection = shipAABB.intersection(sourceAABB.transform(ship.getWorldToShip(), new AABBd()), new AABBd());
                    BlockPos minB = new BlockPos(intersection.minX, intersection.minY, intersection.minZ);
                    BlockPos maxB = new BlockPos(intersection.maxX, intersection.maxY, intersection.maxZ);
                    int j = SectionPos.blockToSectionCoord(minB.getX());
                    int k = SectionPos.blockToSectionCoord(minB.getY());
                    int l = SectionPos.blockToSectionCoord(minB.getZ());
                    int m = SectionPos.blockToSectionCoord(maxB.getX());
                    int n = SectionPos.blockToSectionCoord(maxB.getY());
                    int o = SectionPos.blockToSectionCoord(maxB.getZ());

                    // Copy-paste of original code, except we iterate through ship chunks

                    List<GameEvent.Message> list = new ArrayList<>();
                    BiConsumer<GameEventListener, Vec3> listenerVisitor = (gameEventListener, vec32) ->
                        (gameEventListener.handleEventsImmediately() ? list : this.gameEventMessages)
                            .add(new GameEvent.Message(gameEvent, finalVec, context, gameEventListener, vec32));

                    for (int p = j; p <= m; ++p) {
                        for (int q = l; q <= o; ++q) {
                            ChunkAccess chunkAccess = level.getChunkSource().getChunkNow(p, q);
                            if (chunkAccess != null) {
                                for (int r = k; r <= n; ++r) {
                                    chunkAccess.getEventDispatcher(r).walkListeners(gameEvent, finalVec, context, listenerVisitor);
                                }
                            }
                        }
                    }

                    if (!list.isEmpty()) {
                        this.handleGameEventMessagesInQueue(list);
                    }
                });
    }
}
