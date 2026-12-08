package com.terrainlab.pet;

import com.terrainlab.TerrainLab;
import com.terrainlab.entity.TrapperRaiderEntity;
import com.terrainlab.registry.ModAttachments;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.AnimalTameEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.UUID;

/**
 * Wolves of the Trappers Lodge belong to its trapper: they follow him, defend him and join his fights,
 * players included. They can never be tamed. When their trapper dies they go after the killer, then
 * live as wild wolves.
 */
@EventBusSubscriber(modid = TerrainLab.MODID)
public final class TrapperWolves {

    /** The owner saved with the wolves in trappers_lodge.nbt; marks a wolf placed by the lodge. */
    private static final UUID LODGE_TEMPLATE_OWNER = UUID.fromString("09fcebad-1e05-4181-a33b-ea9919efbde8");
    private static final double LINK_RANGE = 16.0;
    private static final double PACK_RANGE = 48.0;

    private TrapperWolves() {
    }

    public static boolean isTrapperWolf(Object entity) {
        return entity instanceof Wolf wolf
                && (wolf.getData(ModAttachments.TRAPPER_WOLF.get()) || isFromTemplate(wolf));
    }

    private static boolean isFromTemplate(Wolf wolf) {
        EntityReference<LivingEntity> owner = wolf.getOwnerReference();
        return owner != null && LODGE_TEMPLATE_OWNER.equals(owner.getUUID());
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Wolf wolf)) {
            return;
        }
        if (isFromTemplate(wolf)) {
            wolf.setData(ModAttachments.TRAPPER_WOLF.get(), true);
            // The trapper is placed by the same structure piece and may join after the wolves.
            MinecraftServer server = level.getServer();
            server.schedule(new TickTask(server.getTickCount(), () -> linkToTrapper(level, wolf)));
        } else if (wolf.getOwner() instanceof TrapperRaiderEntity) {
            // A pup bred from the trapper's wolves.
            wolf.setData(ModAttachments.TRAPPER_WOLF.get(), true);
        }
    }

    private static void linkToTrapper(ServerLevel level, Wolf wolf) {
        if (wolf.isRemoved() || !isFromTemplate(wolf)) {
            return;
        }
        TrapperRaiderEntity trapper = level.getEntitiesOfClass(TrapperRaiderEntity.class,
                        wolf.getBoundingBox().inflate(LINK_RANGE), LivingEntity::isAlive).stream()
                .min(Comparator.comparingDouble(wolf::distanceToSqr))
                .orElse(null);
        if (trapper != null) {
            wolf.setOwner(trapper);
        } else {
            // The lodge's trapper is already dead.
            goWild(wolf, null);
        }
    }

    @SubscribeEvent
    public static void onTame(AnimalTameEvent event) {
        if (isTrapperWolf(event.getAnimal())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onTrapperDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof TrapperRaiderEntity trapper)
                || !(trapper.level() instanceof ServerLevel level)) {
            return;
        }
        Entity source = event.getSource().getEntity();
        LivingEntity killer = source instanceof LivingEntity living && living != trapper ? living : null;
        for (Wolf wolf : level.getEntitiesOfClass(Wolf.class, trapper.getBoundingBox().inflate(PACK_RANGE),
                wolf -> wolf.isAlive() && wolf.isOwnedBy(trapper))) {
            goWild(wolf, killer);
        }
    }

    private static void goWild(Wolf wolf, @Nullable LivingEntity killer) {
        wolf.setOrderedToSit(false);
        wolf.setTame(false, true);
        wolf.setOwnerReference(null);
        if (killer != null && !(killer instanceof Player player && (player.isCreative() || player.isSpectator()))) {
            wolf.setLastHurtByMob(killer);
            wolf.setTarget(killer);
        }
    }
}
