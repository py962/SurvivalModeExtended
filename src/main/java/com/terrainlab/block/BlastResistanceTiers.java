package com.terrainlab.block;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

/**
 * Stone families toughened against explosions, by block tag: stone and deepslate stay at vanilla's 6,
 * then diorite 7.5, andesite 9, granite 10.5 and tuff 12.
 */
public final class BlastResistanceTiers {

    private static final TagKey<Block> TIER_2 = tag("tier_2");
    private static final TagKey<Block> TIER_3 = tag("tier_3");
    private static final TagKey<Block> TIER_4 = tag("tier_4");
    private static final TagKey<Block> TIER_5 = tag("tier_5");

    private BlastResistanceTiers() {
    }

    private static TagKey<Block> tag(String tier) {
        return TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("terrainlab", "blast_resistance/" + tier));
    }

    /** The tiered resistance, or -1 for blocks left as they are. */
    @SuppressWarnings("deprecation")
    public static float resistance(Block block) {
        var holder = block.builtInRegistryHolder();
        if (holder.is(TIER_5)) return 12.0F;
        if (holder.is(TIER_4)) return 10.5F;
        if (holder.is(TIER_3)) return 9.0F;
        if (holder.is(TIER_2)) return 7.5F;
        return -1.0F;
    }
}
