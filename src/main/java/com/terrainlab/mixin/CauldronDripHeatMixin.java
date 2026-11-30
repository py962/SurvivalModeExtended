package com.terrainlab.mixin;

import com.terrainlab.event.HeatSourceIndexHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Indexes a cauldron as a heat source when dripstone fills it with lava. */
@Mixin(CauldronBlock.class)
public abstract class CauldronDripHeatMixin {

    @Inject(method = "receiveStalactiteDrip", at = @At("TAIL"))
    private void terrainlab$indexLavaFill(BlockState state, Level level, BlockPos pos, Fluid fluid, CallbackInfo ci) {
        if (level instanceof ServerLevel serverLevel) {
            HeatSourceIndexHandler.indexFilledCauldron(serverLevel, pos);
        }
    }
}
