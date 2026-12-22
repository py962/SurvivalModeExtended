package com.terrainlab.client.renderer;

import com.terrainlab.TerrainLab;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.util.Optional;

/**
 * Pipelines for sky effects while an Iris shader pack is active; the pack's sky program ignores
 * vertex colours. Additive effects use its glowing-eyes program, which skips lighting. Iris forces
 * additive blending there, so darkening effects use the textured program instead. Both multiply by
 * a texture, so a plain white one is supplied.
 */
public final class ShaderGlow {

    public static final Identifier WHITE = Identifier.fromNamespaceAndPath(TerrainLab.MODID, "dynamic/shader_glow_white");

    private static AbstractTexture white;

    private ShaderGlow() {
    }

    /** Registers the white texture on first use; render thread only. */
    public static AbstractTexture whiteTexture() {
        if (white == null) {
            DynamicTexture texture = new DynamicTexture("terrainlab shader glow", 1, 1, false);
            texture.getPixels().setPixel(0, 0, 0xFFFFFFFF);
            texture.upload();
            Minecraft.getInstance().getTextureManager().register(WHITE, texture);
            white = texture;
        }
        return white;
    }

    /** Depth-tested pipelines never write depth, so packs still treat what is behind them as sky. */
    public static RenderPipeline pipeline(String name, BlendFunction blend, VertexFormat.Mode mode, boolean depthTest) {
        RenderPipeline pipeline = RenderPipeline.builder(RenderPipelines.MATRICES_PROJECTION_SNIPPET)
                .withLocation("terrainlab/pipeline/" + name)
                .withVertexShader("core/position_tex_color")
                .withFragmentShader("core/position_tex_color")
                .withSampler("Sampler0")
                .withColorTargetState(new ColorTargetState(blend))
                .withCull(false)
                .withDepthStencilState(depthTest
                        ? Optional.of(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, false))
                        : Optional.empty())
                .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, mode)
                .build();
        assignIrisProgram(pipeline, blend == BlendFunction.LIGHTNING ? "EMISSIVE_ENTITIES" : "TEXTURED");
        return pipeline;
    }

    private static void assignIrisProgram(RenderPipeline pipeline, String programName) {
        try {
            Class<?> apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Class<?> programClass = Class.forName("net.irisshaders.iris.api.v0.IrisProgram");
            Object api = apiClass.getMethod("getInstance").invoke(null);
            for (Object constant : programClass.getEnumConstants()) {
                if (((Enum<?>) constant).name().equals(programName)) {
                    apiClass.getMethod("assignPipeline", RenderPipeline.class, programClass).invoke(api, pipeline, constant);
                }
            }
        } catch (ClassNotFoundException e) {
            // Iris is not installed.
        } catch (ReflectiveOperationException | RuntimeException e) {
            TerrainLab.LOGGER.warn("Could not map {} to Iris", pipeline.getLocation(), e);
        }
    }
}
