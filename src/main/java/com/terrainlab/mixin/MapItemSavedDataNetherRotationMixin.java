package com.terrainlab.mixin;

import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Player markers on Nether maps point the way the player faces instead of spinning. */
@Mixin(MapItemSavedData.class)
public abstract class MapItemSavedDataNetherRotationMixin {

    @Inject(method = "calculateRotation", at = @At("HEAD"), cancellable = true, require = 1)
    private void terrainlab$realFacing(LevelAccessor level, double rotation, CallbackInfoReturnable<Byte> cir) {
        double d = rotation < 0.0 ? rotation - 8.0 : rotation + 8.0;
        cir.setReturnValue((byte) (int) (d * 16.0 / 360.0));
    }
}
