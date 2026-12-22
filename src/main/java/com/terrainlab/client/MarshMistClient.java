
package com.terrainlab.client;

import com.terrainlab.TerrainLab;
import com.terrainlab.registry.ModBiomeSets;
import com.terrainlab.season.SolarTime;
import com.terrainlab.weather.Sandstorm;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

@EventBusSubscriber(modid = TerrainLab.MODID, value = Dist.CLIENT)
public final class MarshMistClient {

    // Pale grey-green mist colour.
    private static final float[] MIST_COLOUR = {
            0.76F, 0.80F, 0.78F
    };

    // Keeps the mist from becoming too dark at night.
    private static final float MIN_MIST_LIGHT = 1.0F;

    // Fog distances at full mist strength.
    private static final float MIST_START = 24.0F;
    private static final float MIST_END = 80.0F;

    // Absolute world-height range for drifting mist particles.
    private static final double CLOUD_MIN_Y = 55.0;
    private static final double CLOUD_MAX_Y = 70.0;

    // Drifting mist cloud settings.
    private static final float CLOUDS_PER_TICK = 2.5F;
    private static final double CLOUD_SPREAD = 100.0;
    private static final double CLOUD_MIN_HEIGHT = 0.05;
    private static final double CLOUD_MAX_HEIGHT = 1.0;
    // With shader packs: more wisps over a wider area, since vanilla fog is gone.
    private static final float SHADER_DENSITY = 1.5F;
    private static final double SHADER_SPREAD = 130.0;

    private static final double CLOUD_SPEED = 0.01;

    // Atmospheric mist fades out as the player looks upwards.
    private static final float FADE_START_PITCH = 45.0F;
    private static final float FADE_END_PITCH = 90.0F;

    // Atmospheric mist fades out between these absolute world heights.
    private static final float MIST_FADE_START_Y = 70.0F;
    private static final float MIST_CUTOFF_Y = 75.0F;

    // Night-time mist window:
    // {fade-in start, full strength, fade-out start, fade-out end}.
    private static final long[] NIGHT = {
            10200L, 11600L, 800L, 2800L
    };

    private static final int SAMPLE_INTERVAL = 10;
    private static final int SAMPLE_RADIUS = 2;
    private static final int SAMPLE_SPACING = 8;

    private static float biomeTarget = 0.0F;
    private static float biomeFraction = 0.0F;
    private static float exposure = 1.0F;
    private static float timeFactor = 0.0F;
    private static float heightFactor = 1.0F;
    private static float gazeFactor = 1.0F;

    private static long lastGazeNanos;

    private static boolean shaders;
    private static java.lang.reflect.Method shaderCheck;
    private static Object irisApi;
    private static boolean irisLookedUp;

    /**
     * True while an Iris shader pack is active. Shaders replace vanilla fog, so the
     * drifting mist has to carry more of the effect.
     */
    public static boolean shadersActive() {
        return shaders;
    }

    private static void refreshShaders() {
        if (!irisLookedUp) {
            irisLookedUp = true;

            try {
                Class<?> apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                irisApi = apiClass.getMethod("getInstance").invoke(null);
                shaderCheck = apiClass.getMethod("isShaderPackInUse");
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                // Iris is not installed.
            }
        }

        if (shaderCheck == null) {
            shaders = false;
            return;
        }

        try {
            shaders = (Boolean) shaderCheck.invoke(irisApi);
        } catch (ReflectiveOperationException | RuntimeException e) {
            shaders = false;
        }
    }

    private MarshMistClient() {
    }

    /**
     * Atmospheric mist strength at the camera, before gaze direction
     * is applied.
     */
    public static float strength() {
        return biomeFraction
                * timeFactor
                * Mth.lerp(exposure, 0.25F, 1.0F)
                * heightFactor;
    }

    /**
     * Mist stays at full strength until the view is 45 degrees above
     * the horizon, then fades to zero when looking straight up.
     *
     * The transition is eased to avoid flickering.
     */
    private static float gaze(float pitchDegrees) {
        float target = 1.0F - smoothstep(
                (Math.max(0.0F, -pitchDegrees) - FADE_START_PITCH)
                        / (FADE_END_PITCH - FADE_START_PITCH)
        );

        long now = System.nanoTime();

        float dt = lastGazeNanos == 0L
                ? 1.0F
                : Math.min(
                (now - lastGazeNanos) / 1.0E9F,
                1.0F
        );

        lastGazeNanos = now;

        gazeFactor += (target - gazeFactor)
                * Math.min(1.0F, dt * 8.0F);

        return gazeFactor;
    }

    /**
     * Smooth interpolation from 0 to 1.
     */
    private static float smoothstep(float x) {
        float t = Mth.clamp(x, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        Player player = minecraft.player;

        if (level == null || player == null) {
            biomeTarget = 0.0F;
            biomeFraction = 0.0F;
            exposure = 1.0F;
            timeFactor = 0.0F;
            heightFactor = 1.0F;
            gazeFactor = 1.0F;
            lastGazeNanos = 0L;
            return;
        }

        if (minecraft.isPaused()) {
            return;
        }

        if (level.getGameTime() % 20 == 0) {
            refreshShaders();
        }

        boolean overworld = level.dimension() == Level.OVERWORLD;

        if (!overworld) {
            biomeTarget = 0.0F;
        } else if (level.getGameTime() % SAMPLE_INTERVAL == 0) {
            biomeTarget = sampleMarsh(level, player.blockPosition());
        }

        BlockPos eye = BlockPos.containing(player.getEyePosition());

        // Determine exposure to the sky.
        float exposureTarget;

        if (level.canSeeSky(eye)) {
            exposureTarget = 1.0F;
        } else {
            float sky = level.getBrightness(LightLayer.SKY, eye) / 15.0F;
            exposureTarget = 0.6F * sky * sky;
        }

        // Fade atmospheric mist according to absolute world Y.
        // Full strength at and below Y=70.
        // Smoothly fades out between Y=70 and Y=75.
        // No atmospheric mist at or above Y=75.
        float height = (float) player.getEyeY();

        float heightTarget = 1.0F - smoothstep(
                (height - MIST_FADE_START_Y)
                        / (MIST_CUTOFF_Y - MIST_FADE_START_Y)
        );

        // Smooth biome, height and exposure changes.
        biomeFraction += (biomeTarget - biomeFraction) * 0.05F;
        heightFactor += (heightTarget - heightFactor) * 0.1F;
        exposure += (exposureTarget - exposure) * 0.1F;

        // Ease timeFactor toward the current solar-time factor.
        float timeTarget = overworld
                ? timeOfDayFactor(SolarTime.solarTimeOfDay(level))
                : 0.0F;

        timeFactor += (timeTarget - timeFactor) * 0.05F;

        // Ground-level particles are independent of player altitude.
        spawnClouds(level, player);
    }

    /**
     * Spawns drifting mist particles around nearby marsh terrain.
     *
     * Particles can spawn regardless of the player's altitude, but
     * their absolute world Y must be between CLOUD_MIN_Y and CLOUD_MAX_Y.
     */
    private static void spawnClouds(ClientLevel level, Player player) {
        float expected = biomeFraction * timeFactor * CLOUDS_PER_TICK
                * (shaders ? SHADER_DENSITY : 1.0F);

        if (expected <= 0.01F) {
            return;
        }

        RandomSource random = level.getRandom();

        int count = (int) expected
                + (random.nextFloat() < expected - (int) expected ? 1 : 0);

        Vec3 wind = Sandstorm.windDirection(level.getGameTime());

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        double spread = shaders ? SHADER_SPREAD : CLOUD_SPREAD;

        for (int i = 0; i < count; i++) {
            // Choose a random horizontal position within 64 blocks
            // of the player.
            double x = player.getX()
                    + (random.nextDouble() * 2.0 - 1.0) * spread;

            double z = player.getZ()
                    + (random.nextDouble() * 2.0 - 1.0) * spread;

            pos.set(x, player.getY(), z);

            // Find the terrain surface at this horizontal position.
            int surface = level.getHeight(
                    Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    pos.getX(),
                    pos.getZ()
            );

            pos.setY(surface);

            // Only spawn particles in marsh, frozen marsh or swamp biomes.
            var biome = level.getBiome(pos);

            if (!biome.is(ModBiomeSets.MARSH)
                    && !biome.is(ModBiomeSets.FROZEN_MARSH)
                    && !biome.is(Biomes.SWAMP)) {
                continue;
            }

            // Keep particles close to the terrain surface.
            // Mist forms over open water and ice, then drifts over low ground.
            pos.setY(surface - 1);
            var below = level.getBlockState(pos);

            if (!below.getFluidState().is(net.minecraft.tags.FluidTags.WATER)
                    && !below.is(net.minecraft.tags.BlockTags.ICE)) {
                continue;
            }

            double y = surface + CLOUD_MIN_HEIGHT
                    + random.nextDouble() * (CLOUD_MAX_HEIGHT - CLOUD_MIN_HEIGHT);

            // Enforce the absolute world-height range.
            if (y < CLOUD_MIN_Y || y > CLOUD_MAX_Y) {
                continue;
            }

            // Apply a small variation to the wind-driven movement speed.
            double v = CLOUD_SPEED * (0.7 + random.nextDouble() * 0.6);

            level.addParticle(
                    com.terrainlab.registry.ModParticles.MARSH_MIST.get(),
                    true,
                    false,
                    x,
                    y,
                    z,
                    wind.x * v,
                    0.0,
                    wind.z * v
            );
        }
    }

    /**
     * Samples the surrounding area to determine how much of it
     * consists of marsh, frozen marsh or swamp.
     */
    private static float sampleMarsh(ClientLevel level, BlockPos centre) {
        int marsh = 0;
        int total = 0;

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int dx = -SAMPLE_RADIUS; dx <= SAMPLE_RADIUS; dx++) {
            for (int dz = -SAMPLE_RADIUS; dz <= SAMPLE_RADIUS; dz++) {
                pos.set(
                        centre.getX() + dx * SAMPLE_SPACING,
                        centre.getY(),
                        centre.getZ() + dz * SAMPLE_SPACING
                );

                total++;

                var biome = level.getBiome(pos);

                if (biome.is(ModBiomeSets.MARSH)
                        || biome.is(ModBiomeSets.FROZEN_MARSH)
                        || biome.is(Biomes.SWAMP)) {
                    marsh++;
                }
            }
        }

        return marsh / (float) total;
    }

    /**
     * Returns the mist curve for the time of day.
     * Mist builds before dusk, remains at full strength overnight,
     * and fades through the morning.
     */
    static float timeOfDayFactor(long solarTime) {
        return window(solarTime, NIGHT);
    }

    /**
     * Smooth trapezoid over a window that may wrap past 24000.
     */
    private static float window(long t, long[] w) {
        long base = w[0];
        long rise = Math.floorMod(w[1] - base, 24000L);
        long fullEnd = Math.floorMod(w[2] - base, 24000L);
        long fall = Math.floorMod(w[3] - base, 24000L);
        long u = Math.floorMod(t - base, 24000L);

        float linear;

        if (u < rise) {
            linear = u / (float) rise;
        } else if (u < fullEnd) {
            linear = 1.0F;
        } else if (u < fall) {
            linear = 1.0F - (u - fullEnd) / (float) (fall - fullEnd);
        } else {
            return 0.0F;
        }

        return linear * linear * (3.0F - 2.0F * linear);
    }

    @SubscribeEvent
    static void onRenderFog(ViewportEvent.RenderFog event) {
        if (event.getType() != FogType.ATMOSPHERIC) {
            return;
        }

        float k = strength() * gaze(event.getCamera().xRot());

        if (k <= 0.001F) {
            return;
        }

        var fog = event.getFogData();

        // Never loosen fog already tightened by another effect.
        fog.environmentalEnd = Math.min(
                fog.environmentalEnd,
                Mth.lerp(k, fog.environmentalEnd, MIST_END)
        );

        fog.environmentalStart = Math.min(
                fog.environmentalStart,
                Mth.lerp(k, fog.environmentalStart, MIST_START)
        );

        // Clouds soften slightly while remaining visible.
        fog.cloudEnd = Math.min(
                fog.cloudEnd,
                Mth.lerp(
                        k * 0.5F,
                        fog.cloudEnd,
                        MIST_END * 2.0F
                )
        );
    }

    @SubscribeEvent
    static void onFogColour(ViewportEvent.ComputeFogColor event) {
        if (event.getCamera().getFluidInCamera() != FogType.NONE) {
            return;
        }

        float k = strength() * gazeFactor * 0.6F;

        if (k <= 0.001F) {
            return;
        }

        float r = event.getRed();
        float g = event.getGreen();
        float b = event.getBlue();

        // Brightens on the brightest days but never dims below
        // its daytime colour.
        float light = Mth.clamp(
                (0.299F * r + 0.587F * g + 0.114F * b) / 0.55F,
                MIN_MIST_LIGHT,
                1.1F
        );

        event.setRed(Mth.clamp(
                Mth.lerp(k, r, MIST_COLOUR[0] * light),
                0.0F,
                1.0F
        ));

        event.setGreen(Mth.clamp(
                Mth.lerp(k, g, MIST_COLOUR[1] * light),
                0.0F,
                1.0F
        ));

        event.setBlue(Mth.clamp(
                Mth.lerp(k, b, MIST_COLOUR[2] * light),
                0.0F,
                1.0F
        ));
    }
}
