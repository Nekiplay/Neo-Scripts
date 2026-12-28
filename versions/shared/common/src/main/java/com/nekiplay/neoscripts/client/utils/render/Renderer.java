package com.nekiplay.neoscripts.client.utils.render;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;

import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.util.profiling.ProfilerFiller;

/**
 * This class automatically handles batching, buffering, and drawing of objects within the world.
 *
 * <p>Mostly modeled off {@link net.minecraft.client.gui.render.GuiRenderer}.
 */
public class Renderer {
    private static final Minecraft CLIENT = Minecraft.getInstance();
    private static final StagedVertexBuffer VERTEX_BUFFER = new StagedVertexBuffer(() -> "Skyblocker Renderer Vertex Buffer", RenderType.SMALL_BUFFER_SIZE);
    private static final List<Draw> DRAWS = new ArrayList<>();
    private static @Nullable RenderPipeline previousPipeline = null;
    private static @Nullable TextureSetup previousTextureSetup = null;
    private static float previousAlphaMultiplier = 1f;
    private static int previousInstanceCount = 1;
    private static @Nullable UniformBinding previousUniform = null;
    private static StagedVertexBuffer.@Nullable Draw previousDraw = null;

    public static VertexConsumer getBuffer(RenderPipeline pipeline) {
        return getBuffer(pipeline, TextureSetup.noTexture(), 1f, 1, null);
    }

    public static VertexConsumer getBuffer(RenderPipeline pipeline, TextureSetup textureSetup) {
        return getBuffer(pipeline, textureSetup, 1f, 1, null);
    }

    public static VertexConsumer getBuffer(RenderPipeline pipeline, TextureSetup textureSetup, float alphaMultiplier) {
        return getBuffer(pipeline, textureSetup, alphaMultiplier, 1, null);
    }

    public static VertexConsumer getBuffer(RenderPipeline pipeline, TextureSetup textureSetup, float alphaMultiplier, int instanceCount, @Nullable UniformBinding uniform) {
        if (previousDraw == null || pipeline != previousPipeline || !textureSetup.equals(previousTextureSetup) || alphaMultiplier != previousAlphaMultiplier || instanceCount != previousInstanceCount || !Objects.equals(uniform, previousUniform)) {
            previousDraw = VERTEX_BUFFER.appendDraw(pipeline.getVertexFormatBinding(0), pipeline.getPrimitiveTopology());
            DRAWS.add(new Draw(previousDraw, pipeline, textureSetup, alphaMultiplier, instanceCount, uniform));
        }

        return VERTEX_BUFFER.getVertexBuilder(Objects.requireNonNull(previousDraw));
    }

    private static boolean pendingMasks;

    // Keep the uploaded ranges alive until the post pass consumes them.
    public static <T> void submit(com.nekiplay.neoscripts.client.utils.render.primitive.PrimitiveRenderer<T> renderer, T state,
            net.minecraft.client.renderer.state.level.CameraRenderState camera, LuaPostEffects.MaskEffect effect) {
        if (effect == null) {
            renderer.submitPrimitives(state, camera);
            return;
        }
        // Never merge adjacent draws across a shader boundary.
        previousDraw = null;
        int start = DRAWS.size();
        try {
            renderer.submitPrimitives(state, camera);
        } finally {
            previousDraw = null;
        }
        if (start == DRAWS.size()) return;
        pendingMasks = true;
        LuaPostEffects.worldShape(effect, camera.viewRotationMatrix, DRAWS.subList(start, DRAWS.size()));
    }

    static void releaseMasks() {
        if (pendingMasks) {
            pendingMasks = false;
            VERTEX_BUFFER.endFrame();
        }
    }

    static void drawMask(List<Draw> draws, RenderTarget target) {
        try (var pass = createPass(target)) {
            RenderSystem.bindDefaultUniforms(pass);
            for (var draw : draws) {
                var pipeline = LuaPostEffects.maskPipeline(draw.pipeline);
                draw(new Draw(draw.draw, pipeline, draw.textureSetup, draw.alphaMultiplier,
                        draw.instanceCount, draw.uniform), pass);
            }
        }
    }

    protected static void prepare() {
        previousDraw = null;
        previousPipeline = null;
        previousTextureSetup = null;
        previousAlphaMultiplier = 1f;
        previousInstanceCount = 1;
        previousUniform = null;
    }

    protected static void executeDraws() {
        uploadDraws();
        try {
            drawUploaded(null);
        } finally {
            finishFrame();
        }
    }

    // RenderPearl forbids the buffer copies performed by upload() inside a render pass.
    protected static void uploadDraws() {
        ProfilerFiller profiler = Profiler.get();
        profiler.push("skyblockerRendererUpload");
        try {
            VERTEX_BUFFER.upload();
        } finally {
            profiler.pop();
        }
    }

    protected static void drawUploaded(@Nullable RenderPass activePass) {
        ProfilerFiller profiler = Profiler.get();
        profiler.push("skyblockerRendererDraw");
        try {
            dispatchDraws(activePass);
        } finally {
            profiler.pop();
        }
    }

    // endFrame creates GPU fences, so the render pass must already be closed.
    protected static void finishFrame() {
        ProfilerFiller profiler = Profiler.get();
        profiler.push("skyblockerRendererEndFrame");
        try {
            if (!pendingMasks) VERTEX_BUFFER.endFrame();
        } finally {
            DRAWS.clear();
            profiler.pop();
        }
    }

    private static void dispatchDraws(@Nullable RenderPass activePass) {
        if (DRAWS.isEmpty()) return;
        var modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        try {
            applyViewOffsetZLayering(modelView);
            if (activePass != null) {
                // The caller owns the pass and will close it after the event.
                drawAll(activePass);
            } else {
                try (RenderPass pass = createPass(CLIENT.gameRenderer.mainRenderTarget())) {
                    drawAll(pass);
                }
            }
        } finally {
            modelView.popMatrix();
        }
    }

    private static RenderPass createPass(RenderTarget mainRenderTarget) {
        return RenderSystem.getDevice()
                .createCommandEncoder()
                .createRenderPass(
                        // #if MC_26_4
                        //| () -> "Skyblocker Level Rendering", net.minecraft.client.renderer.RenderPassLayouts.COLOR_DEPTH,
                        // #else
                        () -> "Skyblocker Level Rendering",
                        // #endif
                        mainRenderTarget.getColorTextureView(),
                        Optional.empty(),
                        // #if MC_26_2
                        mainRenderTarget.useDepth ? mainRenderTarget.getDepthTextureView() : null,
                        // #else
                        //| mainRenderTarget.getDepthTextureView(),
                        // #endif
                        OptionalDouble.empty()
                );
    }

    private static void drawAll(RenderPass renderPass) {
        RenderSystem.bindDefaultUniforms(renderPass);
        for (Draw draw : DRAWS) {
            draw(draw, renderPass);
        }
    }

    private static void draw(Draw draw, RenderPass renderPass) {
        StagedVertexBuffer.ExecuteInfo executeInfo = VERTEX_BUFFER.getExecuteInfo(draw.draw);

        if (executeInfo == null) {
            return;
        }

        // #if MC_26_2
        renderPass.setPipeline(draw.pipeline);
        // #elif MC_26_4
        //| renderPass.setPipeline(RenderSystem.getCompiledPipeline(draw.pipeline, renderPass.activeSubpass()));
        // #else
        //| renderPass.setPipeline(RenderSystem.getCompiledPipeline(draw.pipeline));
        // #endif
        renderPass.setUniform("DynamicTransforms", setupDynamicTransforms(draw.alphaMultiplier));

        if (draw.uniform != null) {
            renderPass.setUniform(draw.uniform.name, draw.uniform.buffer);
        }

        if (draw.textureSetup.texure0() != null) {
            // Sampler0 is used for normal texture inputs in shaders
            // #if MC_26_2
            renderPass.bindTexture("Sampler0", draw.textureSetup.texure0(), draw.textureSetup.sampler0());
            // #else
            //| renderPass.setUniform("Sampler0", draw.textureSetup.texure0(), draw.textureSetup.sampler0());
            // #endif
        }

        if (draw.textureSetup.texure1() != null) {
            // Sampler1 is used for alternate texture inputs in shaders
            // #if MC_26_2
            renderPass.bindTexture("Sampler1", draw.textureSetup.texure1(), draw.textureSetup.sampler1());
            // #else
            //| renderPass.setUniform("Sampler1", draw.textureSetup.texure1(), draw.textureSetup.sampler1());
            // #endif
        }

        if (draw.textureSetup.texure2() != null) {
            // Sampler2 is used for lightmap texture inputs in shaders
            // #if MC_26_2
            renderPass.bindTexture("Sampler2", draw.textureSetup.texure2(), draw.textureSetup.sampler2());
            // #else
            //| renderPass.setUniform("Sampler2", draw.textureSetup.texure2(), draw.textureSetup.sampler2());
            // #endif
        }

        renderPass.setVertexBuffer(0, executeInfo.vertexBuffer().slice());
        renderPass.setIndexBuffer(executeInfo.indexBuffer(), executeInfo.indexType());

        renderPass.drawIndexed(executeInfo.indexCount(), draw.instanceCount, executeInfo.firstIndex(), executeInfo.baseVertex(), 0);
    }

    private static GpuBufferSlice setupDynamicTransforms(float alphaMultiplier) {
        return RenderSystem.getDynamicUniforms()
                .writeTransform(RenderSystem.getModelViewMatrixCopy(), new Vector4f(1f, 1f, 1f, alphaMultiplier));
    }

    static void applyViewOffsetZLayering(Matrix4f view) {
        RenderSystem.getProjectionType().applyLayeringTransform(view, 1f);
    }

    public static void close() {
        VERTEX_BUFFER.close();
    }

    record Draw(StagedVertexBuffer.Draw draw, RenderPipeline pipeline, TextureSetup textureSetup, float alphaMultiplier, int instanceCount, @Nullable UniformBinding uniform) {}

    public record UniformBinding(String name, GpuBuffer buffer) {}
}
