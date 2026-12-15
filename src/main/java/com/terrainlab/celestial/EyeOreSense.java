package com.terrainlab.celestial;

import com.terrainlab.network.EyeOreSyncPacket;
import com.terrainlab.registry.ModBlocks;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockItemTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Eye conduit ore vision.
 *
 * Each active Eye conduit keeps an index of the ores inside its whole range, rebuilt continuously a
 * batch of chunk sections at a time. A player in range is sent the nearest indexed ores whose line of
 * sight crosses at most WALL_LIMIT solid blocks; the client makes their specks glow (see EyeOreGlowClient).
 *
 * Ore marker entities from older versions are rejected when loaded from disk.
 */
public final class EyeOreSense {

    public static final int WALL_LIMIT = 10;

    /** Per-player cap per scan; nearest ores are considered first. */
    private static final int MAX_ORES_PER_PLAYER = 64;
    /** Line-of-sight checks per player scan, so distant buried ores cannot stall the tick. */
    private static final int MAX_SIGHT_CHECKS = 512;
    /** Block reads per conduit check (every 40 ticks); sections without ores in their palette are skipped free. */
    private static final int INDEX_BLOCK_BUDGET = 400_000;
    /** An index not refreshed for this long belongs to a conduit that went inactive or was removed. */
    private static final long INDEX_EXPIRY_TICKS = 200L;

    private static final Map<IndexKey, OreIndex> INDEXES = new HashMap<>();

    public static final String MARKER_TAG = "terrainlab_eye_ore_marker";

    /**
     * Ore tag -> glow colour (0xRRGGBB).
     * Entries are checked in order.
     */
    private static final Map<TagKey<Block>, Integer> ORE_COLOURS =
            new LinkedHashMap<>();

    static {
        ORE_COLOURS.put(
                BlockItemTags.DIAMOND_ORES.block(),
                0x5DECF5
        ); // Diamond: cyan

        ORE_COLOURS.put(
                BlockItemTags.EMERALD_ORES.block(),
                0x17DD62
        ); // Emerald: green

        ORE_COLOURS.put(
                BlockTags.GOLD_ORES,
                0xFCEE4B
        ); // Gold: bright yellow

        ORE_COLOURS.put(
                BlockTags.IRON_ORES,
                0xD8AF93
        ); // Iron: pale beige

        ORE_COLOURS.put(
                BlockItemTags.LAPIS_ORES.block(),
                0x345EC3
        ); // Lapis lazuli: blue

        ORE_COLOURS.put(
                BlockItemTags.REDSTONE_ORES.block(),
                0xFF2020
        ); // Redstone: red

        ORE_COLOURS.put(
                BlockTags.COPPER_ORES,
                0xFA8072
        ); // Copper: salmon pink

        ORE_COLOURS.put(
                BlockItemTags.COAL_ORES.block(),
                0x555555
        ); // Coal: dark grey
    }

    /**
     * Blocks without a suitable ore tag, matched directly.
     */
    private static final Map<Block, Integer> ORE_BLOCK_COLOURS =
            new LinkedHashMap<>();

    static {
        ORE_BLOCK_COLOURS.put(
                Blocks.NETHER_QUARTZ_ORE,
                0xEDE6DE
        ); // Nether quartz: off-white

        ORE_BLOCK_COLOURS.put(
                Blocks.ANCIENT_DEBRIS,
                0x8B5A4A
        ); // Ancient debris: brown

        ORE_BLOCK_COLOURS.put(
                Blocks.GILDED_BLACKSTONE,
                0xB89A32
        ); // Gilded blackstone: dirty yellow

        ORE_BLOCK_COLOURS.put(
                ModBlocks.MAGNETITE_ORE.get(),
                0xFF8000
        ); // Magnetite: orange
    }

    private EyeOreSense() {
    }

    /**
     * Advances this conduit's ore index by one batch of chunk sections. Called on the conduit's own
     * check cadence. Unloaded chunks are skipped, never loaded.
     */
    public static void indexConduit(ServerLevel level, BlockPos conduit, int radius) {
        long now = level.getGameTime();
        INDEXES.values().removeIf(index -> now - index.lastTouched > INDEX_EXPIRY_TICKS);

        IndexKey key = new IndexKey(level.dimension(), conduit.immutable());
        OreIndex index = INDEXES.computeIfAbsent(key, k -> new OreIndex(conduit.immutable(), radius));
        if (index.radius != radius) {
            index.reset(radius);
        }
        index.lastTouched = now;

        long radiusSq = (long) radius * radius;
        int budget = INDEX_BLOCK_BUDGET;
        int sections = index.sections.size();
        int visited = 0;

        while (budget > 0 && visited < sections) {
            long sectionKey = index.sections.getLong(index.cursor);
            index.cursor = (index.cursor + 1) % sections;
            visited++;
            budget -= scanSection(level, index, sectionKey, radiusSq);
        }
    }

    /** Rescans one chunk section into the index; returns the block reads it cost. */
    private static int scanSection(ServerLevel level, OreIndex index, long sectionKey, long radiusSq) {
        int sx = SectionPos.x(sectionKey);
        int sy = SectionPos.y(sectionKey);
        int sz = SectionPos.z(sectionKey);
        index.bySection.remove(sectionKey);

        LevelChunk chunk = level.getChunkSource().getChunkNow(sx, sz);
        if (chunk == null || sy < chunk.getMinSectionY() || sy > chunk.getMaxSectionY()) {
            return 1;
        }
        LevelChunkSection section = chunk.getSection(chunk.getSectionIndexFromSectionY(sy));
        if (section.hasOnlyAir() || !section.getStates().maybeHas(state -> colourFor(state) != null)) {
            return 1;
        }

        LongArrayList found = new LongArrayList();
        BlockPos centre = index.centre;
        int baseX = SectionPos.sectionToBlockCoord(sx);
        int baseY = SectionPos.sectionToBlockCoord(sy);
        int baseZ = SectionPos.sectionToBlockCoord(sz);
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    long dx = baseX + x - centre.getX();
                    long dy = baseY + y - centre.getY();
                    long dz = baseZ + z - centre.getZ();
                    if (dx * dx + dy * dy + dz * dz > radiusSq) {
                        continue;
                    }
                    if (colourFor(section.getBlockState(x, y, z)) != null) {
                        found.add(BlockPos.asLong(baseX + x, baseY + y, baseZ + z));
                    }
                }
            }
        }
        if (!found.isEmpty()) {
            index.bySection.put(sectionKey, found.toLongArray());
        }
        return 4096;
    }

    /**
     * Sends a player the ores to light up from every active Eye conduit whose range they are in.
     * Called every 10 ticks from CelestialEventHandler#onPlayerTick; the client lets the glow fade
     * once these stop arriving.
     */
    public static void scanForPlayer(
            ServerLevel level,
            ServerPlayer player,
            List<CelestialConduitRegistry.ConduitRecord> conduits
    ) {
        Vec3 eye = player.getEyePosition();
        BlockPos centre = BlockPos.containing(eye);

        // Candidates from every index covering the player, nearest first.
        LongOpenHashSet seen = new LongOpenHashSet();
        List<BlockPos> candidates = new ArrayList<>();
        for (CelestialConduitRegistry.ConduitRecord conduit : conduits) {
            OreIndex index = INDEXES.get(new IndexKey(level.dimension(), conduit.pos()));
            if (index == null) {
                continue;
            }
            for (long[] ores : index.bySection.values()) {
                for (long packed : ores) {
                    if (seen.add(packed)) {
                        candidates.add(BlockPos.of(packed));
                    }
                }
            }
        }

        candidates.sort(Comparator.comparingDouble(pos -> pos.distSqr(centre)));

        List<BlockPos> lit = new ArrayList<>();
        int blockedByWalls = 0;
        int checks = 0;

        for (BlockPos orePos : candidates) {
            if (lit.size() >= MAX_ORES_PER_PLAYER || checks >= MAX_SIGHT_CHECKS) {
                break;
            }
            // The index lags behind mining; skip ores that are gone.
            if (colourFor(level.getBlockState(orePos)) == null) {
                continue;
            }
            checks++;
            if (countSolidBlocksBetween(level, eye, Vec3.atCenterOf(orePos), orePos) > WALL_LIMIT) {
                blockedByWalls++;
                continue;
            }
            lit.add(orePos);
        }

        PacketDistributor.sendToPlayer(player, new EyeOreSyncPacket(lit));

        if (CelestialDebug.VERBOSE) {
            CelestialDebug.log(
                    "  EYE: {} at {} - {} indexed ore(s), {} hidden by >{} walls, {} lit",
                    player.getName().getString(),
                    centre,
                    candidates.size(),
                    blockedByWalls,
                    WALL_LIMIT,
                    lit.size()
            );
        }
    }

    private record IndexKey(ResourceKey<Level> dimension, BlockPos pos) {
    }

    private static final class OreIndex {
        final BlockPos centre;
        int radius;
        /** Chunk sections intersecting the range, nearest the conduit first. */
        final LongArrayList sections = new LongArrayList();
        final Long2ObjectOpenHashMap<long[]> bySection = new Long2ObjectOpenHashMap<>();
        int cursor;
        long lastTouched;

        OreIndex(BlockPos centre, int radius) {
            this.centre = centre;
            reset(radius);
        }

        void reset(int radius) {
            this.radius = radius;
            this.cursor = 0;
            this.bySection.clear();
            this.sections.clear();
            SectionPos origin = SectionPos.of(centre);
            int reach = SectionPos.blockToSectionCoord(radius) + 1;
            List<long[]> ordered = new ArrayList<>();
            for (int dx = -reach; dx <= reach; dx++) {
                for (int dy = -reach; dy <= reach; dy++) {
                    for (int dz = -reach; dz <= reach; dz++) {
                        ordered.add(new long[] {
                                SectionPos.asLong(origin.x() + dx, origin.y() + dy, origin.z() + dz),
                                (long) dx * dx + (long) dy * dy + (long) dz * dz});
                    }
                }
            }
            ordered.sort(Comparator.comparingLong(entry -> entry[1]));
            for (long[] entry : ordered) {
                this.sections.add(entry[0]);
            }
        }
    }

    /**
     * Rejects tagged markers loaded back from disk.
     */
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        Entity entity = event.getEntity();

        if (event.loadedFromDisk()
                && entity.entityTags().contains(MARKER_TAG))
        {
            event.setCanceled(true);

            if (CelestialDebug.VERBOSE) {
                CelestialDebug.log(
                        "EYE: dropped stale ore marker loaded from disk at {}",
                        entity.blockPosition()
                );
            }
        }
    }

    private static Integer colourFor(BlockState state) {
        for (Map.Entry<TagKey<Block>, Integer> entry
                : ORE_COLOURS.entrySet()) {

            if (state.is(entry.getKey())) {
                return entry.getValue();
            }
        }

        return ORE_BLOCK_COLOURS.get(state.getBlock());
    }

    /**
     * Approximate line march with roughly half-block sampling.
     * Counts distinct solid blocks between the endpoints, excluding
     * the target ore. Stops once WALL_LIMIT is exceeded.
     */
    private static int countSolidBlocksBetween(
            ServerLevel level,
            Vec3 from,
            Vec3 to,
            BlockPos target
    ) {
        double dist = from.distanceTo(to);

        int steps = Math.max(
                1,
                (int) Math.ceil(dist * 2.0)
        );

        BlockPos lastPos = null;
        int solidCount = 0;

        for (int i = 1; i < steps; i++) {
            Vec3 point = from.lerp(to, (double) i / steps);
            BlockPos sample = BlockPos.containing(point);

            if (sample.equals(lastPos) || sample.equals(target)) {
                continue;
            }

            lastPos = sample;

            if (!level.getBlockState(sample)
                    .getCollisionShape(level, sample).isEmpty()) {

                solidCount++;

                if (solidCount > WALL_LIMIT) {
                    return solidCount;
                }
            }
        }

        return solidCount;
    }
}