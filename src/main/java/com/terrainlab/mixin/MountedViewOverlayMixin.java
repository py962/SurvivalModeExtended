package com.terrainlab.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** No in-block overlay while riding: a mount can carry the rider's head into blocks. */
@Mixin(LevelExtractor.class)
public abstract class MountedViewOverlayMixin {

    @ModifyExpressionValue(
            method = "getViewBlockingStateAndPos",
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/player/LocalPlayer;noPhysics:Z", opcode = Opcodes.GETFIELD),
            require = 1
    )
    private static boolean terrainlab$skipWhileRiding(boolean noPhysics) {
        var player = Minecraft.getInstance().player;
        return noPhysics || (player != null && player.isPassenger());
    }
}
