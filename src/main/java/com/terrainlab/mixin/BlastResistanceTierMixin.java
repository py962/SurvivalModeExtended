package com.terrainlab.mixin;

import com.terrainlab.block.BlastResistanceTiers;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Applies the stone blast resistance tiers (see BlastResistanceTiers). */
@Mixin(Block.class)
public abstract class BlastResistanceTierMixin {

    @Inject(method = "getExplosionResistance", at = @At("HEAD"), cancellable = true, require = 1)
    private void terrainlab$tieredResistance(CallbackInfoReturnable<Float> cir) {
        float resistance = BlastResistanceTiers.resistance((Block) (Object) this);
        if (resistance >= 0.0F) {
            cir.setReturnValue(resistance);
        }
    }
}
