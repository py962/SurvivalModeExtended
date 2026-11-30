package com.terrainlab.event;

import com.terrainlab.TerrainLab;
import com.terrainlab.registry.ModItems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantable;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ModifyDefaultComponentsEvent;

import java.util.List;

/**
 * Raises stack sizes so villager trades hand over and accept their full counts, with related
 * items matched for consistency: stews, beds, book and quill, potions and leather flasks to 16;
 * filled buckets to 3; snowballs, eggs and ender pearls to 64. Items with durability cannot stack,
 * so shears and shields are traded singly instead. Also makes saddles enchantable at the
 * enchanting table.
 */
@EventBusSubscriber(modid = TerrainLab.MODID)
public final class StackSizeComponentsHandler {

    private static final int LARGE_TRADE_STACK = 16;
    private static final int SMALL_TRADE_STACK = 3;
    private static final int THROWABLE_STACK = 64;

    // Enchanting-table enchantability for saddles (leather armour is 15, iron 9).
    private static final int SADDLE_ENCHANTABILITY = 10;

    // Stews and the book and quill, matching written books.
    private static final List<Item> LARGE_STACK_ITEMS = List.of(
            Items.RABBIT_STEW, Items.MUSHROOM_STEW, Items.BEETROOT_SOUP, Items.SUSPICIOUS_STEW,
            Items.WRITABLE_BOOK);

    // Potions, matching honey bottles.
    private static final List<Item> POTION_ITEMS = List.of(
            Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION);

    // Filled buckets.
    private static final List<Item> SMALL_STACK_ITEMS = List.of(
            Items.WATER_BUCKET, Items.LAVA_BUCKET, Items.MILK_BUCKET, Items.POWDER_SNOW_BUCKET,
            Items.COD_BUCKET, Items.SALMON_BUCKET, Items.PUFFERFISH_BUCKET, Items.TROPICAL_FISH_BUCKET,
            Items.AXOLOTL_BUCKET, Items.TADPOLE_BUCKET, Items.SULFUR_CUBE_BUCKET);

    private static final List<Item> THROWABLE_ITEMS = List.of(
            Items.SNOWBALL, Items.EGG, Items.BLUE_EGG, Items.BROWN_EGG, Items.ENDER_PEARL);

    private StackSizeComponentsHandler() {
    }

    @SubscribeEvent
    public static void onModifyDefaultComponents(ModifyDefaultComponentsEvent event) {
        for (Item item : LARGE_STACK_ITEMS) {
            event.modify(item, (patch, context, it) -> patch.set(DataComponents.MAX_STACK_SIZE, LARGE_TRADE_STACK));
        }
        event.modifyMatching((item, components) -> item instanceof BlockItem blockItem && blockItem.getBlock() instanceof BedBlock,
                (patch, context, it) -> patch.set(DataComponents.MAX_STACK_SIZE, LARGE_TRADE_STACK));

        for (Item item : SMALL_STACK_ITEMS) {
            event.modify(item, (patch, context, it) -> patch.set(DataComponents.MAX_STACK_SIZE, SMALL_TRADE_STACK));
        }
        for (Item item : POTION_ITEMS) {
            event.modify(item, (patch, context, it) -> patch.set(DataComponents.MAX_STACK_SIZE, LARGE_TRADE_STACK));
        }
        event.modify(ModItems.LEATHER_FLASK.get(), (patch, context, it) -> patch.set(DataComponents.MAX_STACK_SIZE, LARGE_TRADE_STACK));

        for (Item item : THROWABLE_ITEMS) {
            event.modify(item, (patch, context, it) -> patch.set(DataComponents.MAX_STACK_SIZE, THROWABLE_STACK));
        }

        // Saddles can be enchanted at the enchanting table (agility, feather falling, depth strider;
        // see the enchantment JSONs and the enchantable item tags). Bundles and leads stay unenchantable.
        event.modify(Items.SADDLE, (patch, context, it) -> patch.set(DataComponents.ENCHANTABLE, new Enchantable(SADDLE_ENCHANTABILITY)));
    }
}
