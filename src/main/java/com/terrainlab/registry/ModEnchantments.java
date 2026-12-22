package com.terrainlab.registry;

import com.terrainlab.TerrainLab;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;

/**
 * ResourceKeys for TerrainLab's data-driven enchantments (data/terrainlab/enchantment/*.json),
 * plus a helper to resolve them to live holders.
 */
public final class ModEnchantments {

    private ModEnchantments() {}

    public static final ResourceKey<Enchantment> OVERSTACKING = key("overstacking");
    public static final ResourceKey<Enchantment> AGILITY = key("agility");
    public static final ResourceKey<Enchantment> REACH = key("reach");
    public static final ResourceKey<Enchantment> RECALL = key("recall");
    public static final ResourceKey<Enchantment> CLEAVE = key("cleave");
    public static final ResourceKey<Enchantment> QUICKSTRIKE = key("quickstrike");

    /** Highest level the enchanting table rolls; higher levels come from villager trades or the anvil. */
    private static final Map<ResourceKey<Enchantment>, Integer> TABLE_CAP = Map.ofEntries(
            Map.entry(Enchantments.PROTECTION, 3),
            Map.entry(Enchantments.FIRE_PROTECTION, 3),
            Map.entry(Enchantments.BLAST_PROTECTION, 3),
            Map.entry(Enchantments.PROJECTILE_PROTECTION, 3),
            Map.entry(Enchantments.FEATHER_FALLING, 3),
            Map.entry(Enchantments.PIERCING, 3),
            Map.entry(Enchantments.BREACH, 3),
            Map.entry(Enchantments.SHARPNESS, 4),
            Map.entry(Enchantments.SMITE, 4),
            Map.entry(Enchantments.BANE_OF_ARTHROPODS, 4),
            Map.entry(Enchantments.DENSITY, 4),
            Map.entry(Enchantments.IMPALING, 4),
            Map.entry(Enchantments.EFFICIENCY, 4),
            Map.entry(Enchantments.POWER, 4),
            Map.entry(Enchantments.INFINITY, 1),
            Map.entry(Enchantments.RESPIRATION, 2),
            Map.entry(Enchantments.DEPTH_STRIDER, 2),
            Map.entry(Enchantments.SOUL_SPEED, 2),
            Map.entry(Enchantments.SWIFT_SNEAK, 2),
            Map.entry(Enchantments.UNBREAKING, 2),
            Map.entry(Enchantments.FORTUNE, 2),
            Map.entry(Enchantments.LOOTING, 2),
            Map.entry(Enchantments.LUNGE, 2),
            Map.entry(Enchantments.WIND_BURST, 2),
            Map.entry(Enchantments.LUCK_OF_THE_SEA, 2),
            Map.entry(Enchantments.LURE, 2),
            Map.entry(Enchantments.LOYALTY, 2),
            Map.entry(Enchantments.RIPTIDE, 2),
            Map.entry(AGILITY, 2),
            Map.entry(Enchantments.KNOCKBACK, 2),
            Map.entry(Enchantments.THORNS, 3),
            Map.entry(Enchantments.SWEEPING_EDGE, 3),
            Map.entry(Enchantments.QUICK_CHARGE, 3),
            Map.entry(QUICKSTRIKE, 3),
            Map.entry(CLEAVE, 3),
            Map.entry(REACH, 2)
    );

    public static int tableCap(Holder<Enchantment> enchantment) {
        for (Map.Entry<ResourceKey<Enchantment>, Integer> entry : TABLE_CAP.entrySet()) {
            if (enchantment.is(entry.getKey())) {
                return entry.getValue();
            }
        }
        return Integer.MAX_VALUE;
    }

    private static ResourceKey<Enchantment> key(String path) {
        return ResourceKey.create(Registries.ENCHANTMENT, Identifier.fromNamespaceAndPath(TerrainLab.MODID, path));
    }

    public static Holder<Enchantment> holder(RegistryAccess registryAccess, ResourceKey<Enchantment> key) {
        return registryAccess.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
    }

    /** Extra shield durability damage from a blocked Cleave hit; IV (trade only) is a larger step. */
    public static int cleaveShieldDamage(int level) {
        return switch (level) {
            case 0 -> 0;
            case 1 -> 30;
            case 2 -> 45;
            case 3 -> 60;
            default -> 90 + 15 * (level - 4);
        };
    }

    /** Reach range bonus at a level; mirrors the lookup in reach.json. */
    public static double reachRangeBonus(int level) {
        return switch (level) {
            case 0 -> 0.0;
            case 1 -> 0.5;
            case 2 -> 1.0;
            case 3 -> 2.0;
            default -> level - 1.0;
        };
    }

    /** Jump-strength bonus Agility gives at a level; mirrors the lookup in agility.json. */
    public static double agilityJumpBonus(int level) {
        return switch (level) {
            case 0 -> 0.0;
            case 1 -> 0.32;
            case 2 -> 0.59;
            case 3 -> 0.83;
            default -> 0.32 + 0.255 * (level - 1);
        };
    }
}
