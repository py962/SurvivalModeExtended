package com.terrainlab.pet;

import com.terrainlab.TerrainLab;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tamed wolves (not the Trappers Lodge ones) jump fences, walls and closed fence gates: for them these
 * are a block tall instead of 1.5, so a normal jump clears one and routes can cross it. Barriers stacked
 * two high stay too tall. See WolfFenceJumpCollisionMixin and WolfFenceJumpPathMixin.
 */
@EventBusSubscriber(modid = TerrainLab.MODID)
public final class WolfFenceJumping {

    private static final double HEIGHT = 1.0;

    /** Collision shapes cut down to {@link #HEIGHT}; block shapes are shared, so this stays small. */
    private static final Map<VoxelShape, VoxelShape> CLIPPED = new ConcurrentHashMap<>();

    private WolfFenceJumping() {
    }

    public static boolean applies(Entity entity) {
        return entity instanceof Wolf wolf && wolf.isTame() && !TrapperWolves.isTrapperWolf(wolf);
    }

    public static boolean isBarrier(BlockState state) {
        return state.is(BlockTags.FENCES) || state.is(BlockTags.WALLS) || state.getBlock() instanceof FenceGateBlock;
    }

    public static VoxelShape clip(VoxelShape shape) {
        if (shape.isEmpty() || shape.max(Direction.Axis.Y) <= HEIGHT) return shape;
        return CLIPPED.computeIfAbsent(shape, s -> {
            VoxelShape out = Shapes.empty();
            for (AABB box : s.toAabbs()) {
                if (box.minY < HEIGHT) {
                    out = Shapes.or(out, Shapes.box(box.minX, box.minY, box.minZ, box.maxX, Math.min(box.maxY, HEIGHT), box.maxZ));
                }
            }
            return out.optimize();
        });
    }

    /** Floor height on top of a barrier at {@code below} for a wolf this applies to, or NaN if it isn't one. */
    public static double floorOnBarrier(BlockGetter level, BlockPos below) {
        BlockState state = level.getBlockState(below);
        if (!isBarrier(state)) return Double.NaN;
        VoxelShape shape = state.getCollisionShape(level, below);
        if (shape.isEmpty()) return Double.NaN; // an open gate
        return below.getY() + Math.min(shape.max(Direction.Axis.Y), HEIGHT);
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        // Harmless for wild wolves: without the lower barrier height the jump is still out of reach.
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof Wolf wolf
                && wolf.getNavigation() instanceof GroundPathNavigation navigation) {
            navigation.setCanWalkOverFences(true);
        }
    }
}
