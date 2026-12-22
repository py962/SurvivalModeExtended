package com.terrainlab.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * NeoForge 26.1.2 registers modded F3 entries after the debug profile has been loaded, so the default
 * profile misses them. Reloads it once they are in; saved custom settings are unaffected.
 */
@Mixin(DebugScreenEntries.class)
public abstract class DebugProfileReloadMixin {

    @Inject(method = "registerModdedDebugEntries", at = @At("TAIL"), require = 1)
    private static void terrainlab$reloadProfile(CallbackInfo ci) {
        Minecraft.getInstance().debugEntries.load();
    }
}
