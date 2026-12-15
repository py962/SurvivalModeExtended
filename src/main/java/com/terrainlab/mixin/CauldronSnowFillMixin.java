package com.terrainlab.mixin;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.CauldronBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Rain and snow fill a cauldron on every precipitation tick that reaches it (vanilla: 1 in 20 and 1 in 10). */
@Mixin(CauldronBlock.class)
public abstract class CauldronSnowFillMixin {

    @Inject(method = "shouldHandlePrecipitation", at = @At("HEAD"), cancellable = true, require = 1)
    private static void terrainlab$alwaysCatchPrecipitation(Level level, Biome.Precipitation precipitation,
                                                            CallbackInfoReturnable<Boolean> cir) {
        if (precipitation != Biome.Precipitation.NONE) {
            cir.setReturnValue(true);
        }
    }
}
