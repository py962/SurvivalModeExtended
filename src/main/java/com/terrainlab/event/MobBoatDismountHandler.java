package com.terrainlab.event;

import com.terrainlab.TerrainLab;
import com.terrainlab.entity.HouseboatEntity;
import com.terrainlab.util.SafeSpotFinder;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Makes non-player mobs riding any {@link AbstractBoat} (including houseboats) disembark once they
 * have been aboard for 5 seconds and solid ground is within reach, clear of the boat. A mob that has
 * just got off can't be picked up by the same boat for 10 seconds. Riders found aboard after a
 * reload are picked up by a scan once a second.
 */
@EventBusSubscriber(modid = TerrainLab.MODID)
public class MobBoatDismountHandler {

    private static final boolean DEBUG_LOGGING = false;

    private static final int DISMOUNT_DELAY_TICKS = 100; // 5 seconds
    private static final int REBOARD_COOLDOWN_TICKS = 200; // 10 seconds
    private static final int RIDER_SCAN_INTERVAL = 20;
    private static final int GROUND_SEARCH_RADIUS = 3;
    private static final int GROUND_SEARCH_UP = 3;
    private static final int GROUND_SEARCH_DOWN = 3;
    // A houseboat hanging from a ghast may be further above the ground.
    private static final int GROUND_SEARCH_DOWN_SUSPENDED = 6;
    // Landing spots must keep the mob this far from the boat, or the boat picks it up again.
    private static final double BOAT_CLEARANCE = 0.5;

    // Game time and dimension in which each tracked mob boarded a boat; cleared on any dismount.
    private static final Map<UUID, Boarding> BOARD_TICK = new HashMap<>();
    // Boat each mob last got off, and the game time until which it can't board that boat again.
    private static final Map<UUID, Disembarked> DISEMBARKED = new HashMap<>();

    private record Boarding(long boardedAt, ResourceKey<Level> dimension) {
    }

    private record Disembarked(UUID boat, long until) {
    }

    @SubscribeEvent
    public static void onMount(EntityMountEvent event) {
        if (event.isDismounting()) {
            // Covers every dismount path, including the stopRiding call below.
            BOARD_TICK.remove(event.getEntityMounting().getUUID());
            return;
        }

        if (!(event.getEntityMounting() instanceof Mob mob)) return; // excludes Player
        if (!(event.getEntityBeingMounted() instanceof AbstractBoat boat)) return;
        if (mob.level().isClientSide()) return;

        long now = mob.level().getGameTime();
        Disembarked off = DISEMBARKED.get(mob.getUUID());
        if (off != null) {
            if (now < off.until() && off.boat().equals(boat.getUUID())) {
                event.setCanceled(true);
                return;
            }
            DISEMBARKED.remove(mob.getUUID());
        }

        BOARD_TICK.put(mob.getUUID(), new Boarding(now, mob.level().dimension()));
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;

        long now = level.getGameTime();

        if (now % RIDER_SCAN_INTERVAL == 0) {
            trackUntrackedRiders(level, now);
            DISEMBARKED.values().removeIf(d -> now >= d.until());
        }
        if (BOARD_TICK.isEmpty()) return;

        // Iterate a copy: stopRiding re-enters onMount, which removes from BOARD_TICK.
        for (UUID id : BOARD_TICK.keySet().toArray(new UUID[0])) {
            Boarding boarding = BOARD_TICK.get(id);
            if (boarding == null) continue;
            if (!boarding.dimension().equals(level.dimension())) continue; // handled by its own level's tick
            if (now - boarding.boardedAt() < DISMOUNT_DELAY_TICKS) continue;

            Entity entity = level.getEntity(id);
            if (!(entity instanceof Mob mob)) continue; // not currently loaded; keep tracking
            if (!mob.isAlive()) {
                BOARD_TICK.remove(id);
                continue;
            }
            if (!(mob.getVehicle() instanceof AbstractBoat boat)) {
                BOARD_TICK.remove(id);
                continue;
            }
            // A pet stays aboard while its owner is in the same boat or asleep aboard it.
            if (mob instanceof net.minecraft.world.entity.OwnableEntity pet && pet.getOwner() != null
                    && (pet.getOwner().getVehicle() == boat || pet.getOwner().isSleeping())) {
                continue;
            }

            BlockPos safe = findLandingSpot(level, mob, boat);
            if (safe == null) continue; // no ground in reach yet; retry next tick

            if (DEBUG_LOGGING) {
                // TerrainLab.LOGGER.info("[MobBoatDismount] {} disembarking at {}", id, safe);
            }

            mob.stopRiding();
            mob.teleportTo(safe.getX() + 0.5, safe.getY(), safe.getZ() + 0.5);
            BOARD_TICK.remove(id);
            DISEMBARKED.put(id, new Disembarked(boat.getUUID(), now + REBOARD_COOLDOWN_TICKS));
        }
    }

    /** Mobs riding boats with no boarding record (loaded from disk) start their wait now. */
    private static void trackUntrackedRiders(ServerLevel level, long now) {
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof Mob mob && mob.getVehicle() instanceof AbstractBoat
                    && !BOARD_TICK.containsKey(mob.getUUID())) {
                BOARD_TICK.put(mob.getUUID(), new Boarding(now, level.dimension()));
            }
        }
    }

    /** Nearest standable spot within reach where the mob wouldn't touch the boat. */
    private static BlockPos findLandingSpot(ServerLevel level, Mob mob, AbstractBoat boat) {
        int down = boat instanceof HouseboatEntity houseboat && houseboat.isSuspendedFromGhast()
                ? GROUND_SEARCH_DOWN_SUSPENDED : GROUND_SEARCH_DOWN;
        AABB keepClear = boat.getBoundingBox().inflate(BOAT_CLEARANCE, 0.0, BOAT_CLEARANCE);
        BlockPos origin = boat.blockPosition();
        BlockPos best = null;
        double bestDistSq = Double.MAX_VALUE;

        for (int dx = -GROUND_SEARCH_RADIUS; dx <= GROUND_SEARCH_RADIUS; dx++) {
            for (int dy = -down; dy <= GROUND_SEARCH_UP; dy++) {
                for (int dz = -GROUND_SEARCH_RADIUS; dz <= GROUND_SEARCH_RADIUS; dz++) {
                    BlockPos candidate = origin.offset(dx, dy, dz);
                    double distSq = origin.distSqr(candidate);
                    if (distSq >= bestDistSq || !SafeSpotFinder.isSafe(level, candidate)) continue;
                    AABB body = mob.getType().getDimensions().makeBoundingBox(Vec3.atBottomCenterOf(candidate));
                    if (body.intersects(keepClear)) continue;
                    best = candidate;
                    bestDistSq = distSq;
                }
            }
        }
        return best;
    }

    @SubscribeEvent
    public static void onLeaveLevel(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Entity.RemovalReason reason = event.getEntity().getRemovalReason();
        if (reason != null && reason.shouldDestroy()) {
            BOARD_TICK.remove(event.getEntity().getUUID());
            DISEMBARKED.remove(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        BOARD_TICK.clear();
        DISEMBARKED.clear();
    }
}
