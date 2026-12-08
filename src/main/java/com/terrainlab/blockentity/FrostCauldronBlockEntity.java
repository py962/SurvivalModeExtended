package com.terrainlab.blockentity;

import com.terrainlab.block.FrostCauldronBlock;
import com.terrainlab.block.FrostCracking;
import com.terrainlab.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Stone cracking in a frost cauldron: slot 0 holds up to a stack of one stone type, which after
 * {@link FrostCracking#CRACK_TICKS} becomes its cracked version in slot 1. Hoppers feed slot 0 from
 * above or the sides and empty slot 1 from below. Once both slots are empty the block goes back to a
 * powder snow cauldron.
 */
public class FrostCauldronBlockEntity extends BlockEntity implements WorldlyContainer {

    private static final int INPUT = 0;
    private static final int OUTPUT = 1;
    private static final int[] INPUT_SLOTS = {INPUT};
    private static final int[] OUTPUT_SLOTS = {OUTPUT};

    private final NonNullList<ItemStack> items = NonNullList.withSize(2, ItemStack.EMPTY);
    private int progress;

    public FrostCauldronBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.FROST_CAULDRON_BE.get(), pos, state);
    }

    /** Adds as much of the stack as fits (same stone type, nothing cracked waiting); returns how many went in. */
    public int insert(ItemStack stack) {
        if (!canAccept(stack)) {
            return 0;
        }
        ItemStack input = items.get(INPUT);
        int room = stack.getMaxStackSize() - input.getCount();
        int moved = Math.min(room, stack.getCount());
        if (moved <= 0) {
            return 0;
        }
        if (input.isEmpty()) {
            items.set(INPUT, stack.copyWithCount(moved));
        } else {
            input.grow(moved);
        }
        progress = 0;
        setChanged();
        return moved;
    }

    /** Hands back the cracked stone, or the uncracked stone if it isn't ready yet. */
    public ItemStack takeOut() {
        int slot = items.get(OUTPUT).isEmpty() ? INPUT : OUTPUT;
        ItemStack taken = items.get(slot);
        items.set(slot, ItemStack.EMPTY);
        progress = 0;
        setChanged();
        return taken;
    }

    private boolean canAccept(ItemStack stack) {
        ItemStack input = items.get(INPUT);
        return FrostCracking.canCrack(stack)
                && items.get(OUTPUT).isEmpty()
                && (input.isEmpty() || ItemStack.isSameItemSameComponents(input, stack));
    }

    public void serverTick(ServerLevel level, BlockPos pos, BlockState state) {
        ItemStack input = items.get(INPUT);
        if (input.isEmpty()) {
            if (items.get(OUTPUT).isEmpty()) {
                FrostCauldronBlock.revert(level, pos, state);
            }
            return;
        }
        if (++progress < FrostCracking.CRACK_TICKS) {
            return;
        }
        items.set(OUTPUT, FrostCracking.crack(input));
        items.set(INPUT, ItemStack.EMPTY);
        progress = 0;
        setChanged();
        level.playSound(null, pos, SoundEvents.STONE_BREAK, SoundSource.BLOCKS, 1.0F, 0.8F);
        level.sendParticles(ParticleTypes.SNOWFLAKE, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5,
                12, 0.25, 0.1, 0.25, 0.02);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        items.clear();
        ContainerHelper.loadAllItems(input, items);
        progress = input.getIntOr("Progress", 0);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        ContainerHelper.saveAllItems(output, items);
        output.putInt("Progress", progress);
    }

    // Container, for hoppers.

    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.DOWN ? OUTPUT_SLOTS : INPUT_SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
        return slot == INPUT && side != Direction.DOWN && canPlaceItem(slot, stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        return slot == OUTPUT && side == Direction.DOWN;
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return slot == INPUT && canAccept(stack);
    }

    @Override
    public int getContainerSize() {
        return items.size();
    }

    @Override
    public boolean isEmpty() {
        return items.stream().allMatch(ItemStack::isEmpty);
    }

    @Override
    public ItemStack getItem(int slot) {
        return items.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack removed = ContainerHelper.removeItem(items, slot, amount);
        if (!removed.isEmpty()) {
            setChanged();
        }
        return removed;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (slot == INPUT && stack.getCount() > items.get(INPUT).getCount()) {
            progress = 0; // more stone restarts the crack
        }
        items.set(slot, stack);
        setChanged();
    }

    @Override
    public boolean stillValid(Player player) {
        return Container.stillValidBlockEntity(this, player);
    }

    @Override
    public void clearContent() {
        items.clear();
        setChanged();
    }
}
