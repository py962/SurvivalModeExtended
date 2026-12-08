package com.terrainlab.event;

import com.terrainlab.TerrainLab;
import com.terrainlab.block.FrostCauldronBlock;
import com.terrainlab.block.FrostCracking;
import com.terrainlab.registry.ModBlocks;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Right-clicking a powder snow cauldron (or a frost cauldron with room) with crackable stone puts the
 * whole held stack in, up to a full stack. Handled on both sides so the client never places the
 * stone as a block instead.
 */
@EventBusSubscriber(modid = TerrainLab.MODID)
public final class FrostCauldronInteractions {

    private FrostCauldronInteractions() {
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        ItemStack held = event.getItemStack();
        if (!FrostCracking.canCrack(held)) {
            return;
        }
        BlockState state = event.getLevel().getBlockState(event.getPos());
        if (!state.is(Blocks.POWDER_SNOW_CAULDRON) && !state.is(ModBlocks.FROST_CAULDRON.get())) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!event.getLevel().isClientSide()) {
            int moved = FrostCauldronBlock.insert(event.getLevel(), event.getPos(), held);
            if (!event.getEntity().getAbilities().instabuild) {
                held.shrink(moved);
            }
        }
    }
}
