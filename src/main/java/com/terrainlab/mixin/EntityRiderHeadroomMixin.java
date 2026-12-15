package com.terrainlab.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/**
 * A mount or vehicle can't carry its riders into blocks: their bodies collide as well as its own.
 * Player-steered vehicles are checked on the steering client only, so the server never disagrees
 * and snaps the vehicle back.
 */
@Mixin(Entity.class)
public abstract class EntityRiderHeadroomMixin {

    @ModifyReturnValue(method = "collide", at = @At("RETURN"), require = 1)
    private Vec3 terrainlab$keepRidersClear(Vec3 movement) {
        Entity self = (Entity) (Object) this;
        if (movement.lengthSqr() == 0.0 || !self.isVehicle()) {
            return movement;
        }
        if (!self.level().isClientSide() && self.getControllingPassenger() instanceof Player) {
            return movement;
        }
        Vec3 allowed = movement;
        for (Entity rider : self.getPassengers()) {
            if (!rider.noPhysics) {
                // Where the rider sits now, not where it was last placed.
                Vec3 seat = self.getPassengerRidingPosition(rider);
                Vec3 at = seat.subtract(rider.getVehicleAttachmentPoint(self));
                AABB body = rider.getBoundingBox().move(at.subtract(rider.position()));
                // Seated legs hang below the seat (into the ground for boats on land or ice), so only
                // the body above the seat collides.
                body = body.setMinY(Math.max(body.minY, seat.y));
                allowed = Entity.collideBoundingBox(rider, allowed, body, self.level(), List.of());
            }
        }
        if (allowed == movement) {
            return movement;
        }
        // A blocked axis stops outright rather than creeping up to the obstacle.
        double x = allowed.x == movement.x ? movement.x : 0.0;
        double z = allowed.z == movement.z ? movement.z : 0.0;
        return new Vec3(x, allowed.y, z);
    }
}
