package com.terrainlab.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.terrainlab.map.NetherMapFloor;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Maps under a ceiling (the Nether) draw the highest floor below the roof, with normal colours and
 * shading, instead of vanilla's dirt and stone noise.
 */
@Mixin(MapItem.class)
public abstract class MapItemNetherFloorMixin {

    @ModifyExpressionValue(method = "update",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/dimension/DimensionType;hasCeiling()Z",
                    ordinal = 1),
            require = 1)
    private boolean terrainlab$noNoise(boolean hasCeiling) {
        return false;
    }

    @WrapOperation(method = "update",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/chunk/LevelChunk;getHeight(Lnet/minecraft/world/level/levelgen/Heightmap$Types;II)I"),
            require = 1)
    private int terrainlab$floorBelowRoof(LevelChunk chunk, Heightmap.Types type, int x, int z,
                                          Operation<Integer> original, @Local(argsOnly = true) Level level) {
        return level.dimensionType().hasCeiling()
                ? NetherMapFloor.surfaceHeight(level, chunk, x, z)
                : original.call(chunk, type, x, z);
    }
}
