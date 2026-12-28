/*
 * Copyright 2026 Enaium
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.nekiplay.neoscripts.client.imgui.blaze3d;

import com.nekiplay.neoscripts.client.imgui.TextureBindings;
import com.nekiplay.neoscripts.common.mixins.imgui.RenderPassMixin;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.IndexType;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.buffers.GpuBuffer;
// #if MC_26_2
import com.mojang.blaze3d.pipeline.*;
// #else
//| import com.mojang.renderpearl.api.pipeline.*;
// #endif
// #if MC_26_4
//| import com.mojang.blaze3d.pipeline.RenderPipeline;
// #endif
import com.mojang.blaze3d.platform.BlendFactor;
import com.mojang.blaze3d.platform.PolygonMode;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.*;
import com.mojang.blaze3d.vertex.VertexFormat;
import imgui.ImDrawData;
import imgui.ImFontAtlas;
import imgui.ImGui;
import imgui.ImVec4;
import imgui.type.ImInt;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.OptionalDouble;
import java.util.Optional;
import org.joml.Vector4f;
import com.mojang.blaze3d.pipeline.TextureTarget;

/**
 * ImGui renderer implementation using the Blaze3D GPU abstraction layer.
 * Used when Minecraft is running with the Vulkan graphics backend.
 *
 * @author Enaium
 */
public class ImGuiImplBlaze3D {
    private static final Logger LOGGER = LoggerFactory.getLogger(ImGuiImplBlaze3D.class);
    private static final Identifier IMGUI_SHADER_ID = Identifier.fromNamespaceAndPath("neoscripts", "core/imgui");

    /**
     * ImDrawVert layout: pos(2f) + uv(2f) + col(4ub) = 20 bytes
     */
    private static final VertexFormat IMGUI_VERTEX_FORMAT = VertexFormat.builder(0)
            .addAttribute("Position", GpuFormat.RG32_FLOAT)
            .addAttribute("UV", GpuFormat.RG32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA8_UNORM)
            .build();

    private @Nullable RenderPipeline renderPipeline;
    private @Nullable CompiledRenderPipeline compiledPipeline;
    private @Nullable GpuTexture fontTexture;
    private @Nullable GpuTextureView fontTextureView;
    private @Nullable GpuSampler fontSampler;
    private @Nullable GpuBuffer vertexBuffer;
    private @Nullable GpuBuffer indexBuffer;
    private @Nullable GpuBuffer projMatrixUniform;
    private long vertexBufferSize;
    private long indexBufferSize;

    private final ByteBuffer projMatrixBuffer = ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder());
    private final ImVec4 reusableClipRect = new ImVec4();

    /**
     * Ensures the rendering pipeline and font texture are ready for the current frame.
     * Must be called each frame before rendering.
     */
    public void newFrame() {
        TextureBindings.INSTANCE.clearStale();
        if (renderPipeline == null) {
            createPipeline();
        // #if MC_26_2
        } else if (compiledPipeline != null && !compiledPipeline.isValid()) {
            // Clear cached invalid pipeline and retry
            LOGGER.warn("ImGui pipeline is invalid, clearing cache and recreating...");
            RenderSystem.getDevice().clearPipelineCache();
            createPipeline();
        // #elif MC_26_4
        //| } else {
        //|     compiledPipeline = RenderSystem.getCompiledPipelineNullable(renderPipeline, net.minecraft.client.renderer.RenderPassLayouts.COLOR_ONLY.subpass(0));
        // #else
        //| } else {
        //|     compiledPipeline = RenderSystem.getCompiledPipelineNullable(renderPipeline);
        // #endif
        }
        if (fontTexture == null) {
            createFontsTexture();
        }
    }

    private void createPipeline() {
        final GpuDevice device = RenderSystem.getDevice();

        renderPipeline = RenderPipeline.builder()
                .withLocation(IMGUI_SHADER_ID)
                .withVertexShader(IMGUI_SHADER_ID)
                .withFragmentShader(IMGUI_SHADER_ID)
                .withVertexBinding(0, IMGUI_VERTEX_FORMAT)
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withColorTargetState(new ColorTargetState(
                        new BlendFunction(
                                BlendFactor.SRC_ALPHA, BlendFactor.ONE_MINUS_SRC_ALPHA,
                                BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_ALPHA
                        )
                ))
                .withCull(false)
                .withPolygonMode(PolygonMode.FILL)
                .withBindGroupLayout(BindGroupLayout.builder()
                        .withUniform("ProjMtx", UniformType.UNIFORM_BUFFER)
                        .build())
                .withBindGroupLayout(BindGroupLayout.builder()
                        // #if MC_26_2
                        .withSampler("Texture")
                        // #else
                        //| .withUniform("Texture", com.mojang.renderpearl.api.pipeline.UniformType.COMBINED_IMAGE_SAMPLER)
                        // #endif
                        .build())
                .build();

        // #if MC_26_2
        // Use custom shader source to bypass ShaderManager preprocessing
        compiledPipeline = device.precompilePipeline(renderPipeline);

        if (!compiledPipeline.isValid()) {
            LOGGER.error("Failed to compile ImGui pipeline! Shaders may be missing from resources.");
        }
        // #elif MC_26_4
        //| compiledPipeline = RenderSystem.getCompiledPipelineNullable(renderPipeline, net.minecraft.client.renderer.RenderPassLayouts.COLOR_ONLY.subpass(0));
        // #else
        //| compiledPipeline = RenderSystem.getCompiledPipelineNullable(renderPipeline);
        // #endif

        // Recreate projection matrix uniform buffer (64 bytes for mat4 in std140 layout)
        if (projMatrixUniform != null) {
            projMatrixUniform.close();
        }
        projMatrixUniform = device.createBuffer(() -> "ImGui ProjMtx",
                GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 64);
    }

    private void createFontsTexture() {
        final GpuDevice device = RenderSystem.getDevice();
        final ImFontAtlas fontAtlas = ImGui.getIO().getFonts();

        final ImInt width = new ImInt();
        final ImInt height = new ImInt();
        final ByteBuffer pixels = fontAtlas.getTexDataAsRGBA32(width, height);

        // Clean up old texture resources
        disposeFontResources();

        fontTexture = device.createTexture(() -> "ImGui Font",
                GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST,
                GpuFormat.RGBA8_UNORM, width.get(), height.get(), 1, 1);
        fontTextureView = device.createTextureView(fontTexture);
        fontSampler = device.createSampler(
                AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE,
                FilterMode.LINEAR, FilterMode.LINEAR,
                1, OptionalDouble.empty());

        // Upload font atlas pixels to GPU texture
        final CommandEncoder encoder = device.createCommandEncoder();
        encoder.writeToTexture(fontTexture, pixels, 0, 0, 0, 0, width.get(), height.get());
        encoder.submit();

        // Mark font texture as ready
        fontAtlas.setTexID(1);
    }

    private void disposeFontResources() {
        if (fontSampler != null) {
            fontSampler.close();
            fontSampler = null;
        }
        if (fontTextureView != null) {
            fontTextureView.close();
            fontTextureView = null;
        }
        if (fontTexture != null) {
            fontTexture.close();
            fontTexture = null;
        }
    }

    /**
     * Uploads vertex, index, and uniform data to GPU buffers.
     * Must be called BEFORE creating a render pass (outside any render pass).
     *
     * @param drawData the ImGui draw data for the current frame
     * @param encoder  the command encoder to use for buffer uploads
     */
    public void uploadDrawData(final ImDrawData drawData, final CommandEncoder encoder) {
        final int fbWidth = (int) (drawData.getDisplaySizeX() * drawData.getFramebufferScaleX());
        final int fbHeight = (int) (drawData.getDisplaySizeY() * drawData.getFramebufferScaleY());
        if (fbWidth <= 0 || fbHeight <= 0 || drawData.getCmdListsCount() <= 0) {
            return;
        }

        final GpuDevice device = RenderSystem.getDevice();

        // Calculate total buffer sizes needed
        long totalVertexSize = 0;
        long totalIndexSize = 0;
        for (int n = 0; n < drawData.getCmdListsCount(); n++) {
            totalVertexSize += (long) drawData.getCmdListVtxBufferSize(n) * ImDrawData.sizeOfImDrawVert();
            totalIndexSize += (long) drawData.getCmdListIdxBufferSize(n) * ImDrawData.sizeOfImDrawIdx();
        }

        // Resize vertex buffer if needed
        if (vertexBuffer == null || vertexBufferSize < totalVertexSize) {
            if (vertexBuffer != null) {
                vertexBuffer.close();
            }
            vertexBufferSize = totalVertexSize + 4096; // Extra space to reduce reallocations
            vertexBuffer = device.createBuffer(() -> "ImGui VB",
                    GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, vertexBufferSize);
        }

        // Resize index buffer if needed
        if (indexBuffer == null || indexBufferSize < totalIndexSize) {
            if (indexBuffer != null) {
                indexBuffer.close();
            }
            indexBufferSize = totalIndexSize + 1024; // Extra space
            indexBuffer = device.createBuffer(() -> "ImGui IB",
                    GpuBuffer.USAGE_INDEX | GpuBuffer.USAGE_COPY_DST, indexBufferSize);
        }

        // Upload vertex and index data for each command list
        long vertexOffset = 0;
        long indexOffset = 0;
        for (int n = 0; n < drawData.getCmdListsCount(); n++) {
            final int vtxCount = drawData.getCmdListVtxBufferSize(n);
            final int idxCount = drawData.getCmdListIdxBufferSize(n);

            if (vtxCount > 0) {
                final ByteBuffer vtxData = drawData.getCmdListVtxBufferData(n);
                final int vtxSize = vtxCount * ImDrawData.sizeOfImDrawVert();
                encoder.writeToBuffer(vertexBuffer.slice(vertexOffset, vtxSize), vtxData);
                vertexOffset += vtxSize;
            }

            if (idxCount > 0) {
                final ByteBuffer idxData = drawData.getCmdListIdxBufferData(n);
                final int idxSize = idxCount * ImDrawData.sizeOfImDrawIdx();
                encoder.writeToBuffer(indexBuffer.slice(indexOffset, idxSize), idxData);
                indexOffset += idxSize;
            }
        }

        // Upload projection matrix uniform
        final float L = drawData.getDisplayPosX();
        final float R = drawData.getDisplayPosX() + drawData.getDisplaySizeX();
        final float T = drawData.getDisplayPosY();
        final float B = drawData.getDisplayPosY() + drawData.getDisplaySizeY();

        projMatrixBuffer.clear();
        // std140 layout: mat4 = 4 x vec4, column-major
        // Row 0 (column 0 in column-major)
        projMatrixBuffer.putFloat(2.0f / (R - L));
        projMatrixBuffer.putFloat(0.0f);
        projMatrixBuffer.putFloat(0.0f);
        projMatrixBuffer.putFloat(0.0f);
        // Row 1 (column 1 in column-major)
        projMatrixBuffer.putFloat(0.0f);
        projMatrixBuffer.putFloat(2.0f / (T - B));
        projMatrixBuffer.putFloat(0.0f);
        projMatrixBuffer.putFloat(0.0f);
        // Row 2 (column 2 in column-major)
        projMatrixBuffer.putFloat(0.0f);
        projMatrixBuffer.putFloat(0.0f);
        projMatrixBuffer.putFloat(-1.0f);
        projMatrixBuffer.putFloat(0.0f);
        // Row 3 (column 3 in column-major)
        projMatrixBuffer.putFloat((R + L) / (L - R));
        projMatrixBuffer.putFloat((T + B) / (B - T));
        projMatrixBuffer.putFloat(0.0f);
        projMatrixBuffer.putFloat(1.0f);
        projMatrixBuffer.flip();

        encoder.writeToBuffer(projMatrixUniform.slice(), projMatrixBuffer);
    }

    /**
     * Renders ImGui draw data using the given render pass.
     * Must be called INSIDE an active render pass (after beginRenderPass).
     *
     * @param drawData   the ImGui draw data for the current frame
     * @param renderPass the active render pass to render into
     */
    public void renderDrawData(final ImDrawData drawData, final RenderPass renderPass) {
        final int fbWidth = (int) (drawData.getDisplaySizeX() * drawData.getFramebufferScaleX());
        final int fbHeight = (int) (drawData.getDisplaySizeY() * drawData.getFramebufferScaleY());
        if (fbWidth <= 0 || fbHeight <= 0) {
            return;
        }

        // Layout dimensions may still reflect the previous window size during resize.
        final var area = ((RenderPassMixin) renderPass).imgui$getRenderArea();
        // #if MC_26_2
        renderPass.setPipeline(renderPipeline);
        // #else
        //| if (compiledPipeline == null) return;
        //| renderPass.setPipeline(compiledPipeline);
        // #endif
        renderPass.setUniform("ProjMtx", projMatrixUniform);

        final float clipOffX = drawData.getDisplayPosX();
        final float clipOffY = drawData.getDisplayPosY();
        final float clipScaleX = drawData.getFramebufferScaleX();
        final float clipScaleY = drawData.getFramebufferScaleY();

        final IndexType indexType = ImDrawData.sizeOfImDrawIdx() == 2 ? IndexType.SHORT : IndexType.INT;

        long vertexOffset = 0;
        long indexOffset = 0;

        for (int n = 0; n < drawData.getCmdListsCount(); n++) {
            final int vtxCount = drawData.getCmdListVtxBufferSize(n);
            final int idxCount = drawData.getCmdListIdxBufferSize(n);
            final int vtxSize = vtxCount * ImDrawData.sizeOfImDrawVert();
            final int idxSize = idxCount * ImDrawData.sizeOfImDrawIdx();

            if (vtxCount == 0 || idxCount == 0) {
                continue;
            }

            // Set vertex and index buffers for this command list
            renderPass.setVertexBuffer(0, vertexBuffer.slice(vertexOffset, vtxSize));
            renderPass.setIndexBuffer(indexBuffer, indexType);

            for (int cmdI = 0; cmdI < drawData.getCmdListCmdBufferSize(n); cmdI++) {
                drawData.getCmdListCmdBufferClipRect(reusableClipRect, n, cmdI);

                final float clipMinX = (reusableClipRect.x - clipOffX) * clipScaleX;
                final float clipMinY = (reusableClipRect.y - clipOffY) * clipScaleY;
                final float clipMaxX = (reusableClipRect.z - clipOffX) * clipScaleX;
                final float clipMaxY = (reusableClipRect.w - clipOffY) * clipScaleY;

                final Scissor clip = Scissor.clip(clipMinX, clipMinY, clipMaxX, clipMaxY,
                        area.width(), area.height());
                if (clip == null) continue;
                long textureId = drawData.getCmdListCmdBufferTextureId(n, cmdI);
                if (textureId == 1) {
                    // #if MC_26_2
                    renderPass.bindTexture("Texture", fontTextureView, fontSampler);
                    // #else
                    //| renderPass.setUniform("Texture", fontTextureView, fontSampler);
                    // #endif
                } else {
                    var binding = TextureBindings.INSTANCE.getTexture(textureId);
                    if (binding == null) continue;
                    // #if MC_26_2
                    renderPass.bindTexture("Texture", binding.textureView(), binding.sampler());
                    // #else
                    //| renderPass.setUniform("Texture", binding.textureView(), binding.sampler());
                    // #endif
                }
                renderPass.enableScissor(area.x() + clip.x(), area.y() + clip.y(), clip.width(), clip.height());

                final int elemCount = drawData.getCmdListCmdBufferElemCount(n, cmdI);
                final int idxBufferOffset = drawData.getCmdListCmdBufferIdxOffset(n, cmdI);
                final int vtxBufferOffset = drawData.getCmdListCmdBufferVtxOffset(n, cmdI);

                // Calculate absolute index offset within the combined index buffer
                final int firstIndex = (int) (indexOffset / ImDrawData.sizeOfImDrawIdx()) + idxBufferOffset;

                renderPass.drawIndexed(elemCount, 1, firstIndex, vtxBufferOffset, 0);
            }

            vertexOffset += vtxSize;
            indexOffset += idxSize;
        }
    }

    public void drawMask(ImDrawData data, TextureTarget target) {
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        uploadDrawData(data, encoder);
        try (var pass = encoder.createRenderPass(() -> "ImGui text mask",
                // #if MC_26_4
                //| net.minecraft.client.renderer.RenderPassLayouts.COLOR_ONLY,
                // #endif
                target.getColorTextureView(), Optional.of(new Vector4f(0f)))) {
            if (data.getTotalVtxCount() > 0) renderDrawData(data, pass);
        }
        encoder.submit();
    }

    /**
     * Releases all GPU resources held by this renderer.
     */
    public void dispose() {
        if (vertexBuffer != null) {
            vertexBuffer.close();
            vertexBuffer = null;
        }
        if (indexBuffer != null) {
            indexBuffer.close();
            indexBuffer = null;
        }
        if (projMatrixUniform != null) {
            projMatrixUniform.close();
            projMatrixUniform = null;
        }
        disposeFontResources();
        renderPipeline = null;
        compiledPipeline = null;
        vertexBufferSize = 0;
        indexBufferSize = 0;
    }
}
