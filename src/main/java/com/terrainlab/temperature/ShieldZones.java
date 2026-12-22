package com.terrainlab.temperature;

import net.minecraft.core.BlockPos;

import java.util.List;

/** Client copy of the active Shield conduit ranges around the player, kept current by ShieldZoneSyncPacket. */
public final class ShieldZones {

    public record Zone(BlockPos pos, int radius) {
    }

    private static volatile List<Zone> zones = List.of();

    private ShieldZones() {
    }

    public static void set(List<Zone> value) {
        zones = List.copyOf(value);
    }

    public static void clear() {
        zones = List.of();
    }

    public static boolean covers(BlockPos pos) {
        for (Zone zone : zones) {
            if (zone.pos().distSqr(pos) <= (double) zone.radius() * zone.radius()) {
                return true;
            }
        }
        return false;
    }
}
