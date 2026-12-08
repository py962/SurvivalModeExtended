package com.terrainlab.mixin;

import com.terrainlab.entity.SwimClimbOut;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lets horse-type mounts, which swim low (HorseSwimDepthMixin), climb out onto low banks. */
@Mixin(LivingEntity.class)
public abstract class LivingEntitySwimClimbOutMixin {

    @Inject(method = "travelInWater", at = @At("TAIL"))
    private void terrainlab$climbOut(Vec3 input, double baseGravity, boolean isFalling, double oldY, CallbackInfo ci) {
        if ((Object) this instanceof AbstractHorse horse) {
            SwimClimbOut.assist(horse);
        }
    }
}
