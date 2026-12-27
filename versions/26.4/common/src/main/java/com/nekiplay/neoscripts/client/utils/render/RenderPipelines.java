package com.nekiplay.neoscripts.client.utils.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.pipeline.RenderPipelines.*;
import net.minecraft.client.renderer.pipeline.variant.*;

import java.util.Optional;

import static net.minecraft.client.renderer.pipeline.RenderPipelines.*;

/** Adapt the shared renderer to the 26.4 pipeline variants. */
public final class RenderPipelines {
    public static final GuiPipeline GUI_TEXTURED = GuiPipeline.TEXTURED;
    public static final GuiPipeline GUI_TEXT_GRAYSCALE = GuiPipeline.TEXT_GRAYSCALE;
    public static final RenderPipeline OUTLINE_CULL = net.minecraft.client.renderer.pipeline.RenderPipelines.OUTLINE_CULL;
    public static final RenderPipeline OUTLINE_NO_CULL = net.minecraft.client.renderer.pipeline.RenderPipelines.OUTLINE_NO_CULL;
    public static final RenderPipeline CRUMBLING = crumbling(null);
    public static final RenderPipeline DEBUG_QUADS = debugPrimitive(new DebugPrimitiveParameters(DebugPrimitiveRenderPipelineVariant.QUADS, null));
    public static final RenderPipeline DEBUG_FILLED_BOX = DEBUG_QUADS;
    public static final RenderPipeline LINES = lines(new LinesParameters(LineRenderPipelineVariant.TRANSLUCENT, null));
    public static final RenderPipeline TRANSLUCENT_BLOCK = block(new BlockParameters(BlockRenderPipelineVariant.TRANSLUCENT, null));
    public static final RenderPipeline TEXT = text(new TextParameters(TextRenderPipelineVariant.WORLD, null));
    public static final RenderPipeline TEXT_GRAYSCALE = text(new TextParameters(TextRenderPipelineVariant.WORLD_GRAYSCALE, null));
    public static final RenderPipeline TEXT_SEE_THROUGH = text(new TextParameters(TextRenderPipelineVariant.WORLD_SEE_THROUGH, null));
    public static final RenderPipeline TEXT_GRAYSCALE_SEE_THROUGH = text(new TextParameters(TextRenderPipelineVariant.WORLD_GRAYSCALE_SEE_THROUGH, null));
    public static final RenderPipeline.Snippet DEBUG_FILLED_SNIPPET = snippet(DEBUG_QUADS);
    public static final RenderPipeline.Snippet LINES_SNIPPET = snippet(LINES);
    public static final RenderPipeline.Snippet GUI_TEXTURED_SNIPPET = snippet(GUI_TEXTURED.pipeline());
    public static final RenderPipeline.Snippet POST_PROCESSING_SNIPPET = RenderPipeline.builder()
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withCull(false)
            .withDepthStencilState(Optional.empty()).buildSnippet();

    private static RenderPipeline.Snippet snippet(RenderPipeline p) {
        return new RenderPipeline.Snippet(p.getShaders(), Optional.of(p.getShaderDefines()),
                Optional.of(p.getBindGroupLayouts()), p.getColorTargetStates().toArray(ColorTargetState[]::new),
                p.getColorTargetStates().size(), Optional.ofNullable(p.getDepthStencilState()),
                Optional.of(p.getPolygonMode()), Optional.of(p.isCull()),
                p.getVertexFormatBindings().toArray(VertexFormat[]::new),
                Optional.of(p.getPrimitiveTopology()), p.pushConstantSize());
    }

    public static RenderPipeline register(RenderPipeline pipeline) {
        return dynamicPipeline(pipeline.getLocation(), PipelineKey.ID, ignored -> pipeline);
    }
}
