package com.terrainlab.event;

import com.terrainlab.TerrainLab;
import com.terrainlab.registry.ModBlocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.event.BlockEntityTypeAddBlocksEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.Map;
import java.util.function.Supplier;

/**
 * Common hookups for the Pine, Azalea, Poplar and Enderwood wood sets (blocks in ModBlocks):
 * signs (and the poplar shelf) join vanilla's block entity types, axes strip logs and wood,
 * the pine and poplar saplings can be potted, and the pine, azalea and poplar blocks burn like
 * vanilla wood (enderwood, like the nether woods, does not).
 */
@EventBusSubscriber(modid = TerrainLab.MODID)
public final class WoodSetEvents {

    private WoodSetEvents() {
    }

    // Mod bus.
    @SubscribeEvent
    public static void onBlockEntityValidBlocks(BlockEntityTypeAddBlocksEvent event) {
        event.modify(BlockEntityType.SIGN,
                ModBlocks.PINE_SIGN.get(), ModBlocks.PINE_WALL_SIGN.get(),
                ModBlocks.AZALEA_SIGN.get(), ModBlocks.AZALEA_WALL_SIGN.get(),
                ModBlocks.ENDERWOOD_SIGN.get(), ModBlocks.ENDERWOOD_WALL_SIGN.get(),
                ModBlocks.POPLAR_SIGN.get(), ModBlocks.POPLAR_WALL_SIGN.get());
        event.modify(BlockEntityType.HANGING_SIGN,
                ModBlocks.PINE_HANGING_SIGN.get(), ModBlocks.PINE_WALL_HANGING_SIGN.get(),
                ModBlocks.AZALEA_HANGING_SIGN.get(), ModBlocks.AZALEA_WALL_HANGING_SIGN.get(),
                ModBlocks.ENDERWOOD_HANGING_SIGN.get(), ModBlocks.ENDERWOOD_WALL_HANGING_SIGN.get(),
                ModBlocks.POPLAR_HANGING_SIGN.get(), ModBlocks.POPLAR_WALL_HANGING_SIGN.get());
        event.modify(BlockEntityType.SHELF, ModBlocks.POPLAR_SHELF.get());
    }

    // Mod bus.
    @SubscribeEvent
    public static void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            ((FlowerPotBlock) Blocks.FLOWER_POT).addPlant(ModBlocks.PINE_SAPLING.getId(), ModBlocks.POTTED_PINE_SAPLING);
            ((FlowerPotBlock) Blocks.FLOWER_POT).addPlant(ModBlocks.POPLAR_SAPLING.getId(), ModBlocks.POTTED_POPLAR_SAPLING);

            // Encouragement / flammability values from vanilla FireBlock.bootStrap.
            FireBlock fire = (FireBlock) Blocks.FIRE;
            flammable(fire, 5, 20,
                    ModBlocks.PINE_PLANKS, ModBlocks.PINE_SLAB, ModBlocks.PINE_STAIRS,
                    ModBlocks.PINE_FENCE, ModBlocks.PINE_FENCE_GATE,
                    ModBlocks.AZALEA_PLANKS, ModBlocks.AZALEA_SLAB, ModBlocks.AZALEA_STAIRS,
                    ModBlocks.AZALEA_FENCE, ModBlocks.AZALEA_FENCE_GATE,
                    ModBlocks.POPLAR_PLANKS, ModBlocks.POPLAR_SLAB, ModBlocks.POPLAR_STAIRS,
                    ModBlocks.POPLAR_FENCE, ModBlocks.POPLAR_FENCE_GATE);
            flammable(fire, 5, 5,
                    ModBlocks.PINE_LOG, ModBlocks.PINE_WOOD, ModBlocks.STRIPPED_PINE_LOG, ModBlocks.STRIPPED_PINE_WOOD,
                    ModBlocks.AZALEA_LOG, ModBlocks.AZALEA_WOOD, ModBlocks.STRIPPED_AZALEA_LOG, ModBlocks.STRIPPED_AZALEA_WOOD,
                    ModBlocks.POPLAR_LOG, ModBlocks.POPLAR_WOOD, ModBlocks.STRIPPED_POPLAR_LOG, ModBlocks.STRIPPED_POPLAR_WOOD);
            flammable(fire, 30, 60, ModBlocks.PINE_LEAVES,
                    ModBlocks.RED_POPLAR_LEAVES, ModBlocks.ORANGE_POPLAR_LEAVES, ModBlocks.YELLOW_POPLAR_LEAVES);
            // Shelves: vanilla's 30 / 20.
            flammable(fire, 30, 20, ModBlocks.POPLAR_SHELF);
        });
    }

    // FireBlock.setFlammable is private here and there is no other registration hook, so it is
    // called reflectively.
    private static java.lang.reflect.Method setFlammable;

    @SafeVarargs
    private static void flammable(FireBlock fire, int encouragement, int flammability,
                                  Supplier<? extends Block>... blocks) {
        try {
            if (setFlammable == null) {
                setFlammable = FireBlock.class.getDeclaredMethod("setFlammable", Block.class, int.class, int.class);
                setFlammable.setAccessible(true);
            }
            for (Supplier<? extends Block> block : blocks) {
                setFlammable.invoke(fire, block.get(), encouragement, flammability);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            TerrainLab.LOGGER.error("Could not register wood-set flammability", e);
        }
    }

    // Game bus: axe stripping (NeoForge replacement for AxeItem.STRIPPABLES).
    @SubscribeEvent
    public static void onToolModification(BlockEvent.BlockToolModificationEvent event) {
        if (event.getItemAbility() != ItemAbilities.AXE_STRIP) {
            return;
        }
        BlockState state = event.getState();
        Block stripped = strippedFor(state.getBlock());
        if (stripped != null) {
            event.setFinalState(stripped.defaultBlockState()
                    .setValue(RotatedPillarBlock.AXIS, state.getValue(RotatedPillarBlock.AXIS)));
        }
    }

    private static Map<Block, Block> strippables;

    private static Block strippedFor(Block block) {
        if (strippables == null) {
            strippables = Map.of(
                    ModBlocks.PINE_LOG.get(), ModBlocks.STRIPPED_PINE_LOG.get(),
                    ModBlocks.PINE_WOOD.get(), ModBlocks.STRIPPED_PINE_WOOD.get(),
                    ModBlocks.AZALEA_LOG.get(), ModBlocks.STRIPPED_AZALEA_LOG.get(),
                    ModBlocks.AZALEA_WOOD.get(), ModBlocks.STRIPPED_AZALEA_WOOD.get(),
                    ModBlocks.POPLAR_LOG.get(), ModBlocks.STRIPPED_POPLAR_LOG.get(),
                    ModBlocks.POPLAR_WOOD.get(), ModBlocks.STRIPPED_POPLAR_WOOD.get());
        }
        return strippables.get(block);
    }
}
