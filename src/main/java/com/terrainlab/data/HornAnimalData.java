package com.terrainlab.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Last known state of every horn-summonable animal: owner, horn, dimension, position and a full
 * entity snapshot taken when its chunk unloads. Lets a horn reach animals in unloaded chunks and
 * rebuild ones that are gone.
 * <p>
 * A happy ghast and the houseboat it tows are one record until the lead is removed. When a copy
 * replaces a lost animal or boat, the copy gets a fresh UUID and the lost one's UUID is retired.
 * A retired UUID is removed on sight if it ever loads again. Copies never reuse a UUID, so a
 * retired UUID can never match a live animal or boat.
 */
public class HornAnimalData extends SavedData {

    public record Entry(UUID animal, UUID owner, String horn, String type,
                        ResourceKey<Level> dimension, double x, double y, double z, CompoundTag snapshot,
                        Optional<UUID> towedId, CompoundTag towed) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("animal").forGetter(Entry::animal),
                UUIDUtil.CODEC.fieldOf("owner").forGetter(Entry::owner),
                Codec.STRING.fieldOf("horn").forGetter(Entry::horn),
                Codec.STRING.fieldOf("type").forGetter(Entry::type),
                ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(Entry::dimension),
                Codec.DOUBLE.fieldOf("x").forGetter(Entry::x),
                Codec.DOUBLE.fieldOf("y").forGetter(Entry::y),
                Codec.DOUBLE.fieldOf("z").forGetter(Entry::z),
                CompoundTag.CODEC.optionalFieldOf("snapshot", new CompoundTag()).forGetter(Entry::snapshot),
                UUIDUtil.CODEC.optionalFieldOf("towed_id").forGetter(Entry::towedId),
                CompoundTag.CODEC.optionalFieldOf("towed", new CompoundTag()).forGetter(Entry::towed)
        ).apply(i, Entry::new));

        /** A ghast's towed houseboat, snapshotted with it; empty when nothing is towed. */
        public Entry withTowed(Optional<UUID> id, CompoundTag tag) {
            return new Entry(animal, owner, horn, type, dimension, x, y, z, snapshot, id, tag);
        }
    }

    public static final SavedDataType<HornAnimalData> TYPE = new SavedDataType<>(
            net.minecraft.resources.Identifier.fromNamespaceAndPath(com.terrainlab.TerrainLab.MODID, "horn_animals"),
            HornAnimalData::new,
            level -> RecordCodecBuilder.create(instance -> instance.group(
                    RecordCodecBuilder.point(level),
                    Entry.CODEC.listOf().fieldOf("animals")
                            .forGetter((HornAnimalData d) -> List.copyOf(d.entries.values())),
                    UUIDUtil.CODEC.listOf().fieldOf("retired")
                            .forGetter((HornAnimalData d) -> List.copyOf(d.retired)),
                    Codec.BOOL.optionalFieldOf("backfilled", false)
                            .forGetter((HornAnimalData d) -> d.scanVersion > 0),
                    Codec.INT.optionalFieldOf("scan_version", 0)
                            .forGetter((HornAnimalData d) -> d.scanVersion)
            ).apply(instance, (lvl, animals, retired, backfilled, scanVersion) -> {
                HornAnimalData data = new HornAnimalData(lvl);
                for (Entry e : animals) {
                    data.entries.put(e.animal(), e);
                }
                data.retired.addAll(retired);
                data.scanVersion = Math.max(scanVersion, backfilled ? 1 : 0);
                return data;
            }))
    );

    private final Map<UUID, Entry> entries = new HashMap<>();
    private final Set<UUID> retired = new HashSet<>();
    /** Version of the saved-animal scan this world has had (see HornAnimalBackfill). */
    private int scanVersion;

    public HornAnimalData() {
    }

    public HornAnimalData(ServerLevel level) {
        // level is unused; the constructor shape matches the SavedDataType factory.
    }

    public static HornAnimalData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public Entry get(UUID animal) {
        return entries.get(animal);
    }

    public void put(Entry entry) {
        entries.put(entry.animal(), entry);
        setDirty();
    }

    public void remove(UUID animal) {
        if (entries.remove(animal) != null) {
            setDirty();
        }
    }

    public List<Entry> entriesFor(UUID owner, String horn, ResourceKey<Level> dimension) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries.values()) {
            if (e.owner().equals(owner) && e.horn().equals(horn) && e.dimension().equals(dimension)) {
                out.add(e);
            }
        }
        return out;
    }

    /**
     * Swaps an entry for one whose animal and/or towed boat was rebuilt. Every UUID that changed is
     * retired; a UUID still in use is never retired.
     */
    public void replace(Entry old, Entry copy) {
        entries.remove(old.animal());
        entries.put(copy.animal(), copy);
        if (!old.animal().equals(copy.animal())) {
            retired.add(old.animal());
        }
        if (old.towedId().isPresent() && !old.towedId().equals(copy.towedId())) {
            retired.add(old.towedId().get());
        }
        setDirty();
    }

    /** Forgets a towed boat wherever it is recorded, e.g. once it is untied or destroyed. */
    public void clearTowed(UUID boat) {
        for (Entry e : List.copyOf(entries.values())) {
            if (e.towedId().isPresent() && e.towedId().get().equals(boat)) {
                entries.put(e.animal(), e.withTowed(Optional.empty(), new CompoundTag()));
                setDirty();
            }
        }
    }

    /** True for a lost animal or boat that has since been replaced, and never for one still registered. */
    public boolean isRetired(UUID id) {
        if (!retired.contains(id) || entries.containsKey(id)) return false;
        for (Entry e : entries.values()) {
            if (e.towedId().isPresent() && e.towedId().get().equals(id)) return false;
        }
        return true;
    }

    /** Drops every record held by {@code owner}. */
    public void removeOwnedBy(UUID owner) {
        if (entries.values().removeIf(e -> e.owner().equals(owner))) {
            setDirty();
        }
    }

    public int scanVersion() {
        return scanVersion;
    }

    public void markScanned(int version) {
        scanVersion = version;
        setDirty();
    }
}
