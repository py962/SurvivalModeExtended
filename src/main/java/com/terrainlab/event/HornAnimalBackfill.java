package com.terrainlab.event;

import com.terrainlab.TerrainLab;
import com.terrainlab.data.HornAnimalData;
import com.terrainlab.pet.TrapperWolves;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

/**
 * Scan of a world's saved entity files, so goat horns also reach animals that were tamed or saddled
 * before HornAnimalData existed, or were recorded where they no longer are, and haven't loaded since.
 * Runs once per world for each {@link #SCAN_VERSION}, off the server thread; results are applied on
 * the server thread and skip animals that are loaded.
 */
@EventBusSubscriber(modid = TerrainLab.MODID)
public final class HornAnimalBackfill {

    private static final Map<String, String> HORN_BY_TYPE = Map.of(
            "minecraft:wolf", "ponder_goat_horn",
            "minecraft:camel", "sing_goat_horn",
            "minecraft:donkey", "seek_goat_horn",
            "minecraft:horse", "feel_goat_horn",
            "terrainlab:elephant", "admire_goat_horn",
            "minecraft:nautilus", "call_goat_horn",
            "minecraft:happy_ghast", "yearn_goat_horn",
            "minecraft:strider", "dream_goat_horn"
    );

    /** Types owned through the MOUNT_OWNER attachment rather than a vanilla owner. */
    private static final List<String> MOUNT_OWNED = List.of(
            "minecraft:camel", "terrainlab:elephant", "minecraft:strider", "minecraft:happy_ghast");

    /** Raised to scan every world again. 2: records went stale while chunk hiding wasn't recorded. */
    private static final int SCAN_VERSION = 2;

    private record Towed(UUID boat, UUID holder, CompoundTag tag) {}

    private HornAnimalBackfill() {
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        if (HornAnimalData.get(server.overworld()).scanVersion() >= SCAN_VERSION) return;

        Path root = server.getWorldPath(LevelResource.ROOT);
        List<ResourceKey<Level>> dimensions = new ArrayList<>(server.levelKeys());
        Thread thread = new Thread(() -> {
            List<HornAnimalData.Entry> found = new ArrayList<>();
            List<Towed> towed = new ArrayList<>();
            Set<UUID> boats = new HashSet<>();
            for (ResourceKey<Level> dimension : dimensions) {
                Path folder = DimensionType.getStorageFolder(dimension, root).resolve("entities");
                if (!Files.isDirectory(folder)) continue;
                try (Stream<Path> files = Files.list(folder)) {
                    files.filter(f -> f.getFileName().toString().endsWith(".mca"))
                            .forEach(f -> scanRegion(f, dimension, found, towed, boats));
                } catch (Exception e) {
                    TerrainLab.LOGGER.warn("[HORN_BACKFILL] could not list {}: {}", folder, e.toString());
                }
            }
            server.execute(() -> apply(server, found, towed, boats));
        }, "TerrainLab horn backfill");
        thread.setDaemon(true);
        thread.start();
    }

    private static void apply(MinecraftServer server, List<HornAnimalData.Entry> found, List<Towed> towed,
                              Set<UUID> boats) {
        HornAnimalData data = HornAnimalData.get(server.overworld());
        // Trappers Lodge wolves recorded by the first scan.
        data.removeOwnedBy(TrapperWolves.LODGE_TEMPLATE_OWNER);
        Map<UUID, Towed> towedByHolder = new HashMap<>();
        for (Towed t : towed) {
            towedByHolder.put(t.holder(), t);
        }
        int added = 0;
        for (HornAnimalData.Entry entry : found) {
            if (data.isRetired(entry.animal()) || isLoaded(server, entry.animal())) continue;
            HornAnimalData.Entry old = data.get(entry.animal());
            Towed t = towedByHolder.get(entry.animal());
            HornAnimalData.Entry updated = entry;
            if (t != null) {
                updated = entry.withTowed(Optional.of(t.boat()), t.tag());
            } else if (old != null && old.towedId().isPresent() && !boats.contains(old.towedId().get())) {
                // The towed boat isn't in the saved files, so its last record is kept.
                updated = entry.withTowed(old.towedId(), old.towed());
            }
            data.put(updated);
            added++;
        }
        data.markScanned(SCAN_VERSION);
        TerrainLab.LOGGER.info("[HORN_BACKFILL] recorded {} saved animals for goat horns", added);
    }

    private static boolean isLoaded(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(id) != null) return true;
        }
        return false;
    }

    private static void scanRegion(Path file, ResourceKey<Level> dimension,
                                   List<HornAnimalData.Entry> found, List<Towed> towed, Set<UUID> boats) {
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(file);
        } catch (Exception e) {
            return;
        }
        if (bytes.length < 4096) return;
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        for (int i = 0; i < 1024; i++) {
            int sector = (buffer.getInt(i * 4) >>> 8) & 0xFFFFFF;
            int start = sector * 4096;
            if (sector == 0 || start + 5 > bytes.length) continue;
            int length = buffer.getInt(start);
            int compression = bytes[start + 4];
            if (length <= 1 || start + 4 + length > bytes.length) continue;
            try (InputStream raw = new ByteArrayInputStream(bytes, start + 5, length - 1)) {
                InputStream in = switch (compression) {
                    case 1 -> new GZIPInputStream(raw);
                    case 2 -> new InflaterInputStream(raw);
                    case 3 -> raw;
                    default -> null; // external (oversized) or LZ4 chunks are skipped
                };
                if (in == null) continue;
                CompoundTag chunk = NbtIo.read(new DataInputStream(new BufferedInputStream(in)));
                ListTag entities = chunk.getListOrEmpty("Entities");
                for (int k = 0; k < entities.size(); k++) {
                    readEntity(entities.getCompoundOrEmpty(k), dimension, found, towed, boats);
                }
            } catch (Exception e) {
                // A chunk being written as we read it; the live recording covers it once it loads.
            }
        }
    }

    private static void readEntity(CompoundTag tag, ResourceKey<Level> dimension,
                                   List<HornAnimalData.Entry> found, List<Towed> towed, Set<UUID> boats) {
        String type = tag.getStringOr("id", "");
        Optional<UUID> uuid = tag.read("UUID", UUIDUtil.CODEC);
        if (uuid.isEmpty()) return;

        if (type.startsWith(TerrainLab.MODID + ":") && type.contains("houseboat")) {
            boats.add(uuid.get());
            tag.getCompoundOrEmpty("leash").read("UUID", UUIDUtil.CODEC)
                    .ifPresent(holder -> towed.add(new Towed(uuid.get(), holder, tag.copy())));
            return;
        }

        String horn = HORN_BY_TYPE.get(type);
        if (horn == null) return;
        Optional<UUID> owner;
        if (MOUNT_OWNED.contains(type)) {
            owner = tag.getCompoundOrEmpty("neoforge:attachments").getCompoundOrEmpty("terrainlab:mount_owner")
                    .read("mount_owner", UUIDUtil.CODEC);
        } else if (type.equals("minecraft:horse") || type.equals("minecraft:donkey")) {
            owner = tag.getBooleanOr("Tame", false) ? tag.read("Owner", UUIDUtil.CODEC) : Optional.empty();
        } else {
            owner = tag.read("Owner", UUIDUtil.CODEC);
            if (type.equals("minecraft:wolf") && isTrapperWolf(tag, owner)) return;
        }
        if (owner.isEmpty()) return;

        ListTag pos = tag.getListOrEmpty("Pos");
        found.add(new HornAnimalData.Entry(uuid.get(), owner.get(), horn, type, dimension,
                pos.getDoubleOr(0, 0.0), pos.getDoubleOr(1, 0.0), pos.getDoubleOr(2, 0.0),
                tag.copy(), Optional.empty(), new CompoundTag()));
    }

    private static boolean isTrapperWolf(CompoundTag tag, Optional<UUID> owner) {
        return owner.filter(TrapperWolves.LODGE_TEMPLATE_OWNER::equals).isPresent()
                || tag.getCompoundOrEmpty("neoforge:attachments").getCompoundOrEmpty("terrainlab:trapper_wolf")
                        .getBooleanOr("trapper_wolf", false);
    }
}
