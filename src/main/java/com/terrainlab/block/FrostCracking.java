package com.terrainlab.block;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Map;

/** What a frost cauldron cracks each stone type into. */
public final class FrostCracking {

    /** Ticks a frost cauldron takes to crack its stone: 30 seconds. */
    public static final int CRACK_TICKS = 600;

    private static final Map<Item, Item> RESULTS = Map.of(
            Items.STONE, Items.COBBLESTONE,
            Items.STONE_BRICKS, Items.CRACKED_STONE_BRICKS,
            Items.DEEPSLATE, Items.COBBLED_DEEPSLATE,
            Items.DEEPSLATE_BRICKS, Items.CRACKED_DEEPSLATE_BRICKS,
            Items.DEEPSLATE_TILES, Items.CRACKED_DEEPSLATE_TILES,
            Items.POLISHED_BLACKSTONE_BRICKS, Items.CRACKED_POLISHED_BLACKSTONE_BRICKS,
            Items.NETHER_BRICKS, Items.CRACKED_NETHER_BRICKS,
            Items.ANDESITE, Items.GRAVEL
    );

    private FrostCracking() {
    }

    public static boolean canCrack(ItemStack stack) {
        return !stack.isEmpty() && RESULTS.containsKey(stack.getItem());
    }

    /** The cracked version of this stack, same count; empty if it doesn't crack. */
    public static ItemStack crack(ItemStack stack) {
        Item result = RESULTS.get(stack.getItem());
        return result == null ? ItemStack.EMPTY : new ItemStack(result, stack.getCount());
    }
}
