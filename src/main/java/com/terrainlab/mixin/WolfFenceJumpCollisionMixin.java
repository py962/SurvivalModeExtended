package com.terrainlab.mixin;

import com.terrainlab.pet.WolfFenceJumping;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Fences, walls and fence gates are a block tall for tamed wolves (see WolfFenceJumping). Panes and bars are unaffected. */
@Mixin({CrossCollisionBlock.class, WallBlock.class, FenceGateBlock.class})
public abstract class WolfFenceJumpCollisionMixin {

    @Inject(method = "getCollisionShape", at = @At("RETURN"), cancellable = true, require = 1)
    private void terrainlab$wolvesJumpOver(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context,
                                           CallbackInfoReturnable<VoxelShape> cir) {
        if (context instanceof EntityCollisionContext entityContext
                && WolfFenceJumping.applies(entityContext.getEntity())
                && WolfFenceJumping.isBarrier(state)) {
            cir.setReturnValue(WolfFenceJumping.clip(cir.getReturnValue()));
        }
    }
}
