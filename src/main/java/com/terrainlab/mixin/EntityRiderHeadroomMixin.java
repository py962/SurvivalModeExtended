package com.terrainlab.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/** A mount or vehicle can't carry its riders into blocks: their bodies collide as well as its own. */
@Mixin(Entity.class)
public abstract class EntityRiderHeadroomMixin {

    @ModifyReturnValue(method = "collide", at = @At("RETURN"), require = 1)
    private Vec3 terrainlab$keepRidersClear(Vec3 movement) {
        Entity self = (Entity) (Object) this;
        if (movement.lengthSqr() == 0.0 || !self.isVehicle()) {
            return movement;
        }
        Vec3 allowed = movement;
        for (Entity rider : self.getPassengers()) {
            if (!rider.noPhysics) {
                allowed = Entity.collideBoundingBox(rider, allowed, rider.getBoundingBox(), self.level(), List.of());
            }
        }
        return allowed;
    }
}
