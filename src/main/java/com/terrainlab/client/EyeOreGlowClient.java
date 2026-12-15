package com.terrainlab.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.terrainlab.TerrainLab;
import com.terrainlab.registry.ModBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Eye conduit ore vision, client side. The ores the server sends (see EyeOreSense) have their
 * specks drawn full-bright: once through walls at {@link #HIDDEN_ALPHA}, and again at full
 * strength where the ore itself is in view. Specks are the texels of the ore texture that differ
 * from its host stone's; an ore with no host (ancient debris) glows whole.
 */
@EventBusSubscriber(modid = TerrainLab.MODID, value = Dist.CLIENT)
public final class EyeOreGlowClient {

    private static final float HIDDEN_ALPHA = 0.75F;
    // Ticks without an update before the glow starts to fade, and how long the fade takes.
    private static final int HOLD_TICKS = 15;
    private static final int FADE_OUT_TICKS = 20;
    private static final int FADE_IN_TICKS = 10;
    // Slow brightness swell between PULSE_MIN and 1.
    private static final float PULSE_MIN = 0.9F;
    private static final float PULSE_PERIOD_TICKS = 60.0F;
    // Summed RGB difference above which a texel counts as ore rather than host stone.
    private static final int SPECK_THRESHOLD = 60;
    // Above this share of differing texels the texture isn't drawn on the host; glow it whole.
    private static final float WHOLE_BLOCK_SHARE = 0.7F;
    private static final float LIFT = 0.003F;
    private static final int FULL_BRIGHT = 0xF000F0;

    private static final Map<BlockPos, Long> ORES = new HashMap<>();
    private static final Map<TextureAtlasSprite, Mask> MASKS = new IdentityHashMap<>();
    private static ClientLevel trackedLevel;
    private static long lastUpdate;

    private record Mask(int width, int height, boolean[] texels) {
    }

    private EyeOreGlowClient() {
    }

    public static void receive(List<BlockPos> ores) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        checkLevel(level);
        long now = level.getGameTime();
        Map<BlockPos, Long> next = new HashMap<>();
        for (BlockPos pos : ores) {
            next.put(pos, ORES.getOrDefault(pos, now));
        }
        ORES.clear();
        ORES.putAll(next);
        lastUpdate = now;
    }

    private static void checkLevel(ClientLevel level) {
        if (level != trackedLevel) {
            trackedLevel = level;
            ORES.clear();
            MASKS.clear();
        }
    }

    @SubscribeEvent
    static void onRenderLevel(RenderLevelStageEvent.AfterTranslucentBlocks event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || ORES.isEmpty()) {
            return;
        }
        checkLevel(level);
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float time = level.getGameTime() + partial;
        float since = time - lastUpdate;
        float fade = since <= HOLD_TICKS ? 1.0F : 1.0F - (since - HOLD_TICKS) / FADE_OUT_TICKS;
        if (fade <= 0.0F) {
            ORES.clear();
            return;
        }
        float pulse = PULSE_MIN + (1.0F - PULSE_MIN)
                * (0.5F + 0.5F * Mth.sin(time * Mth.TWO_PI / PULSE_PERIOD_TICKS));
        Vec3 camera = event.getLevelRenderState().cameraRenderState.pos;

        TextureAtlasSprite any = particleSprite(Blocks.STONE.defaultBlockState());
        PoseStack.Pose pose = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        var hidden = RenderTypes.textSeeThrough(any.atlasLocation());
        draw(level, pose, buffers.getBuffer(hidden), camera, time, fade * HIDDEN_ALPHA, pulse, false);
        buffers.endBatch(hidden);
        var inView = RenderTypes.text(any.atlasLocation());
        draw(level, pose, buffers.getBuffer(inView), camera, time, fade, pulse, true);
        buffers.endBatch(inView);
    }

    private static void draw(ClientLevel level, PoseStack.Pose pose, VertexConsumer consumer, Vec3 camera,
                             float time, float alpha, float pulse, boolean inView) {
        for (Map.Entry<BlockPos, Long> entry : ORES.entrySet()) {
            BlockPos pos = entry.getKey();
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            TextureAtlasSprite sprite = particleSprite(state);
            Mask mask = MASKS.computeIfAbsent(sprite, s -> buildMask(s, hostSprite(state)));
            float a = alpha * Mth.clamp((time - entry.getValue()) / FADE_IN_TICKS, 0.0F, 1.0F);
            float x = (float) (pos.getX() - camera.x);
            float y = (float) (pos.getY() - camera.y);
            float z = (float) (pos.getZ() - camera.z);

            for (Direction face : Direction.values()) {
                // Only faces turned towards the camera.
                float toFace = face.getStepX() * (x + 0.5F + face.getStepX() * 0.5F)
                        + face.getStepY() * (y + 0.5F + face.getStepY() * 0.5F)
                        + face.getStepZ() * (z + 0.5F + face.getStepZ() * 0.5F);
                if (toFace >= 0.0F) {
                    continue;
                }
                // A covered face can't be in view.
                if (inView && level.getBlockState(pos.relative(face)).isSolidRender()) {
                    continue;
                }
                drawFace(pose, consumer, sprite, mask, face, x, y, z, pulse, a);
            }
        }
    }

    private static void drawFace(PoseStack.Pose pose, VertexConsumer consumer, TextureAtlasSprite sprite,
                                 Mask mask, Direction face, float x, float y, float z, float shade, float alpha) {
        int w = mask.width();
        int h = mask.height();
        for (int j = 0; j < h; j++) {
            for (int i = 0; i < w; i++) {
                if (!mask.texels()[j * w + i]) {
                    continue;
                }
                float a0 = i / (float) w;
                float a1 = (i + 1) / (float) w;
                float b0 = j / (float) h;
                float b1 = (j + 1) / (float) h;
                float u0 = sprite.getU(a0);
                float u1 = sprite.getU(a1);
                float v0 = sprite.getV(b0);
                float v1 = sprite.getV(b1);
                vertex(pose, consumer, face, x, y, z, a0, b0, u0, v0, shade, alpha);
                vertex(pose, consumer, face, x, y, z, a0, b1, u0, v1, shade, alpha);
                vertex(pose, consumer, face, x, y, z, a1, b1, u1, v1, shade, alpha);
                vertex(pose, consumer, face, x, y, z, a1, b0, u1, v0, shade, alpha);
            }
        }
    }

    /** Face texture position (a, b) on a full cube, matching vanilla's default face UVs. */
    private static void vertex(PoseStack.Pose pose, VertexConsumer consumer, Direction face,
                               float x, float y, float z, float a, float b, float u, float v,
                               float shade, float alpha) {
        float px;
        float py;
        float pz;
        switch (face) {
            case UP -> { px = a; py = 1.0F + LIFT; pz = b; }
            case DOWN -> { px = a; py = -LIFT; pz = 1.0F - b; }
            case NORTH -> { px = 1.0F - a; py = 1.0F - b; pz = -LIFT; }
            case SOUTH -> { px = a; py = 1.0F - b; pz = 1.0F + LIFT; }
            case WEST -> { px = -LIFT; py = 1.0F - b; pz = a; }
            default -> { px = 1.0F + LIFT; py = 1.0F - b; pz = 1.0F - a; }
        }
        consumer.addVertex(pose, x + px, y + py, z + pz)
                .setColor(shade, shade, shade, alpha)
                .setUv(u, v)
                .setLight(FULL_BRIGHT);
    }

    private static TextureAtlasSprite particleSprite(BlockState state) {
        return Minecraft.getInstance().getModelManager().getBlockModelShaper().getParticleIcon(state);
    }

    /** The stone an ore's texture is drawn on, or null to glow the whole block. */
    private static TextureAtlasSprite hostSprite(BlockState ore) {
        Block block = ore.getBlock();
        if (block == Blocks.ANCIENT_DEBRIS) {
            return null;
        }
        Block host;
        String path = BuiltInRegistries.BLOCK.getKey(block).getPath();
        if (block == Blocks.GILDED_BLACKSTONE) {
            host = Blocks.BLACKSTONE;
        } else if (path.startsWith("nether_")) {
            host = Blocks.NETHERRACK;
        } else if (path.startsWith("deepslate") || block == ModBlocks.MAGNETITE_ORE.get()) {
            host = Blocks.DEEPSLATE;
        } else {
            host = Blocks.STONE;
        }
        return particleSprite(host.defaultBlockState());
    }

    private static Mask buildMask(TextureAtlasSprite ore, TextureAtlasSprite host) {
        int w = ore.contents().width();
        int h = ore.contents().height();
        boolean[] texels = new boolean[w * h];
        NativeImage oreImage = ore.contents().getOriginalImage();
        NativeImage hostImage = host == null ? null : host.contents().getOriginalImage();
        int hw = host == null ? 1 : host.contents().width();
        int hh = host == null ? 1 : host.contents().height();
        int opaque = 0;
        int specks = 0;

        for (int j = 0; j < h; j++) {
            for (int i = 0; i < w; i++) {
                int p = oreImage.getPixel(i, j);
                if ((p >>> 24) < 128) {
                    continue;
                }
                opaque++;
                boolean speck = hostImage == null
                        || colourDifference(p, hostImage.getPixel(i * hw / w, j * hh / h)) > SPECK_THRESHOLD;
                if (speck) {
                    texels[j * w + i] = true;
                    specks++;
                }
            }
        }

        if (hostImage != null && specks > opaque * WHOLE_BLOCK_SHARE) {
            for (int j = 0; j < h; j++) {
                for (int i = 0; i < w; i++) {
                    texels[j * w + i] = (oreImage.getPixel(i, j) >>> 24) >= 128;
                }
            }
        }
        return new Mask(w, h, texels);
    }

    private static int colourDifference(int a, int b) {
        return Math.abs((a >> 16 & 0xFF) - (b >> 16 & 0xFF))
                + Math.abs((a >> 8 & 0xFF) - (b >> 8 & 0xFF))
                + Math.abs((a & 0xFF) - (b & 0xFF));
    }
}
