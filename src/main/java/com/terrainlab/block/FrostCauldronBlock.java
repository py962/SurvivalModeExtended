package com.terrainlab.block;

import com.mojang.serialization.MapCodec;
import com.terrainlab.blockentity.FrostCauldronBlockEntity;
import com.terrainlab.registry.ModBlockEntities;
import com.terrainlab.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.cauldron.CauldronInteraction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * A powder snow cauldron cracking stone (see {@link FrostCracking}). Looks like the powder snow
 * cauldron at the same level and turns back into one once emptied. Stone goes in by right-clicking
 * with it or from a hopper; an empty-handed right-click takes it back out. Drops a plain cauldron
 * and whatever stone it holds.
 */
public class FrostCauldronBlock extends AbstractCauldronBlock implements EntityBlock {

    public static final IntegerProperty LEVEL = LayeredCauldronBlock.LEVEL;

    public static final MapCodec<FrostCauldronBlock> CODEC = simpleCodec(FrostCauldronBlock::new);

    private static final CauldronInteraction.InteractionMap NO_INTERACTIONS =
            CauldronInteraction.newInteractionMap("terrainlab:frost");

    public FrostCauldronBlock(BlockBehaviour.Properties properties) {
        super(properties, NO_INTERACTIONS);
        this.registerDefaultState(this.stateDefinition.any().setValue(LEVEL, 1));
    }

    @Override
    protected MapCodec<FrostCauldronBlock> codec() {
        return CODEC;
    }

    /**
     * Puts stone into the powder snow cauldron or frost cauldron at pos, turning a powder snow
     * cauldron into a frost cauldron first. Returns how many items went in.
     */
    public static int insert(LevelAccessor level, BlockPos pos, ItemStack stack) {
        if (!FrostCracking.canCrack(stack)) {
            return 0;
        }
        BlockState state = level.getBlockState(pos);
        if (state.is(Blocks.POWDER_SNOW_CAULDRON)) {
            level.setBlock(pos, ModBlocks.FROST_CAULDRON.get().defaultBlockState()
                    .setValue(LEVEL, state.getValue(LayeredCauldronBlock.LEVEL)), Block.UPDATE_ALL);
        } else if (!state.is(ModBlocks.FROST_CAULDRON.get())) {
            return 0;
        }
        if (!(level.getBlockEntity(pos) instanceof FrostCauldronBlockEntity cauldron)) {
            return 0;
        }
        int moved = cauldron.insert(stack);
        if (moved > 0) {
            level.playSound(null, pos, SoundEvents.POWDER_SNOW_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
        }
        return moved;
    }

    /** Back to a powder snow cauldron at the same level. */
    public static void revert(Level level, BlockPos pos, BlockState state) {
        level.setBlockAndUpdate(pos, Blocks.POWDER_SNOW_CAULDRON.defaultBlockState()
                .setValue(LayeredCauldronBlock.LEVEL, state.getValue(LEVEL)));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (level instanceof ServerLevel serverLevel
                && serverLevel.getBlockEntity(pos) instanceof FrostCauldronBlockEntity cauldron) {
            ItemStack taken = cauldron.takeOut();
            if (!taken.isEmpty()) {
                player.getInventory().add(taken);
                if (!taken.isEmpty()) {
                    Block.popResource(level, pos.above(), taken);
                }
                level.playSound(null, pos, SoundEvents.POWDER_SNOW_BREAK, SoundSource.BLOCKS, 1.0F, 1.0F);
            }
            if (cauldron.isEmpty()) {
                revert(level, pos, state);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public boolean isFull(BlockState state) {
        return state.getValue(LEVEL) == LayeredCauldronBlock.MAX_FILL_LEVEL;
    }

    @Override
    protected double getContentHeight(BlockState state) {
        return (6.0 + state.getValue(LEVEL) * 3.0) / 16.0;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return state.getValue(LEVEL);
    }

    @Override
    protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
        return new ItemStack(Items.CAULDRON);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LEVEL);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FrostCauldronBlockEntity(pos, state);
    }

    @Nullable
    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        if (level.isClientSide() || type != ModBlockEntities.FROST_CAULDRON_BE.get()) {
            return null;
        }
        return (BlockEntityTicker<T>) (BlockEntityTicker<FrostCauldronBlockEntity>)
                (lvl, pos, st, be) -> be.serverTick((ServerLevel) lvl, pos, st);
    }
}
