package com.terrainlab.menu;

import net.minecraft.core.BlockPos;

import com.terrainlab.village.VillageInfoSnapshot;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;

/**
 * MenuProvider for the village info book opened from a lectern, wrapping an already-captured
 * {@link VillageInfoSnapshot.Snapshot}.
 */
public final class VillageInfoMenuProvider implements MenuProvider {

    private final VillageInfoSnapshot.Snapshot snapshot;
    private final BlockPos lectern;

    public VillageInfoMenuProvider(VillageInfoSnapshot.Snapshot snapshot, BlockPos lectern) {
        this.snapshot = snapshot;
        this.lectern = lectern.immutable();
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("menu.terrainlab.village_info");
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return new VillageInfoMenu(containerId, inventory, snapshot, lectern);
    }
}
