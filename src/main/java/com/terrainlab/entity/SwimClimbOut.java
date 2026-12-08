package com.terrainlab.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Lifts a low-swimming mob that is pushing against a bank it could step onto. Horse-type mounts swim
 * too deep for vanilla's jump out of the water (see HorseSwimDepthMixin).
 */
public final class SwimClimbOut {

    // Upward speed while pushing against a low bank from the water.
    private static final double RISE = 0.2D;

    private SwimClimbOut() {
    }

    public static void assist(LivingEntity entity) {
        if (entity.isInWater() && entity.horizontalCollision && canClimbOutAhead(entity)) {
            Vec3 delta = entity.getDeltaMovement();
            if (delta.y < RISE) {
                entity.setDeltaMovement(delta.x, RISE, delta.z);
            }
        }
    }

    /** True when the ground ahead tops out less than a block above the water surface here. */
    private static boolean canClimbOutAhead(LivingEntity entity) {
        BlockPos feet = entity.blockPosition();
        BlockPos.MutableBlockPos cursor = feet.mutable();
        int topWater = Integer.MIN_VALUE;
        for (int y = feet.getY(); y <= feet.getY() + Mth.ceil(entity.getBbHeight()); y++) {
            cursor.setY(y);
            if (entity.level().getFluidState(cursor).is(FluidTags.WATER)) {
                topWater = y;
            }
        }
        if (topWater == Integer.MIN_VALUE) {
            return false;
        }
        float yawRad = entity.getYRot() * (float) (Math.PI / 180.0);
        double reach = entity.getBbWidth() / 2.0 + 0.6;
        BlockPos ahead = BlockPos.containing(
                entity.getX() - Mth.sin(yawRad) * reach,
                topWater + 1,
                entity.getZ() + Mth.cos(yawRad) * reach);
        return entity.level().getBlockState(ahead).getCollisionShape(entity.level(), ahead).isEmpty();
    }
}
