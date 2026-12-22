package com.terrainlab.event;

import com.terrainlab.TerrainLab;
import com.terrainlab.data.HornAnimalData;
import com.terrainlab.entity.ElephantEntity;
import com.terrainlab.entity.HouseboatEntity;
import com.terrainlab.pet.AnchoredPets;
import com.terrainlab.pet.TrapperWolves;
import com.terrainlab.registry.ModAttachments;
import com.terrainlab.util.SafeSpotFinder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntityProcessor;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.Donkey;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.animal.happyghast.HappyGhast;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.EitherHolder;
import net.minecraft.world.item.Instrument;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.InstrumentComponent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Goat horns summon the player's nearest owned animal of a horn-specific type:
 * <pre>
 *   ponder -> Wolf        seek -> Donkey      feel -> Horse
 *   sing   -> Camel       admire -> Elephant  call -> Nautilus
 *   dream  -> Strider     yearn -> Happy Ghast
 * </pre>
 * Camels, elephants, striders and happy ghasts are owned via the {@code MOUNT_OWNER} attachment
 * (see {@link MountOwnershipHandler}). Busy, leashed or ridden animals are summoned anyway. A happy
 * ghast towing a houseboat brings the boat along, with the ghast parked at hover height above it.
 * <p>
 * Horns reach the whole dimension. Owned animals are recorded in {@link HornAnimalData} when their
 * chunk unloads; a recorded animal is fetched by briefly loading its chunk, and rebuilt from its
 * snapshot if it is no longer there.
 */
@EventBusSubscriber(modid = TerrainLab.MODID)
public class GoatHornSummonHandler {

    private static final boolean DEBUG_LOGGING = false;

    /** Must match HappyGhastMixin.HOVER_HEIGHT. */
    private static final double GHAST_HOVER_HEIGHT = 6.0;

    /** Ticks to wait for a recorded animal's chunk to load before rebuilding it from its snapshot. */
    private static final int REMOTE_WAIT_TICKS = 100;

    private record PendingSummon(UUID animal, UUID player, ResourceKey<Level> dimension, ChunkPos chunk, long deadline) {}

    private static final List<PendingSummon> PENDING = new ArrayList<>();

    private static final Map<String, Class<? extends Mob>> HORN_TO_ANIMAL = Map.of(
            "ponder_goat_horn", Wolf.class,
            "sing_goat_horn", Camel.class,
            "seek_goat_horn", Donkey.class,
            "feel_goat_horn", Horse.class,
            "admire_goat_horn", ElephantEntity.class,
            "call_goat_horn", net.minecraft.world.entity.animal.nautilus.Nautilus.class,
            "yearn_goat_horn", HappyGhast.class,
            "dream_goat_horn", Strider.class
    );

    @SubscribeEvent
    public static void onUseItem(PlayerInteractEvent.RightClickItem event) {
        ItemStack stack = event.getItemStack();
        if (!stack.is(Items.GOAT_HORN)) return;

        InstrumentComponent component = stack.get(DataComponents.INSTRUMENT);
        if (component == null) return;
        EitherHolder<Instrument> instrument = component.instrument();

        String key = instrument.key().map(k -> k.identifier().getPath()).orElse(null);
        Class<? extends Mob> targetType = key != null ? HORN_TO_ANIMAL.get(key) : null;
        if (targetType == null) return;

        Player player = event.getEntity();
        if (!(event.getLevel() instanceof ServerLevel level)) return;

        Mob nearest = findNearestOwnedAnimal(level, player, targetType);
        HornAnimalData.Entry remote = findNearestUnloaded(level, player, key);
        if (remote != null && (nearest == null
                || player.distanceToSqr(remote.x(), remote.y(), remote.z()) < nearest.distanceToSqr(player))) {
            queueRemoteSummon(level, player, remote);
            award(player);
            return;
        }
        if (nearest == null) {
            log("horn={} player={} -> no owned {} found",
                    key, player.getScoreboardName(), targetType.getSimpleName());
            return;
        }

        log("horn={} player={} -> summoning {} at ({},{},{}) [riders={} leashed={}]",
                key, player.getScoreboardName(), nearest.getType().toShortString(),
                round(nearest.getX()), round(nearest.getY()), round(nearest.getZ()),
                nearest.getPassengers().size(), nearest.isLeashed());

        bringToPlayer(level, player, nearest);
        award(player);
    }

    private static void award(Player player) {
        if (player instanceof ServerPlayer serverPlayer) {
            com.terrainlab.advancement.ModAdvancements.award(serverPlayer, "goat_horn_summon");
        }
    }

    private static void bringToPlayer(ServerLevel level, Player player, Mob mob) {
        if (mob instanceof HappyGhast ghast) {
            summonGhast(level, player, ghast);
        } else {
            BlockPos safe = SafeSpotFinder.findNearestSafeSpot(level, player.blockPosition(), 4);
            if (safe != null) {
                mob.teleportTo(safe.getX() + 0.5, safe.getY(), safe.getZ() + 0.5);
                log("  moved to safe spot {}", safe);
            } else {
                mob.teleportTo(player.getX(), player.getY(), player.getZ());
                log("  no safe spot - moved onto player position");
            }
        }

        // Summoning resets bed-anchor - re-claims on the owner's next sleep.
        if (AnchoredPets.isAnchoredPet(mob)) {
            mob.setData(ModAttachments.ANCHOR_BED_POS.get(), Optional.empty());
            log("  cleared ANCHOR_BED_POS");
        }
    }

    // --- Recorded animals in unloaded chunks ---

    private static HornAnimalData.Entry findNearestUnloaded(ServerLevel level, Player player, String horn) {
        HornAnimalData.Entry best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (HornAnimalData.Entry e : HornAnimalData.get(level).entriesFor(player.getUUID(), horn, level.dimension())) {
            if (level.getEntity(e.animal()) != null) continue; // loaded: found by the live search
            double d = player.distanceToSqr(e.x(), e.y(), e.z());
            if (d < bestDistSq) {
                bestDistSq = d;
                best = e;
            }
        }
        return best;
    }

    private static void queueRemoteSummon(ServerLevel level, Player player, HornAnimalData.Entry entry) {
        for (PendingSummon p : PENDING) {
            if (p.animal().equals(entry.animal())) return;
        }
        ChunkPos chunk = new ChunkPos(SectionPos.blockToSectionCoord(entry.x()), SectionPos.blockToSectionCoord(entry.z()));
        // Portal tickets expire on their own, so a missed release can't keep the chunk loaded.
        level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, chunk, 2);
        PENDING.add(new PendingSummon(entry.animal(), player.getUUID(), level.dimension(), chunk,
                level.getGameTime() + REMOTE_WAIT_TICKS));
        log("  queued remote summon of {} at chunk {}", entry.animal(), chunk);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (PENDING.isEmpty()) return;
        MinecraftServer server = event.getServer();
        Iterator<PendingSummon> it = PENDING.iterator();
        while (it.hasNext()) {
            PendingSummon p = it.next();
            ServerLevel level = server.getLevel(p.dimension());
            if (level == null) {
                it.remove();
                continue;
            }
            HornAnimalData.Entry entry = HornAnimalData.get(level).get(p.animal());
            Mob animal = level.getEntity(p.animal()) instanceof Mob m && m.isAlive() ? m : null;
            HouseboatEntity boat = entry != null ? liveTowedBoat(level, entry) : null;
            boolean wantsBoat = entry != null && entry.towedId().isPresent() && !entry.towed().isEmpty();
            boolean complete = animal != null && (!wantsBoat || boat != null);
            if (!complete && level.getGameTime() < p.deadline()) continue;

            it.remove();
            level.getChunkSource().removeTicketWithRadius(TicketType.PORTAL, p.chunk(), 2);
            ServerPlayer player = server.getPlayerList().getPlayer(p.player());
            if (player == null || player.level() != level) continue;

            if (entry == null) {
                if (animal != null) bringToPlayer(level, player, animal);
            } else {
                deliver(level, player, entry, animal, boat);
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        PENDING.clear();
    }

    /**
     * Brings a recorded animal (and its towed boat) to the player, rebuilding whichever part was not
     * found under a new UUID. A ghast and its boat always arrive together, re-tied.
     */
    private static void deliver(ServerLevel level, ServerPlayer player, HornAnimalData.Entry entry,
                                Mob animal, HouseboatEntity boat) {
        HornAnimalData data = HornAnimalData.get(level);
        boolean wantsBoat = entry.towedId().isPresent() && !entry.towed().isEmpty();
        boolean rebuilt = false;

        if (animal == null) {
            if (!(rebuild(level, player, entry.type(), entry.snapshot(), entry.animal()) instanceof Mob copy)) {
                data.remove(entry.animal());
                return;
            }
            animal = copy;
            rebuilt = true;
        }
        if (wantsBoat && boat == null) {
            String boatType = entry.towed().getStringOr("id", "");
            if (rebuild(level, player, boatType, entry.towed(), entry.towedId().get()) instanceof HouseboatEntity copy) {
                boat = copy;
            }
            rebuilt = true;
        }
        if (rebuilt) {
            Optional<UUID> boatId = boat != null ? Optional.of(boat.getUUID()) : Optional.empty();
            data.replace(entry, new HornAnimalData.Entry(animal.getUUID(), entry.owner(), entry.horn(), entry.type(),
                    level.dimension(), player.getX(), player.getY(), player.getZ(), entry.snapshot(),
                    boatId, boat != null ? entry.towed() : new CompoundTag()));
        }
        if (boat != null && boat.getLeashHolder() != animal) {
            boat.setLeashedTo(animal, true);
        }
        bringToPlayer(level, player, animal);
    }

    /** Spawns an entity from a snapshot beside the player with a fresh UUID; null if it can't be built. */
    private static Entity rebuild(ServerLevel level, ServerPlayer player, String typeId, CompoundTag snapshot, UUID lost) {
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.tryParse(typeId)).orElse(null);
        if (type == null || snapshot.isEmpty()) return null;
        CompoundTag tag = snapshot.copy();
        tag.remove("UUID");
        tag.remove("leash");
        tag.remove("Passengers");
        Entity copy = EntityType.loadEntityRecursive(type, tag, level, EntitySpawnReason.LOAD, EntityProcessor.NOP);
        if (copy == null) return null;
        UUID fresh = UUID.randomUUID();
        while (fresh.equals(lost) || level.getEntity(fresh) != null) {
            fresh = UUID.randomUUID();
        }
        copy.setUUID(fresh);
        copy.setPos(player.getX(), player.getY(), player.getZ());
        level.addFreshEntity(copy);
        log("  rebuilt {} as {}", lost, fresh);
        return copy;
    }

    private static HouseboatEntity liveTowedBoat(ServerLevel level, HornAnimalData.Entry entry) {
        if (entry.towedId().isEmpty()) return null;
        return level.getEntity(entry.towedId().get()) instanceof HouseboatEntity b && b.isAlive() ? b : null;
    }

    private static CompoundTag snapshot(Entity entity, boolean withId) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, entity.registryAccess());
        entity.saveWithoutId(out);
        CompoundTag tag = out.buildResult();
        if (withId) {
            tag.putString("id", EntityType.getKey(entity.getType()).toString());
        }
        return tag;
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Entity entity = event.getEntity();
        if (!(entity instanceof Mob) && !(entity instanceof HouseboatEntity)) return;
        HornAnimalData data = HornAnimalData.get(level);
        // A lost animal or boat that was rebuilt elsewhere. Kept retired for good: copies never reuse a UUID.
        if (data.isRetired(entity.getUUID())) {
            event.setCanceled(true);
            log("removed retired {} on load", entity.getUUID());
            return;
        }
        if (!(entity instanceof Mob mob)) return;
        String horn = hornOf(mob);
        UUID owner = horn != null ? ownerOf(mob) : null;
        if (owner == null) {
            if (TrapperWolves.isTrapperWolf(mob)) data.remove(mob.getUUID());
            return;
        }
        HornAnimalData.Entry old = data.get(mob.getUUID());
        data.put(new HornAnimalData.Entry(mob.getUUID(), owner, horn, EntityType.getKey(mob.getType()).toString(),
                level.dimension(), mob.getX(), mob.getY(), mob.getZ(),
                old != null ? old.snapshot() : new CompoundTag(),
                old != null ? old.towedId() : Optional.empty(),
                old != null ? old.towed() : new CompoundTag()));
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Entity entity = event.getEntity();
        Entity.RemovalReason reason = entity.getRemovalReason();
        // A chunk leaving the loaded area first hides its entities, with no removal reason, and later
        // unloads them without another event, so the hide is when they are recorded.
        boolean unloaded = reason == null
                || reason == Entity.RemovalReason.UNLOADED_TO_CHUNK
                || reason == Entity.RemovalReason.UNLOADED_WITH_PLAYER;

        if (entity instanceof HouseboatEntity boat) {
            HornAnimalData data = HornAnimalData.get(level);
            if (unloaded && boat.getLeashHolder() instanceof HappyGhast ghast) {
                HornAnimalData.Entry e = data.get(ghast.getUUID());
                if (e != null) {
                    data.put(e.withTowed(Optional.of(boat.getUUID()), snapshot(boat, true)));
                }
            } else if (reason == Entity.RemovalReason.KILLED || reason == Entity.RemovalReason.DISCARDED
                    || (unloaded && boat.getLeashData() == null)) {
                // Destroyed, or untied: the ghast and boat are separate again.
                data.clearTowed(boat.getUUID());
            }
            return;
        }

        if (!(entity instanceof Mob mob) || hornOf(mob) == null) return;
        HornAnimalData data = HornAnimalData.get(level);
        if (reason == Entity.RemovalReason.KILLED) {
            data.remove(mob.getUUID());
        } else if (unloaded) {
            UUID owner = ownerOf(mob);
            if (owner == null) return;
            HornAnimalData.Entry old = data.get(mob.getUUID());
            Optional<UUID> towedId = old != null ? old.towedId() : Optional.empty();
            CompoundTag towed = old != null ? old.towed() : new CompoundTag();
            // The boat may unload before or after its ghast; whichever goes second sees the other.
            if (mob instanceof HappyGhast ghast && getLeashedBoat(ghast) instanceof HouseboatEntity boat) {
                towedId = Optional.of(boat.getUUID());
                towed = snapshot(boat, true);
            }
            data.put(new HornAnimalData.Entry(mob.getUUID(), owner, hornOf(mob),
                    EntityType.getKey(mob.getType()).toString(), level.dimension(),
                    mob.getX(), mob.getY(), mob.getZ(), snapshot(mob, false), towedId, towed));
        }
        // Despawned or discarded animals keep their record so a horn can rebuild them.
    }

        /** The horn that summons this mob, or null. Elephants are camels in code, so they're checked first. */
    private static String hornOf(Mob mob) {
        if (mob instanceof ElephantEntity) return "admire_goat_horn";
        for (Map.Entry<String, Class<? extends Mob>> e : HORN_TO_ANIMAL.entrySet()) {
            if (e.getValue() != ElephantEntity.class && e.getValue().isInstance(mob)) return e.getKey();
        }
        return null;
    }

    private static void summonGhast(ServerLevel level, Player player, HappyGhast ghast) {
        HouseboatEntity boat = getLeashedBoat(ghast);

        // Player is already riding this ghast / its boat - nothing to bring.
        Entity playerRoot = player.getRootVehicle();
        if (playerRoot == ghast || (boat != null && playerRoot == boat)) {
            log("  player already aboard ghast/boat - nothing to move");
            return;
        }

        if (boat == null) {
            Vec3 spot = findClearSpot(level, ghast, player.position(), 3, 8, 3, 0.0);
            if (spot == null) {
                spot = player.position().add(0.0, 3.0, 0.0);
                log("  no clear hover spot beside player - hovering 3 above player");
            } else {
                log("  hover spot beside player at ({},{},{})",
                        round(spot.x), round(spot.y), round(spot.z));
            }
            ghast.teleportTo(spot.x, spot.y, spot.z);
            return;
        }

        // Towing: find a spot where both the boat and the ghast above it are clear. The ghast is
        // never placed independently or HappyGhastMixin would drag the boat.
        Vec3 boatSpot = findClearBoatSpot(level, ghast, boat, player.position());
        if (boatSpot == null) {
            boatSpot = player.position();
            log("  no clear boat+ghast spot beside player - boat placed on player position");
        } else {
            log("  boat spot beside player at ({},{},{})",
                    round(boatSpot.x), round(boatSpot.y), round(boatSpot.z));
        }

        // Boat first (its passengers ride along), then the ghast above it.
        boat.teleportTo(boatSpot.x, boatSpot.y, boatSpot.z);
        ghast.teleportTo(boatSpot.x, boatSpot.y + GHAST_HOVER_HEIGHT, boatSpot.z);
        log("  boat passengers={} ghast riders={}", boat.getPassengers().size(),
                ghast.getPassengers().size());
    }

    private static HouseboatEntity getLeashedBoat(HappyGhast ghast) {
        for (Leashable l : Leashable.leashableLeashedTo(ghast)) {
            if (l instanceof HouseboatEntity houseboat) return houseboat;
        }
        return null;
    }

    private static Vec3 findClearBoatSpot(ServerLevel level, HappyGhast ghast,
                                          HouseboatEntity boat, Vec3 origin) {
        AABB boatBox = boat.getBoundingBox();
        AABB ghastBox = ghast.getBoundingBox();
        Vec3 boatCur = boat.position();
        Vec3 ghastCur = ghast.position();

        for (int r = 4; r <= 10; r++) {
            for (int k = 0; k < 8; k++) {
                double ang = k * (Math.PI / 4.0);
                double px = origin.x + Math.round(Math.cos(ang) * r);
                double pz = origin.z + Math.round(Math.sin(ang) * r);
                for (int dy = 0; dy <= 2; dy++) {
                    double py = origin.y + dy;
                    AABB b = boatBox.move(px - boatCur.x, py - boatCur.y, pz - boatCur.z);
                    if (!level.noCollision(boat, b)) continue;
                    AABB g = ghastBox.move(px - ghastCur.x,
                            py + GHAST_HOVER_HEIGHT - ghastCur.y, pz - ghastCur.z);
                    if (!level.noCollision(ghast, g)) continue;
                    return new Vec3(px, py, pz);
                }
            }
        }
        return null;
    }

    /** Ring search for a collision-free position for a single entity. */
    private static Vec3 findClearSpot(ServerLevel level, Entity entity, Vec3 origin,
                                      int minR, int maxR, int maxUp, double yBase) {
        AABB box = entity.getBoundingBox();
        Vec3 cur = entity.position();
        for (int r = minR; r <= maxR; r++) {
            for (int k = 0; k < 8; k++) {
                double ang = k * (Math.PI / 4.0);
                double px = origin.x + Math.round(Math.cos(ang) * r);
                double pz = origin.z + Math.round(Math.sin(ang) * r);
                for (int dy = 0; dy <= maxUp; dy++) {
                    double py = origin.y + yBase + dy;
                    AABB moved = box.move(px - cur.x, py - cur.y, pz - cur.z);
                    if (level.noCollision(entity, moved)) return new Vec3(px, py, pz);
                }
            }
        }
        return null;
    }

    private static Mob findNearestOwnedAnimal(ServerLevel level, Player player, Class<? extends Mob> type) {
        Mob nearest = null;
        double bestDistSq = Double.MAX_VALUE;
        for (Entity e : level.getAllEntities()) {
            if (!type.isInstance(e)) continue;
            Mob candidate = (Mob) e;
            // Camel.class also matches elephants; the camel horn must not summon those.
            if (type == Camel.class && candidate instanceof ElephantEntity) continue;
            if (!isOwnedByPlayer(candidate, player)) continue;
            double distSq = candidate.distanceToSqr(player);
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                nearest = candidate;
            }
        }
        return nearest;
    }

    private static boolean isOwnedByPlayer(Mob mob, Player player) {
        return player.getUUID().equals(ownerOf(mob));
    }

    private static UUID ownerOf(Mob mob) {
        if (TrapperWolves.isTrapperWolf(mob)) return null;
        if (mob instanceof TamableAnimal tamable) {
            return tamable.isTame() && tamable.getOwnerReference() != null ? tamable.getOwnerReference().getUUID() : null;
        }
        // Camels and elephants have no vanilla owner; camel-vs-elephant is split by the callers.
        if (mob instanceof Camel || mob instanceof Strider || mob instanceof HappyGhast) {
            return mob.getData(ModAttachments.MOUNT_OWNER.get()).orElse(null);
        }
        if (mob instanceof AbstractHorse horse) {
            return horse.isTamed() && horse.getOwnerReference() != null ? horse.getOwnerReference().getUUID() : null;
        }
        if (mob instanceof net.minecraft.world.entity.animal.nautilus.Nautilus nautilus) {
            return nautilus.isTame() && nautilus.getOwnerReference() != null ? nautilus.getOwnerReference().getUUID() : null;
        }
        return null;
    }

    private static void log(String msg, Object... args) {
        // if (DEBUG_LOGGING) TerrainLab.LOGGER.info("[HORN_SUMMON] " + msg, args);
    }

    private static double round(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
