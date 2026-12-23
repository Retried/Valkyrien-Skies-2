package org.valkyrienskies.mod.mixin.feature.poi;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiManager.Occupancy;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector4ic;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.common.util.VectorConversionsMCKt;
import org.valkyrienskies.mod.common.world.POIChunkSearcher;
import org.valkyrienskies.mod.mixinducks.world.OfLevel;

/**
 * @author Tomato
 * Allows POIs in ship space to be detected. Goals need further mixins to use the ship space positions correctly.
 *
 * <p>The ship POIs are added to whatever the original methods return, instead of replacing the methods, because
 * Canary/Lithium overwrite most of these methods. The priority has to be higher than theirs (1000), otherwise we can't
 * inject into the methods they merged.
 */
@Mixin(value = PoiManager.class, priority = 1500)
public abstract class MixinPOIManager implements OfLevel {

    @Unique
    private Level valkyrienskies$sLevel;

    @Shadow
    public abstract Stream<PoiRecord> getInChunk(Predicate<Holder<PoiType>> predicate, ChunkPos chunkPos, Occupancy occupancy);

    @Shadow
    public abstract Stream<PoiRecord> getInRange(Predicate<Holder<PoiType>> predicate, BlockPos blockPos, int i, Occupancy occupancy);

    /**
     * POIs on ships whose position in the world is at most {@code range} blocks away from {@code center}, horizontally.
     */
    @Unique
    private List<PoiRecord> vs$getShipPois(final Predicate<Holder<PoiType>> predicate, final BlockPos center,
        final int range, final Occupancy occupancy) {
        if (!(this.valkyrienskies$sLevel instanceof final ServerLevel sLevel)) {
            return Collections.emptyList();
        }
        List<PoiRecord> pois = null;
        final AABB aabb = new AABB(center).inflate((double) range + 1);
        for (final LoadedServerShip ship : VSGameUtilsKt.getShipObjectWorld(sLevel).getLoadedShips().getIntersecting(
            VectorConversionsMCKt.toJOML(aabb), VSGameUtilsKt.getDimensionId(sLevel))) {
            final Vector4ic bounds = POIChunkSearcher.INSTANCE.shipChunkBounds(ship.getActiveChunksSet());
            if (bounds == null) {
                continue;
            }
            if (pois == null) {
                pois = new ArrayList<>();
            }
            ChunkPos.rangeClosed(new ChunkPos(bounds.x(), bounds.y()), new ChunkPos(bounds.z(), bounds.w()))
                .flatMap(chunkPos -> this.getInChunk(predicate, chunkPos, occupancy))
                .filter(poi -> {
                    final Vec3 pos = vs$worldPos(poi);
                    return Math.abs(pos.x() - center.getX()) <= range && Math.abs(pos.z() - center.getZ()) <= range;
                })
                .forEach(pois::add);
        }
        return pois == null ? Collections.emptyList() : pois;
    }

    @Unique
    private List<PoiRecord> vs$getShipPoisInSphere(final Predicate<Holder<PoiType>> predicate, final BlockPos center,
        final int range, final Occupancy occupancy) {
        final List<PoiRecord> pois = vs$getShipPois(predicate, center, range, occupancy);
        if (!pois.isEmpty()) {
            pois.removeIf(poi -> vs$distanceToSqr(poi, center) > (double) range * range);
        }
        return pois;
    }

    @Unique
    private Vec3 vs$worldPos(final PoiRecord poi) {
        return POIChunkSearcher.INSTANCE.getWorldPos(poi, this.valkyrienskies$sLevel);
    }

    @Unique
    private double vs$distanceToSqr(final PoiRecord poi, final BlockPos center) {
        return vs$worldPos(poi).distanceToSqr(Vec3.atLowerCornerOf(center));
    }

    @ModifyReturnValue(method = "getInSquare", at = @At("RETURN"))
    private Stream<PoiRecord> addShipPoisInSquare(final Stream<PoiRecord> original,
        final Predicate<Holder<PoiType>> predicate, final BlockPos center, final int range, final Occupancy occupancy) {
        final List<PoiRecord> shipPois = vs$getShipPois(predicate, center, range, occupancy);
        return shipPois.isEmpty() ? original : Stream.concat(original, shipPois.stream());
    }

    // The original compares ship space positions, so it never returns the ship POIs that getInSquare gave it
    @ModifyReturnValue(method = "getInRange", at = @At("RETURN"))
    private Stream<PoiRecord> addShipPoisInRange(final Stream<PoiRecord> original,
        final Predicate<Holder<PoiType>> predicate, final BlockPos center, final int range, final Occupancy occupancy) {
        final List<PoiRecord> shipPois = vs$getShipPoisInSphere(predicate, center, range, occupancy);
        return shipPois.isEmpty() ? original : Stream.concat(original, shipPois.stream());
    }

    // region Vanilla implements these with getInRange, but Canary/Lithium don't, and they compare ship space positions.

    @WrapMethod(method = "getCountInRange")
    private long countWithShipPois(final Predicate<Holder<PoiType>> predicate, final BlockPos center, final int range,
        final Occupancy occupancy, final Operation<Long> original) {
        if (vs$getShipPoisInSphere(predicate, center, range, occupancy).isEmpty()) {
            return original.call(predicate, center, range, occupancy);
        }
        return this.getInRange(predicate, center, range, occupancy).count();
    }

    @WrapMethod(method = "getRandom")
    private Optional<BlockPos> getRandomWithShipPois(final Predicate<Holder<PoiType>> predicate,
        final Predicate<BlockPos> posPredicate, final Occupancy occupancy, final BlockPos center, final int range,
        final RandomSource random, final Operation<Optional<BlockPos>> original) {
        if (vs$getShipPoisInSphere(predicate, center, range, occupancy).isEmpty()) {
            return original.call(predicate, posPredicate, occupancy, center, range, random);
        }
        final List<BlockPos> positions = this.getInRange(predicate, center, range, occupancy)
            .map(PoiRecord::getPos).filter(posPredicate).collect(Collectors.toList());
        return positions.isEmpty() ? Optional.empty() : Optional.of(positions.get(random.nextInt(positions.size())));
    }

    @WrapMethod(method = "findClosest(Ljava/util/function/Predicate;Lnet/minecraft/core/BlockPos;ILnet/minecraft/world/entity/ai/village/poi/PoiManager$Occupancy;)Ljava/util/Optional;")
    private Optional<BlockPos> findClosestWithShipPois(final Predicate<Holder<PoiType>> predicate,
        final BlockPos center, final int range, final Occupancy occupancy,
        final Operation<Optional<BlockPos>> original) {
        if (vs$getShipPoisInSphere(predicate, center, range, occupancy).isEmpty()) {
            return original.call(predicate, center, range, occupancy);
        }
        return vs$findClosest(predicate, pos -> true, center, range, occupancy);
    }

    @WrapMethod(method = "findClosest(Ljava/util/function/Predicate;Ljava/util/function/Predicate;Lnet/minecraft/core/BlockPos;ILnet/minecraft/world/entity/ai/village/poi/PoiManager$Occupancy;)Ljava/util/Optional;")
    private Optional<BlockPos> findClosestWithShipPois(final Predicate<Holder<PoiType>> predicate,
        final Predicate<BlockPos> posPredicate, final BlockPos center, final int range, final Occupancy occupancy,
        final Operation<Optional<BlockPos>> original) {
        if (vs$getShipPoisInSphere(predicate, center, range, occupancy).isEmpty()) {
            return original.call(predicate, posPredicate, center, range, occupancy);
        }
        return vs$findClosest(predicate, posPredicate, center, range, occupancy);
    }

    @Unique
    private Optional<BlockPos> vs$findClosest(final Predicate<Holder<PoiType>> predicate,
        final Predicate<BlockPos> posPredicate, final BlockPos center, final int range, final Occupancy occupancy) {
        return this.getInRange(predicate, center, range, occupancy)
            .filter(poi -> posPredicate.test(poi.getPos()))
            .min(Comparator.comparingDouble(poi -> vs$distanceToSqr(poi, center)))
            .map(PoiRecord::getPos);
    }

    // endregion

    /**
     * Canary/Lithium add this method and use it instead of getInSquare to find portals.
     */
    @Dynamic
    @ModifyReturnValue(method = "findNearestForPortalLogic", at = @At("RETURN"), remap = false, require = 0)
    private Optional<PoiRecord> findPortalsOnShips(final Optional<PoiRecord> original, final BlockPos center,
        final int range, final Holder<PoiType> type, final Occupancy occupancy, final Predicate<PoiRecord> afterSort,
        final WorldBorder border) {
        if (original.isPresent()) {
            return original;
        }
        return vs$getShipPois(holder -> holder.value() == type.value(), center, range, occupancy).stream()
            .filter(poi -> border.isWithinBounds(poi.getPos()))
            .sorted(Comparator.comparingDouble(poi -> vs$distanceToSqr(poi, center)))
            .filter(afterSort)
            .findFirst();
    }

    @Override
    public Level getLevel() {
        return valkyrienskies$sLevel;
    }

    @Override
    public void setLevel(Level level) {
        valkyrienskies$sLevel = level;
    }
}
