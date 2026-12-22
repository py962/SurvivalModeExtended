package com.terrainlab.client.renderer;

import com.terrainlab.TerrainLab;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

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
    public static RenderPipeline pipeline(String name, BlendFunction blend, PrimitiveTopology topology, boolean depthTest) {
        RenderPipeline.Builder builder = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
                .withLocation("terrainlab/pipeline/" + name)
                .withVertexShader("core/position_tex_color")
                .withFragmentShader("core/position_tex_color")
                .withColorTargetState(new ColorTargetState(blend))
                .withCull(false)
                .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
                .withPrimitiveTopology(topology);
        if (depthTest) {
            builder.withDepthStencilState(new DepthStencilState(DepthStencilState.DEFAULT.depthTest(), false));
        }
        RenderPipeline pipeline = builder.build();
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
