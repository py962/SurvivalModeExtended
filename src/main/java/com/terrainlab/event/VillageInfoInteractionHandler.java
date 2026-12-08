package com.terrainlab.event;

import com.terrainlab.menu.VillageInfoMenu;
import com.terrainlab.menu.VillageInfoMenuProvider;
import com.terrainlab.village.VillageInfoSnapshot;
import com.terrainlab.village.VillageMembershipService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.Optional;

/**
 * Right-clicking a lectern within a village's bell range opens the read-only village-info book for
 * that village, from a {@link VillageInfoSnapshot} taken at click time. Lecterns keep their book
 * uses: holding a book places it as usual, and a lectern with a book opens it unless the player is
 * sneaking. Outside every village, lecterns behave as vanilla.
 */
public final class VillageInfoInteractionHandler {

    private VillageInfoInteractionHandler() {
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND
                || !(event.getLevel() instanceof ServerLevel serverLevel)
                || !(event.getEntity() instanceof ServerPlayer serverPlayer)) {
            return;
        }
        BlockPos pos = event.getPos();
        BlockState state = serverLevel.getBlockState(pos);
        if (!state.is(Blocks.LECTERN)) {
            return;
        }

        boolean hasBook = state.getValue(LecternBlock.HAS_BOOK);
        if (!hasBook && event.getItemStack().is(ItemTags.LECTERN_BOOKS)) {
            return;
        }
        if (hasBook && !serverPlayer.isShiftKeyDown()) {
            return;
        }

        Optional<BlockPos> bell = VillageMembershipService.findMemberBell(serverLevel, pos);
        if (bell.isEmpty()) {
            return;
        }

        VillageInfoSnapshot.Snapshot snapshot = VillageInfoSnapshot.capture(serverLevel, bell.get());
        serverPlayer.openMenu(new VillageInfoMenuProvider(snapshot, pos),
                buf -> VillageInfoMenu.writeSnapshot(buf, snapshot));

        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }
}
