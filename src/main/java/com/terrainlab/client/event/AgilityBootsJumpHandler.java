package com.terrainlab.client.event;

import com.terrainlab.TerrainLab;
import com.terrainlab.registry.ModEnchantments;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Agility boots: tapping jump again shortly after takeoff relaunches the player so the whole jump
 * peaks at the Agility height. Only vertical speed changes, so forward momentum carries on.
 */
@EventBusSubscriber(modid = TerrainLab.MODID, value = Dist.CLIENT)
public class AgilityBootsJumpHandler {

    private static final int WINDOW_TICKS = 7;
    private static final double GRAVITY = 0.08;
    private static final double DRAG = 0.98;

    private static boolean wasDown;
    private static boolean takeoffPress;
    private static boolean used;
    private static int sincePress = WINDOW_TICKS + 1;
    private static double takeoffY;

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            wasDown = false;
            takeoffPress = false;
            used = false;
            return;
        }

        boolean down = mc.gui.screen() == null && mc.options.keyJump.isDown();
        boolean pressed = down && !wasDown;
        wasDown = down;

        if (player.onGround()) {
            used = false;
        }
        if (sincePress <= WINDOW_TICKS) {
            sincePress++;
        }
        if (!pressed) return;

        if (player.onGround()) {
            takeoffPress = true;
            sincePress = 0;
            takeoffY = player.getY();
            return;
        }

        boolean armed = takeoffPress && !used && sincePress <= WINDOW_TICKS;
        takeoffPress = false;
        if (!armed || !canRelaunch(player)) return;

        int level = agilityLevel(player);
        if (level <= 0) return;

        double base = player.getAttributeBaseValue(Attributes.JUMP_STRENGTH);
        double peak = apexHeight(base * (1.0 + ModEnchantments.agilityJumpBonus(level)));
        double remaining = peak - (player.getY() - takeoffY);
        if (remaining <= 0.0) return;

        double speed = launchSpeed(remaining);
        Vec3 motion = player.getDeltaMovement();
        if (speed > motion.y) {
            player.setDeltaMovement(motion.x, speed, motion.z);
            used = true;
        }
    }

    private static boolean canRelaunch(LocalPlayer player) {
        return !player.isInWater() && !player.isInLava() && !player.isFallFlying()
                && !player.getAbilities().flying && !player.isPassenger() && !player.onClimbable()
                && !player.isSpectator() && !player.isSleeping();
    }

    private static int agilityLevel(LocalPlayer player) {
        Holder<Enchantment> agility = ModEnchantments.holder(player.registryAccess(), ModEnchantments.AGILITY);
        return EnchantmentHelper.getItemEnchantmentLevel(agility, player.getItemBySlot(EquipmentSlot.FEET));
    }

    /** Peak height of a jump launched at the given vertical speed. */
    private static double apexHeight(double speed) {
        double height = 0.0;
        while (speed > 0.0) {
            height += speed;
            speed = (speed - GRAVITY) * DRAG;
        }
        return height;
    }

    /** Launch speed whose peak is the given height. */
    private static double launchSpeed(double height) {
        double lo = 0.0;
        double hi = 2.0;
        for (int i = 0; i < 24; i++) {
            double mid = (lo + hi) / 2.0;
            if (apexHeight(mid) < height) lo = mid; else hi = mid;
        }
        return hi;
    }
}
