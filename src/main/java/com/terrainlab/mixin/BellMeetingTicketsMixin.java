package com.terrainlab.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Bells saved under vanilla's 32-villager limit get the extra places when they load (see
 * BellMeetingCapacityMixin). A saved count of 32 or fewer free places can only come from the old limit,
 * short of 224 villagers holding one bell.
 */
@Mixin(PoiRecord.class)
public abstract class BellMeetingTicketsMixin {

    private static final int VANILLA_MEETING_TICKETS = 32;
    private static final int MEETING_TICKETS = 256;

    @Shadow
    private int freeTickets;

    @Inject(method = "<init>(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Holder;ILjava/lang/Runnable;)V",
            at = @At("TAIL"), require = 1)
    private void terrainlab$addMeetingTickets(BlockPos pos, Holder<PoiType> type, int tickets, Runnable setDirty,
                                             CallbackInfo ci) {
        if (type.is(PoiTypes.MEETING) && this.freeTickets <= VANILLA_MEETING_TICKETS) {
            this.freeTickets += MEETING_TICKETS - VANILLA_MEETING_TICKETS;
        }
    }
}
