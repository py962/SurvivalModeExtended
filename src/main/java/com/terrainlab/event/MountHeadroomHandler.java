package com.terrainlab.event;

import com.terrainlab.TerrainLab;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** A player can't climb onto a mount or vehicle when their body wouldn't fit in the seat without entering blocks. */
@EventBusSubscriber(modid = TerrainLab.MODID)
public final class MountHeadroomHandler {

    private MountHeadroomHandler() {
    }

    private record Click(int targetId, long gameTime) {
    }

    // Per side, so an integrated server and its client don't share entries.
    private static final Map<UUID, Click> SERVER_CLICKS = new HashMap<>();
    private static final Map<UUID, Click> CLIENT_CLICKS = new HashMap<>();

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        Player player = event.getEntity();
        clicks(player).put(player.getUUID(), new Click(event.getTarget().getId(), player.level().getGameTime()));
    }

    private static Map<UUID, Click> clicks(Player player) {
        return player.level().isClientSide() ? CLIENT_CLICKS : SERVER_CLICKS;
    }

    private static boolean justClicked(Player player, Entity vehicle) {
        Click click = clicks(player).remove(player.getUUID());
        return click != null && click.targetId() == vehicle.getId()
                && click.gameTime() == player.level().getGameTime();
    }

    @SubscribeEvent
    public static void onMount(EntityMountEvent event) {
        if (!event.isMounting()) {
            return;
        }
        Entity rider = event.getEntityMounting();
        Entity vehicle = event.getEntityBeingMounted();
        if (rider == null || vehicle == null || rider.noPhysics) {
            return;
        }
        // Only a player's own right-click mount is refused. Mounts made by code (re-seating after
        // sleep or under a Happy Ghast) always go ahead, since refusing them could drop the rider.
        if (!(rider instanceof Player player) || !justClicked(player, vehicle)) {
            return;
        }
        Vec3 seatPoint = vehicle.getPassengerRidingPosition(rider);
        Vec3 seat = seatPoint.subtract(rider.getVehicleAttachmentPoint(vehicle));
        AABB body = rider.getDimensions(rider.getPose()).makeBoundingBox(seat).deflate(1.0E-3);
        // Seated legs sink below the seat (into the floor on cushions and boats); only check above it.
        body = body.setMinY(Math.max(body.minY, seatPoint.y + 1.0E-3));
        if (!vehicle.level().noBlockCollision(rider, body)) {
            event.setCanceled(true);
            if (player instanceof ServerPlayer serverPlayer) {
                serverPlayer.displayClientMessage(Component.literal("There isn't room to ride here."), true);
            }
        }
    }
}
