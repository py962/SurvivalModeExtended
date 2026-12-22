package com.terrainlab.client.event;

import com.terrainlab.TerrainLab;
import com.terrainlab.mixin.AbstractSoundInstanceAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;

/** Happy ghast sounds keep full volume up close and fade to a quarter with distance. */
@EventBusSubscriber(modid = TerrainLab.MODID, value = Dist.CLIENT)
public final class HappyGhastSoundHandler {

    private static final String PREFIX = "entity.happy_ghast.";
    private static final double NEAR = 6.0D;
    private static final double FAR = 14.0D;
    private static final float FAR_SCALE = 0.25F;

    private HappyGhastSoundHandler() {
    }

    @SubscribeEvent
    static void onPlaySound(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null
                || !(sound instanceof AbstractSoundInstance instance)
                || !sound.getIdentifier().getPath().startsWith(PREFIX)) {
            return;
        }
        double distance = Math.sqrt(player.distanceToSqr(sound.getX(), sound.getY(), sound.getZ()));
        float scale = Mth.lerp((float) Mth.clamp((distance - NEAR) / (FAR - NEAR), 0.0D, 1.0D), 1.0F, FAR_SCALE);
        AbstractSoundInstanceAccessor accessor = (AbstractSoundInstanceAccessor) instance;
        accessor.terrainlab$setVolume(accessor.terrainlab$getVolume() * scale);
    }
}
