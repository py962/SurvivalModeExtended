package com.terrainlab.mixin;

import com.terrainlab.pet.WolfFenceJumping;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Pathfinding counts the top of a fence, wall or closed gate as a block high for tamed wolves, matching
 * their collision, so their routes can jump over one (see WolfFenceJumping).
 */
@Mixin(WalkNodeEvaluator.class)
public abstract class WolfFenceJumpPathMixin extends NodeEvaluator {

    @Inject(method = "getFloorLevel(Lnet/minecraft/core/BlockPos;)D", at = @At("HEAD"), cancellable = true, require = 1)
    private void terrainlab$wolfBarrierFloor(BlockPos pos, CallbackInfoReturnable<Double> cir) {
        if (this.mob == null || !WolfFenceJumping.applies(this.mob)) return;
        double floor = WolfFenceJumping.floorOnBarrier(this.currentContext.level(), pos.below());
        if (!Double.isNaN(floor)) {
            cir.setReturnValue(floor);
        }
    }
}
