package com.terrainlab.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;

/**
 * What a hopper sees in a powder snow cauldron: a one-slot input that hands crackable stone to
 * {@link FrostCauldronBlock#insert}, which turns the cauldron into a frost cauldron.
 */
public class PowderSnowCauldronInput extends SimpleContainer implements WorldlyContainer {

    private static final int[] SLOTS = {0};
    private static final int[] NONE = {};

    private final LevelAccessor level;
    private final BlockPos pos;

    public PowderSnowCauldronInput(LevelAccessor level, BlockPos pos) {
        super(1);
        this.level = level;
        this.pos = pos;
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.DOWN ? NONE : SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
        return side != Direction.DOWN && getItem(0).isEmpty() && FrostCracking.canCrack(stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        return false;
    }

    @Override
    public void setChanged() {
        ItemStack stack = getItem(0);
        if (!stack.isEmpty()) {
            FrostCauldronBlock.insert(level, pos, stack);
            removeAllItems();
        }
    }
}
