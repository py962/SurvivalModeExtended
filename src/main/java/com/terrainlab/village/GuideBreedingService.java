package com.terrainlab.village;

import com.terrainlab.TerrainLab;
import com.terrainlab.entity.AbstractTrailTraderEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerType;
import net.minecraft.world.food.VillagerFood;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.List;
import java.util.Optional;

/**
 * Guides repopulate a village that has at most one villager left. Food thrown at a guide's feet is
 * eaten until it holds a vanilla breeding amount; a fed guide then pairs with another fed guide, or
 * with the last villager once that villager has enough food too. The pair must be within the village,
 * in sight of each other and within PAIR_RANGE, and the village needs a free bed, which the baby takes.
 */
@EventBusSubscriber(modid = TerrainLab.MODID)
public final class GuideBreedingService {

    private static final String FOOD_KEY = "terrainlab_guide_food";
    private static final String COOLDOWN_KEY = "terrainlab_guide_breed_until";

    /** Vanilla villager breeding food, per parent. */
    private static final int FOOD_NEEDED = 12;
    /** Vanilla villager breeding cooldown. */
    private static final long BREED_COOLDOWN_TICKS = 6000L;
    private static final double PAIR_RANGE = 8.0;
    private static final double MEET_DISTANCE = 2.5;
    private static final int MAX_VILLAGERS = 1;

    private GuideBreedingService() {
    }

    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof AbstractTrailTraderEntity guide)
                || !(guide.level() instanceof ServerLevel level)
                || !guide.isAlive()
                || guide.tickCount % 20 != 0) {
            return;
        }
        long now = level.getGameTime();
        CompoundTag data = guide.getPersistentData();
        if (now < data.getLongOr(COOLDOWN_KEY, 0L)) return;

        Optional<BlockPos> bell = VillageMembershipService.findMemberBell(level, guide.blockPosition());
        if (bell.isEmpty()) return;
        List<Villager> villagers = villagersOf(level, bell.get());
        if (villagers.size() > MAX_VILLAGERS) return;

        int food = data.getIntOr(FOOD_KEY, 0);
        if (food < FOOD_NEEDED) {
            food = eatThrownFood(level, guide, food);
            data.putInt(FOOD_KEY, food);
            if (food >= FOOD_NEEDED) {
                hearts(level, guide);
            }
            return;
        }

        LivingEntity partner = findPartner(level, guide, bell.get(), villagers);
        if (partner == null || !hasFreeBed(level, bell.get())) return;

        if (guide.distanceTo(partner) > MEET_DISTANCE) {
            guide.getNavigation().moveTo(partner, 0.5);
            if (partner instanceof Mob mob) {
                mob.getNavigation().moveTo(guide, 0.5);
            }
            return;
        }
        breed(level, guide, partner, bell.get());
    }

    /** Eats villager food lying at the guide's feet, one item at a time, until it has enough. */
    private static int eatThrownFood(ServerLevel level, AbstractTrailTraderEntity guide, int food) {
        AABB reach = guide.getBoundingBox().inflate(1.0, 0.5, 1.0);
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, reach,
                e -> e.isAlive() && !e.hasPickUpDelay() && foodValue(e.getItem()) > 0)) {
            ItemStack stack = item.getItem();
            int value = foodValue(stack);
            while (food < FOOD_NEEDED && !stack.isEmpty()) {
                stack.shrink(1);
                food += value;
            }
            guide.take(item, 1);
            if (stack.isEmpty()) {
                item.discard();
            } else {
                item.setItem(stack);
            }
            if (food >= FOOD_NEEDED) break;
        }
        return food;
    }

    private static LivingEntity findPartner(ServerLevel level, AbstractTrailTraderEntity guide, BlockPos bell,
                                            List<Villager> villagers) {
        for (AbstractTrailTraderEntity other : level.getEntitiesOfClass(AbstractTrailTraderEntity.class,
                guide.getBoundingBox().inflate(PAIR_RANGE), other -> other != guide && other.isAlive())) {
            if (isFedGuide(level, other) && sameVillage(level, other, bell) && guide.hasLineOfSight(other)) {
                return other;
            }
        }
        // The last villager, if it is an adult with enough food of its own.
        for (Villager villager : villagers) {
            if (!villager.isBaby() && villager.getAge() == 0 && !villager.isSleeping()
                    && VillagerFoodAccess.getFoodPoints(villager) >= FOOD_NEEDED
                    && guide.distanceTo(villager) <= PAIR_RANGE
                    && guide.hasLineOfSight(villager)) {
                return villager;
            }
        }
        return null;
    }

    private static boolean isFedGuide(ServerLevel level, AbstractTrailTraderEntity guide) {
        CompoundTag data = guide.getPersistentData();
        return data.getIntOr(FOOD_KEY, 0) >= FOOD_NEEDED
                && level.getGameTime() >= data.getLongOr(COOLDOWN_KEY, 0L);
    }

    private static boolean sameVillage(ServerLevel level, LivingEntity entity, BlockPos bell) {
        return VillageMembershipService.findMemberBell(level, entity.blockPosition()).filter(bell::equals).isPresent();
    }

    /** Every villager of this village, babies included. */
    private static List<Villager> villagersOf(ServerLevel level, BlockPos bell) {
        double radius = VillageMembershipService.effectiveRadius(level, bell);
        return level.getEntitiesOfClass(Villager.class, new AABB(bell).inflate(radius),
                v -> v.isAlive() && sameVillage(level, v, bell));
    }

    private static boolean hasFreeBed(ServerLevel level, BlockPos bell) {
        int radius = (int) Math.ceil(VillageMembershipService.effectiveRadius(level, bell));
        return level.getPoiManager().findClosest(h -> h.is(PoiTypes.HOME), bell, radius,
                PoiManager.Occupancy.HAS_SPACE).isPresent();
    }

    private static void breed(ServerLevel level, AbstractTrailTraderEntity guide, LivingEntity partner, BlockPos bell) {
        int radius = (int) Math.ceil(VillageMembershipService.effectiveRadius(level, bell));
        Optional<BlockPos> bed = level.getPoiManager().take(h -> h.is(PoiTypes.HOME), (h, pos) -> true, bell, radius);
        if (bed.isEmpty()) return;

        Villager baby = EntityTypes.VILLAGER.create(level, EntitySpawnReason.BREEDING);
        if (baby == null) return;
        baby.setVillagerData(baby.getVillagerData().withType(level.registryAccess(),
                VillagerType.byBiome(level.getBiome(bell))));
        baby.setAge(-24000);
        baby.snapTo((guide.getX() + partner.getX()) / 2.0, guide.getY(), (guide.getZ() + partner.getZ()) / 2.0, 0.0F, 0.0F);
        baby.finalizeSpawn(level, level.getCurrentDifficultyAt(baby.blockPosition()), EntitySpawnReason.BREEDING, null);
        baby.getBrain().setMemory(MemoryModuleType.HOME, GlobalPos.of(level.dimension(), bed.get()));
        level.addFreshEntityWithPassengers(baby);
        level.broadcastEntityEvent(baby, (byte) 12);

        long until = level.getGameTime() + BREED_COOLDOWN_TICKS;
        spendGuideFood(guide, until);
        if (partner instanceof AbstractTrailTraderEntity otherGuide) {
            spendGuideFood(otherGuide, until);
        } else if (partner instanceof Villager villager) {
            VillagerFoodAccess.spendFood(villager, FOOD_NEEDED);
            villager.setAge(6000);
        }
        hearts(level, guide);
        hearts(level, partner);
    }

    private static void spendGuideFood(AbstractTrailTraderEntity guide, long cooldownUntil) {
        CompoundTag data = guide.getPersistentData();
        data.putInt(FOOD_KEY, Math.max(0, data.getIntOr(FOOD_KEY, 0) - FOOD_NEEDED));
        data.putLong(COOLDOWN_KEY, cooldownUntil);
    }

    private static void hearts(ServerLevel level, LivingEntity entity) {
        level.sendParticles(ParticleTypes.HEART, entity.getX(), entity.getY() + entity.getBbHeight() + 0.3,
                entity.getZ(), 5, 0.4, 0.3, 0.4, 0.02);
    }

    private static int foodValue(ItemStack stack) {
        VillagerFood food = stack.get(DataComponents.VILLAGER_FOOD);
        return food == null ? 0 : food.nutrition();
    }
}
