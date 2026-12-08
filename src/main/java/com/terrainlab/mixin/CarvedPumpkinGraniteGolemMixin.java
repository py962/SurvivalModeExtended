package com.terrainlab.mixin;

import com.terrainlab.event.ModGraniteGolemHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The granite golem forms the same way as vanilla golems: however the head arrives, including shears and dispensers. */
@Mixin(CarvedPumpkinBlock.class)
public abstract class CarvedPumpkinGraniteGolemMixin {

    @Inject(method = "trySpawnGolem", at = @At("HEAD"), cancellable = true)
    private void terrainlab$spawnGraniteGolem(Level level, BlockPos pos, CallbackInfo ci) {
        if (level instanceof ServerLevel serverLevel && ModGraniteGolemHandler.trySpawn(serverLevel, pos)) {
            ci.cancel();
        }
    }

    // Dispensers only place a head where a golem would form.
    @Inject(method = "canSpawnGolem", at = @At("RETURN"), cancellable = true)
    private void terrainlab$canSpawnGraniteGolem(LevelReader level, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && ModGraniteGolemHandler.isGraniteGolemPattern(level, pos)) {
            cir.setReturnValue(true);
        }
    }
}
