package com.terrainlab.mixin;

import net.minecraft.world.item.enchantment.EnchantmentHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Makes extra enchantments likelier as the enchanting level rises: a level 30 table
 * (and loot or mob gear that rolls like it) always adds a second one, where vanilla
 * adds it 62% of the time.
 */
@Mixin(EnchantmentHelper.class)
public abstract class EnchantmentTableCountMixin {

    @ModifyConstant(method = "selectEnchantment", constant = @Constant(intValue = 50), require = 1)
    private static int terrainlab$extraEnchantmentRange(int vanilla) {
        return 30;
    }
}
