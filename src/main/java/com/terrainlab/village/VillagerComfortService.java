package com.terrainlab.village;

import com.terrainlab.data.SeasonSavedData;
import com.terrainlab.registry.ModAttachments;
import com.terrainlab.season.SeasonManager;
import com.terrainlab.season.SolarTime;
import com.terrainlab.temperature.AltitudeAdjuster;
import com.terrainlab.temperature.HeatFloodFill;
import com.terrainlab.temperature.HeatSourceData;
import com.terrainlab.temperature.LocalTemperatureService;
import com.terrainlab.temperature.SkyExposureEffect;
import com.terrainlab.temperature.SkyExposureService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Cold villagers drift toward warmth (lit campfires and hearths, shelter at night) and hot ones toward
 * shade and away from heat. Only a nudge: one chance in three per read, and only to a nearby spot that
 * is clearly more comfortable. Never toward the sun when cold, never into water, never onto or beside
 * fire, lava, magma or a campfire.
 */
public final class VillagerComfortService {

    private static final float CHANCE = 1.0F / 3.0F;
    private static final int SAMPLES = 20;
    private static final int HEAT_SEARCH_RADIUS = 24;
    private static final int CAMPFIRE_STANDOFF = 2;
    private static final double MIN_GAIN = 3.0; // degrees C
    private static final float WALK_SPEED = 0.5F;

    private VillagerComfortService() {
    }

    public static boolean isUncomfortable(Villager villager) {
        return villager.getData(ModAttachments.VILLAGER_THERMAL_STATE.get()) != VillagerThermalState.COMFORTABLE;
    }

    /**
     * Maybe walks to the most comfortable reachable spot within {@code radius} of {@code centre}.
     * True when a walk was set.
     */
    public static boolean seek(Villager villager, ServerLevel level, BlockPos centre, int radius) {
        VillagerThermalState state = villager.getData(ModAttachments.VILLAGER_THERMAL_STATE.get());
        if (state == VillagerThermalState.COMFORTABLE) return false;
        if (VillagerFearService.isFearful(villager, level.getGameTime())) return false;
        RandomSource random = villager.getRandom();
        if (random.nextFloat() >= CHANCE) return false;

        boolean cold = state == VillagerThermalState.COLD;
        Climate climate = Climate.at(level, villager.blockPosition());

        List<BlockPos> candidates = new ArrayList<>();
        if (cold) {
            // Rings around lit campfires and hearths near the centre.
            for (HeatSourceData source : heatIndex(level).near(centre, HEAT_SEARCH_RADIUS)) {
                BlockPos fire = source.sourcePos();
                if (!isLitCampfire(level, fire) || fire.distManhattan(centre) > radius + CAMPFIRE_STANDOFF + 2) continue;
                for (Direction dir : Direction.Plane.HORIZONTAL) {
                    BlockPos spot = standable(level, fire.relative(dir, CAMPFIRE_STANDOFF), centre.getY());
                    if (spot != null && spot.closerThan(centre, radius + 0.5)) candidates.add(spot);
                }
            }
        }
        for (int i = 0; i < SAMPLES; i++) {
            BlockPos spot = standable(level, centre.offset(random.nextIntBetweenInclusive(-radius, radius), 0,
                    random.nextIntBetweenInclusive(-radius, radius)), centre.getY());
            if (spot != null && spot.closerThan(centre, radius + 0.5)) candidates.add(spot);
        }

        double current = feltAt(level, villager.blockPosition(), climate, cold);
        BlockPos best = null;
        double bestGain = MIN_GAIN;
        for (BlockPos spot : candidates) {
            double t = feltAt(level, spot, climate, cold);
            double gain = cold ? t - current : current - t;
            if (gain >= bestGain) {
                bestGain = gain;
                best = spot;
            }
        }
        if (best == null) return false;
        villager.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(best, WALK_SPEED, 0));
        return true;
    }

    /** Outdoor temperature and the sun/night shift, once per decision. */
    private record Climate(double outdoor, double sunDelta) {
        static Climate at(ServerLevel level, BlockPos pos) {
            long offset = SeasonSavedData.get(level).getSeasonalOffset();
            var season = SeasonManager.getCurrentTemperatureSeason(level.getGameTime(), offset);
            double night = SolarTime.nightFraction(level);
            double outdoor = AltitudeAdjuster.apply(LocalTemperatureService.getBlendedProfile(level, pos), pos.getY())
                    .getTemperature(season, night);
            double sun = level.isRainingAt(pos) ? 0.0 : SkyExposureEffect.SUN_BONUS * (1.0 - 2.0 * night);
            return new Climate(outdoor, sun);
        }
    }

    /**
     * Estimated temperature at {@code pos}: outdoor, shelter, heat sources and the sun. For a cold villager
     * only the sun's chill counts, never its warmth, so it doesn't seek sunlight; only campfires and hearths
     * count as warmth.
     */
    private static double feltAt(ServerLevel level, BlockPos pos, Climate climate, boolean cold) {
        double exposure = SkyExposureService.getExposure(level, pos);
        double t = climate.outdoor()
                + (1.0 - exposure) * SkyExposureEffect.SHADE_BLEND_FRACTION * (20.0 - climate.outdoor());
        double sun = exposure * climate.sunDelta();
        t += cold ? Math.min(0.0, sun) : sun;
        for (HeatSourceData source : heatIndex(level).near(pos, HeatFloodFill.RADIUS)) {
            if (cold && !isLitCampfire(level, source.sourcePos())) continue;
            t += source.contributionAt(level, pos);
        }
        return t;
    }

    /** A safe place to stand in the column at x/z near {@code refY}, or null. */
    private static BlockPos standable(ServerLevel level, BlockPos column, int refY) {
        for (int dy = 3; dy >= -3; dy--) {
            BlockPos pos = new BlockPos(column.getX(), refY + dy, column.getZ());
            BlockPos below = pos.below();
            BlockState floor = level.getBlockState(below);
            if (!floor.isFaceSturdy(level, below, Direction.UP) || isHazard(floor)) continue;
            if (!clear(level, pos) || !clear(level, pos.above())) continue;
            if (nearHazard(level, pos)) return null;
            return pos;
        }
        return null;
    }

    private static boolean clear(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() && level.getFluidState(pos).isEmpty()
                && !isHazard(level.getBlockState(pos));
    }

    private static boolean nearHazard(ServerLevel level, BlockPos pos) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
            if (isHazard(level.getBlockState(p)) || level.getFluidState(p).is(net.minecraft.tags.FluidTags.LAVA)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isHazard(BlockState state) {
        return state.is(BlockTags.FIRE) || state.is(BlockTags.CAMPFIRES) || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.LAVA) || state.is(Blocks.LAVA_CAULDRON) || state.is(Blocks.POWDER_SNOW)
                || state.is(Blocks.CACTUS) || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.WITHER_ROSE);
    }

    private static boolean isLitCampfire(ServerLevel level, BlockPos pos) {
        return CampfireBlock.isLitCampfire(level.getBlockState(pos));
    }

    private static com.terrainlab.temperature.HeatSourceIndex heatIndex(ServerLevel level) {
        return level.getData(ModAttachments.HEAT_SOURCE_INDEX.get());
    }
}
