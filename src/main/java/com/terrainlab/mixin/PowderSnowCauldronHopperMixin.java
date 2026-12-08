package com.terrainlab.mixin;

import com.terrainlab.block.PowderSnowCauldronInput;
import net.minecraft.core.BlockPos;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.WorldlyContainerHolder;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

/** Lets hoppers put stone into a powder snow cauldron; other layered cauldrons still expose nothing. */
@Mixin(LayeredCauldronBlock.class)
public abstract class PowderSnowCauldronHopperMixin implements WorldlyContainerHolder {

    @Override
    public WorldlyContainer getContainer(BlockState state, LevelAccessor level, BlockPos pos) {
        return state.is(Blocks.POWDER_SNOW_CAULDRON) ? new PowderSnowCauldronInput(level, pos) : null;
    }
}
