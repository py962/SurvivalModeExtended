package com.terrainlab.temperature;

import net.minecraft.world.entity.LivingEntity;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Times how long a temperature-triggered effect has run, so its physical part can start after the visuals. */
public final class ExposureDelay {

    /** Gaps up to this many ticks do not restart the exposure. */
    private static final long GAP_TICKS = 10;

    private static final Map<UUID, long[]> CLIENT = new ConcurrentHashMap<>();
    private static final Map<UUID, long[]> SERVER = new ConcurrentHashMap<>();

    private ExposureDelay() {
    }

    /** Call each tick the effect is active; true once it has run for the full delay. */
    public static boolean elapsed(LivingEntity entity) {
        long now = entity.level().getGameTime();
        Map<UUID, long[]> side = entity.level().isClientSide() ? CLIENT : SERVER;
        long[] span = side.computeIfAbsent(entity.getUUID(), id -> new long[] {now, now});
        if (now - span[1] > GAP_TICKS) {
            span[0] = now;
        }
        span[1] = now;
        return now - span[0] >= PlayerTemperatureConstants.EXPOSURE_PHYSICAL_DELAY_TICKS;
    }
}
