package com.terrainlab.mixin;

import com.terrainlab.client.ClientEnergyState;
import com.terrainlab.energy.PlayerEnergyConstants;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Stops the local player starting or keeping a sprint at zero energy; the server only clears the flag. */
@Mixin(LivingEntity.class)
public abstract class ZeroEnergySprintMixin {

    @ModifyVariable(method = "setSprinting", at = @At("HEAD"), argsOnly = true, require = 1)
    private boolean terrainlab$noSprintAtZeroEnergy(boolean sprinting) {
        if (sprinting && (Object) this instanceof LocalPlayer player
                && ClientEnergyState.getEnergy() <= PlayerEnergyConstants.MIN_ENERGY
                && !player.isCreative() && !player.isSpectator() && !player.isPassenger()) {
            return false;
        }
        return sprinting;
    }
}
