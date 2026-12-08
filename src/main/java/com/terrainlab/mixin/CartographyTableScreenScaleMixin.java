package com.terrainlab.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.CartographyTableScreen;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** No "can't zoom" cross: paper recentres a map already at scale 5, previewed as a same-size map. */
@Mixin(CartographyTableScreen.class)
public abstract class CartographyTableScreenScaleMixin {

    @ModifyConstant(method = "renderBg", constant = @Constant(intValue = 4), require = 1)
    private int terrainlab$maxScale(int vanillaMax) {
        return 6;
    }

    @WrapOperation(method = "renderBg",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/screens/inventory/CartographyTableScreen;renderResultingMap(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/world/level/saveddata/maps/MapId;Lnet/minecraft/world/level/saveddata/maps/MapItemSavedData;ZZZZ)V"),
            require = 1)
    private void terrainlab$recentrePreview(CartographyTableScreen screen, GuiGraphics graphics, @Nullable MapId mapId,
                                            @Nullable MapItemSavedData mapData, boolean duplicate, boolean scale,
                                            boolean lock, boolean locked, Operation<Void> original) {
        boolean zooms = scale && (mapData == null || mapData.scale < 5);
        original.call(screen, graphics, mapId, mapData, duplicate, zooms, lock, locked);
    }
}
