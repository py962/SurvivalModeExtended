package com.terrainlab.event;

import com.terrainlab.TerrainLab;
import net.minecraft.world.damagesource.DamageTypes;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/** Riders take no suffocation damage when their mount carries them into blocks. */
@EventBusSubscriber(modid = TerrainLab.MODID)
public final class MountedSuffocationHandler {

    private MountedSuffocationHandler() {
    }

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity().isPassenger() && event.getSource().is(DamageTypes.IN_WALL)) {
            event.setCanceled(true);
        }
    }
}
