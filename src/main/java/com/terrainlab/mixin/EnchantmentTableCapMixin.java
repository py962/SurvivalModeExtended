package com.terrainlab.mixin;

import com.terrainlab.registry.ModEnchantments;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps the enchanting table (and loot that rolls like it) off the top level of selected
 * enchantments. Those levels come from villager trades or anvil merging.
 */
@Mixin(EnchantmentHelper.class)
public abstract class EnchantmentTableCapMixin {

    @Inject(method = "getAvailableEnchantmentResults", at = @At("RETURN"), require = 1)
    private static void terrainlab$capTableLevels(int power, ItemStack stack, Stream<Holder<Enchantment>> pool,
                                                  CallbackInfoReturnable<List<EnchantmentInstance>> cir) {
        cir.getReturnValue().replaceAll(instance -> {
            int cap = ModEnchantments.tableCap(instance.enchantment());
            return instance.level() > cap ? new EnchantmentInstance(instance.enchantment(), cap) : instance;
        });
    }
}
