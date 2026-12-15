package com.terrainlab.map;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

/** Map surface for dimensions with a ceiling: the highest floor below the roof. */
public final class NetherMapFloor {

    private NetherMapFloor() {
    }

    /** Like a WORLD_SURFACE height: one above the top block of the highest floor under the roof. */
    public static int surfaceHeight(Level level, LevelChunk chunk, int x, int z) {
        int minY = level.getMinY();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, minY + level.dimensionType().logicalHeight() - 1, z);
        while (pos.getY() > minY && !chunk.getBlockState(pos).isAir()) {
            pos.move(0, -1, 0);
        }
        while (pos.getY() > minY && chunk.getBlockState(pos).isAir()) {
            pos.move(0, -1, 0);
        }
        return pos.getY() + 1;
    }
}
