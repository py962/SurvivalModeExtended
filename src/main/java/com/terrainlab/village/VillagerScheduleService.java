package com.terrainlab.village;

import com.terrainlab.hearth.BrainScheduleOverride;
import com.terrainlab.hearth.HearthService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.schedule.Activity;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

/** Villager daily routine on solar time, for every villager; the hearth gathering is tier 3+ only. */
public final class VillagerScheduleService {

    private VillagerScheduleService() {
    }

    // Same speed vanilla's villager goal packages use.
    private static final double WALK_SPEED = 0.5D;
    // Comfort-seeking reach: free time around the villager, work around its station, the meet around the bell.
    private static final int FREE_COMFORT_RADIUS = 16;
    private static final int WORK_COMFORT_RADIUS = 4;
    private static final int MEET_COMFORT_RADIUS = 8;
    // How far from the hearth or bell a bedless villager looks for a free bed.
    private static final int BED_SEARCH_RADIUS = 48;

    private enum Phase {
        MORNING, WORK, MEET, EVENING, HEARTH, SLEEP
    }

    /**
     * Phase transitions by unwarped tick of day. Sleep wraps past midnight until tick 10.
     */
    private static final long[] TRANSITION_TICKS = {10, 2000, 6000, 7000, 11000, 12000, 14000};
    private static final Phase[] TRANSITION_PHASES = {
            Phase.MORNING, Phase.WORK, Phase.MEET, Phase.WORK, Phase.EVENING, Phase.HEARTH, Phase.SLEEP
    };

    public static void update(Villager villager, ServerLevel level) {
        if (villager.isBaby()) {
            setOverride(villager, babyActivityAt(com.terrainlab.season.SolarTime.solarTimeOfDay(level)));
            return;
        }

        Optional<BlockPos> memberBell = VillageMembershipService.findMemberBell(level, villager.blockPosition());
        boolean gathers = memberBell.isPresent() && VillageSavedData.get(level)
                .getOrCreate(new VillageId(level.dimension(), memberBell.get()))
                .getTier().level() >= VillageTier.TIER_3_VILLAGE.level();

        Phase phase = phaseAt(com.terrainlab.season.SolarTime.solarTimeOfDay(level));
        // Frightened villagers skip the evening and go to bed.
        if ((phase == Phase.EVENING || phase == Phase.HEARTH)
                && VillagerFearService.isFearful(villager, level.getGameTime())) {
            phase = Phase.SLEEP;
        }
        // Below tier 3, or outside any village, there is no gathering: bed instead.
        if (phase == Phase.HEARTH && !gathers) {
            phase = Phase.SLEEP;
        }
        Optional<BlockPos> hearth = phase == Phase.HEARTH
                ? HearthService.findHearth(level, memberBell.get())
                : Optional.empty();

        // Set even while asleep: leaving REST is what wakes villagers in the morning.
        setOverride(villager, switch (phase) {
            case MORNING, EVENING -> Activity.IDLE;
            case WORK -> Activity.WORK;
            case MEET -> Activity.MEET;
            case HEARTH -> hearth.isPresent() ? Activity.IDLE : Activity.MEET;
            case SLEEP -> Activity.REST;
        });
        if (phase != Phase.HEARTH) {
            HearthService.standUp(villager);
        }

        if (villager.isSleeping()) {
            return;
        }
        if (com.terrainlab.village.work.VillagerWork.isBusy(villager)) {
            return;
        }

        switch (phase) {
            case MORNING, EVENING -> VillagerComfortService.seek(villager, level, villager.blockPosition(), FREE_COMFORT_RADIUS);
            case WORK -> stayComfortableNear(villager, level, MemoryModuleType.JOB_SITE, WORK_COMFORT_RADIUS);
            case MEET -> stayComfortableNear(villager, level, MemoryModuleType.MEETING_POINT, MEET_COMFORT_RADIUS);
            case HEARTH -> {
                if (hearth.isPresent()) {
                    HearthService.gather(villager, level, hearth.get());
                } else {
                    moveTowardMemory(villager, MemoryModuleType.MEETING_POINT, level);
                }
            }
            case SLEEP -> goToBed(villager, level, memberBell);
        }
    }

    /**
     * To its own bed. A villager without one claims the free bed nearest the hearth (or the bell if
     * there is no hearth); if none is free it waits at the hearth or bell.
     */
    private static void goToBed(Villager villager, ServerLevel level, Optional<BlockPos> memberBell) {
        Brain<Villager> brain = villager.getBrain();
        Optional<GlobalPos> home = brain.getMemory(MemoryModuleType.HOME);
        if (home.isEmpty() && memberBell.isPresent()) {
            BlockPos anchor = HearthService.findHearth(level, memberBell.get()).orElse(memberBell.get());
            Optional<BlockPos> bed = level.getPoiManager().take(
                    holder -> holder.is(PoiTypes.HOME), (holder, pos) -> true, anchor, BED_SEARCH_RADIUS);
            if (bed.isEmpty()) {
                brain.setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(anchor, (float) WALK_SPEED, 3));
                return;
            }
            home = Optional.of(GlobalPos.of(level.dimension(), bed.get()));
            brain.setMemory(MemoryModuleType.HOME, home.get());
        }
        if (home.isPresent() && home.get().dimension().equals(level.dimension())) {
            brain.setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(home.get().pos(), (float) WALK_SPEED, 1));
        }
    }

    /**
     * Re-issues the hearth gathering every second between the five-second schedule reads, so idle
     * strolling and chatting can't pull villagers away from the hearth.
     */
    public static void refreshGathering(Villager villager, ServerLevel level) {
        if (villager.isBaby() || villager.isSleeping()) return;
        if (phaseAt(com.terrainlab.season.SolarTime.solarTimeOfDay(level)) != Phase.HEARTH) return;
        if (VillagerFearService.isFearful(villager, level.getGameTime())) return;
        if (com.terrainlab.village.work.VillagerWork.isBusy(villager)) return;
        Optional<BlockPos> bell = VillageMembershipService.findMemberBell(level, villager.blockPosition());
        if (bell.isEmpty()) return;
        VillageRecord record = VillageSavedData.get(level).getOrCreate(new VillageId(level.dimension(), bell.get()));
        if (record.getTier().level() < VillageTier.TIER_3_VILLAGE.level()) return;
        HearthService.findHearth(level, bell.get()).ifPresent(hearth -> HearthService.gather(villager, level, hearth));
    }

    // Vanilla's baby timings (idle, play, idle, play, rest), on solar time.
    private static Activity babyActivityAt(long tickOfDay) {
        if (tickOfDay < 10 || tickOfDay >= 12000) return Activity.REST;
        if (tickOfDay < 3000) return Activity.IDLE;
        if (tickOfDay < 6000) return Activity.PLAY;
        if (tickOfDay < 10000) return Activity.IDLE;
        return Activity.PLAY;
    }

    private static void setOverride(Villager villager, @Nullable Activity activity) {
        ((BrainScheduleOverride) villager.getBrain()).terrainlab$setScheduleOverride(activity);
    }

    private static Phase phaseAt(long tickOfDay) {
        // Ticks before the first transition belong to the previous day's Sleep phase.
        Phase current = TRANSITION_PHASES[TRANSITION_PHASES.length - 1];
        for (int i = 0; i < TRANSITION_TICKS.length; i++) {
            if (TRANSITION_TICKS[i] <= tickOfDay) {
                current = TRANSITION_PHASES[i];
            } else {
                break;
            }
        }
        return current;
    }

    /**
     * Heads for the remembered place, but a cold or hot villager may settle on the most comfortable spot
     * within {@code radius} of it instead, and isn't pulled back while it stays that close.
     */
    private static void stayComfortableNear(Villager villager, ServerLevel level,
                                            MemoryModuleType<GlobalPos> memoryType, int radius) {
        Optional<GlobalPos> target = villager.getBrain().getMemory(memoryType);
        if (target.isPresent() && target.get().dimension().equals(level.dimension())
                && VillagerComfortService.isUncomfortable(villager)) {
            BlockPos place = target.get().pos();
            if (VillagerComfortService.seek(villager, level, place, radius)) return;
            if (villager.blockPosition().closerThan(place, radius + 1)) return;
        }
        moveTowardMemory(villager, memoryType, level);
    }

    private static void moveTowardMemory(Villager villager, MemoryModuleType<GlobalPos> memoryType, ServerLevel level) {
        Optional<GlobalPos> target = villager.getBrain().getMemory(memoryType);
        if (target.isEmpty()) {
            return;
        }
        GlobalPos globalPos = target.get();
        if (!globalPos.dimension().equals(level.dimension())) {
            return;
        }
        BlockPos p = globalPos.pos();
        villager.getNavigation().moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, WALK_SPEED);
    }
}
