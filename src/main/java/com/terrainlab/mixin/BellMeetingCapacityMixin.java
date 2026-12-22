package com.terrainlab.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Set;

/** A bell can be the meeting point of 256 villagers instead of 32, so every villager in a large village can use it. */
@Mixin(PoiTypes.class)
public abstract class BellMeetingCapacityMixin {

    /** Must match BellMeetingTicketsMixin.MEETING_TICKETS. */
    private static final int MEETING_TICKETS = 256;

    @WrapOperation(method = "bootstrap", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/village/poi/PoiTypes;register(Lnet/minecraft/core/Registry;Lnet/minecraft/resources/ResourceKey;Ljava/util/Set;II)Lnet/minecraft/world/entity/ai/village/poi/PoiType;"),
            require = 1)
    private static PoiType terrainlab$moreMeetingTickets(Registry<PoiType> registry, ResourceKey<PoiType> id,
                                                         Set<BlockState> states, int maxTickets, int validRange,
                                                         Operation<PoiType> original) {
        return original.call(registry, id, states, PoiTypes.MEETING.equals(id) ? MEETING_TICKETS : maxTickets, validRange);
    }
}
