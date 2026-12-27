package com.nekiplay.neoscripts.common.mixins.renderer;

import com.nekiplay.neoscripts.client.utils.render.WorldShaders;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
// #if MC_26_3
//| import com.mojang.renderpearl.api.vertex.*;
//| import com.mojang.renderpearl.api.pipeline.*;
// #endif
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.joml.Matrix4f;

@Mixin(SkyRenderer.class)
abstract class SkyShaderMixin {
    @Shadow @Final private AbstractTexture endSkyTexture;
    @Shadow @Final private GpuBuffer endSkyBuffer;
    // #if MC_26_2
    @Shadow public abstract void renderEndSky();
    // #else
    //| @Shadow protected abstract void renderEndSky(com.mojang.renderpearl.api.commands.RenderPass pass);
    // #endif
    @Unique private GpuBuffer neo$cube;
    @Unique private GpuBuffer neo$cross;

    @Inject(method = "renderSkyDisc", at = @At("TAIL"))
    // #if MC_26_2
    private void neo$sky(CallbackInfo ci) {
        if (WorldShaders.get("sky") != null) renderEndSky();
    // #else
    //| private void neo$sky(com.mojang.renderpearl.api.commands.RenderPass pass, org.joml.Vector3fc skyColor, CallbackInfo ci) {
    //|     if (WorldShaders.get("sky") != null) renderEndSky(pass);
    // #endif
    }

    @Redirect(method = "renderEndSky", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/SkyRenderer;endSkyTexture:Lnet/minecraft/client/renderer/texture/AbstractTexture;"))
    private AbstractTexture neo$texture(SkyRenderer renderer) {
        var id = WorldShaders.get("sky");
        return id == null ? endSkyTexture : Minecraft.getInstance().getTextureManager().getTexture(id);
    }

    @Redirect(method = "renderEndSky", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/SkyRenderer;endSkyBuffer:Lcom/mojang/blaze3d/buffers/GpuBuffer;"))
    private GpuBuffer neo$buffer(SkyRenderer renderer) {
        if (WorldShaders.get("sky") == null) return endSkyBuffer;
        return WorldShaders.isCross() ? neo$cross : neo$cube;
    }

    // Create GPU resources before Minecraft opens the sky render pass.
    @Inject(method = "renderEndSky", at = @At("HEAD"))
    private void neo$prepare(CallbackInfo ci) {
        if (WorldShaders.get("sky") == null) return;
        if (WorldShaders.isCross()) {
            if (neo$cross == null) neo$cross = neo$build(true);
        } else if (neo$cube == null) {
            neo$cube = neo$build(false);
        }
    }

    @Unique
    private static GpuBuffer neo$build(boolean cross) {
        var format = DefaultVertexFormat.POSITION_TEX_COLOR;
        try (var bytes = ByteBufferBuilder.exactlySized(24 * format.getVertexSize())) {
            var out = new BufferBuilder(bytes, PrimitiveTopology.QUADS, format);
            float angle = (float) Math.PI / 2;
            for (int face = 0; face < 6; face++) {
                var matrix = new Matrix4f();
                if (face < 4) matrix.rotationY((1 - face) * angle);
                else matrix.rotationX(face == 4 ? angle : -angle);
                int col = face < 4 ? face : 1;
                int row = face < 4 ? 1 : face == 4 ? 0 : 2;
                for (int corner = 0; corner < 4; corner++) {
                    int u = corner == 1 || corner == 2 ? 1 : 0;
                    int v = corner < 2 ? 1 : 0;
                    out.addVertex(matrix, u * 200 - 100, 100 - v * 200, -100)
                            .setUv(cross ? (col + u) / 4f : u, cross ? (row + v) / 3f : v)
                            .setColor(-1);
                }
            }
            try (var mesh = out.buildOrThrow()) {
                return RenderSystem.getDevice().createBuffer(() -> "NeoScripts sky",
                        GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
            }
        }
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void neo$close(CallbackInfo ci) {
        if (neo$cube != null) neo$cube.close();
        if (neo$cross != null) neo$cross.close();
    }
}
