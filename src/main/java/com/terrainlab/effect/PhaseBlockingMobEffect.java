package com.terrainlab.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

public class PhaseBlockingMobEffect extends MobEffect {
    public PhaseBlockingMobEffect() {
        super(MobEffectCategory.NEUTRAL, 0xFFFF00);
    }
}
