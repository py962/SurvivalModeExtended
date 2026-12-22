package com.terrainlab.difficulty;

import com.terrainlab.TerrainLab;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;

/**
 * Thins natural hostile spawns in the Overworld of worlds created with this mod: 10% of normal for the
 * first day, then rising linearly to full by day 20. Older worlds are never marked and are unaffected.
 */
@EventBusSubscriber(modid = TerrainLab.MODID)
public final class NewWorldSpawnRamp {

    private static final float START_FRACTION = 0.1F;
    private static final long DAY_TICKS = 24000L;
    private static final long RAMP_DAYS = 19L;

    private NewWorldSpawnRamp() {
    }

    public static void markNewWorld(ServerLevel level) {
        NewWorldSpawnRampData.get(level).start();
    }

    /** Share of natural hostile spawns kept at this game time. */
    public static float fraction(long gameTime) {
        if (gameTime < DAY_TICKS) {
            return START_FRACTION;
        }
        float progress = (gameTime - DAY_TICKS) / (float) (RAMP_DAYS * DAY_TICKS);
        return Math.min(1.0F, START_FRACTION + (1.0F - START_FRACTION) * progress);
    }

    @SubscribeEvent
    public static void onFinalizeSpawn(FinalizeSpawnEvent event) {
        Mob mob = event.getEntity();
        if (!(mob instanceof Enemy)
                || event.getSpawnType() != EntitySpawnReason.NATURAL
                || !(event.getLevel().getLevel() instanceof ServerLevel level)
                || level.dimension() != Level.OVERWORLD
                || !NewWorldSpawnRampData.get(level).isRamping()) {
            return;
        }
        if (level.getRandom().nextFloat() >= fraction(level.getGameTime())) {
            event.setSpawnCancelled(true);
        }
    }
}
