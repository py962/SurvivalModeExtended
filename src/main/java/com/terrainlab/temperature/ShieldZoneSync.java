package com.terrainlab.temperature;

import com.terrainlab.celestial.CelestialConduitRegistry;
import com.terrainlab.celestial.CelestialVariant;
import com.terrainlab.network.ShieldZoneSyncPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Sends a player the active Shield conduit ranges in their dimension, on dimension change and every 2 s. */
public final class ShieldZoneSync {

    private static final int INTERVAL_TICKS = 40;
    private static final Map<UUID, ResourceKey<Level>> LAST_DIMENSION = new ConcurrentHashMap<>();

    private ShieldZoneSync() {
    }

    public static void tick(ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        ResourceKey<Level> dimension = level.dimension();
        boolean changed = !dimension.equals(LAST_DIMENSION.put(player.getUUID(), dimension));
        if (!changed && (level.getGameTime() + player.getId()) % INTERVAL_TICKS != 0) {
            return;
        }
        List<ShieldZones.Zone> zones = CelestialConduitRegistry.get(level)
                .activeOf(CelestialVariant.SHIELD, dimension).stream()
                .map(r -> new ShieldZones.Zone(r.pos(), r.effectRadius()))
                .toList();
        PacketDistributor.sendToPlayer(player, new ShieldZoneSyncPacket(zones));
    }
}
