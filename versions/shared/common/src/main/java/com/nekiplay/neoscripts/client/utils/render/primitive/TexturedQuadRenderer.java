package com.nekiplay.neoscripts.client.utils.render.primitive;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.nekiplay.neoscripts.client.utils.render.Renderer;
import com.nekiplay.neoscripts.client.utils.render.SkyblockerRenderPipelines;
import com.nekiplay.neoscripts.client.utils.render.state.TexturedQuadRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4f;

public final class TexturedQuadRenderer implements PrimitiveRenderer<TexturedQuadRenderState> {
    protected static final TexturedQuadRenderer INSTANCE = new TexturedQuadRenderer();

    private TexturedQuadRenderer() {}

    @Override
    public void submitPrimitives(TexturedQuadRenderState state, CameraRenderState cameraState) {
        VertexConsumer buffer = buffer(state.texture(), state.throughWalls());
        Matrix4f positionMatrix = new Matrix4f()
                .translate((float) (state.pos().x() - cameraState.pos.x()), (float) (state.pos().y() - cameraState.pos.y()), (float) (state.pos().z() - cameraState.pos.z()))
                .rotate(state.rotation() != null ? state.rotation() : cameraState.orientation);

        buffer.addVertex(positionMatrix, (float) state.renderOffset().x(), (float) state.renderOffset().y(), (float) state.renderOffset().z()).setUv(1, 1 - state.textureHeight()).setColor(state.shaderColour()[0], state.shaderColour()[1], state.shaderColour()[2], state.alpha());
        buffer.addVertex(positionMatrix, (float) state.renderOffset().x(), (float) state.renderOffset().y() + state.height(), (float) state.renderOffset().z()).setUv(1, 1).setColor(state.shaderColour()[0], state.shaderColour()[1], state.shaderColour()[2], state.alpha());
        buffer.addVertex(positionMatrix, (float) state.renderOffset().x() + state.width(), (float) state.renderOffset().y() + state.height(), (float) state.renderOffset().z()).setUv(1 - state.textureWidth(), 1).setColor(state.shaderColour()[0], state.shaderColour()[1], state.shaderColour()[2], state.alpha());
        buffer.addVertex(positionMatrix, (float) state.renderOffset().x() + state.width(), (float) state.renderOffset().y(), (float) state.renderOffset().z()).setUv(1 - state.textureWidth(), 1 - state.textureHeight()).setColor(state.shaderColour()[0], state.shaderColour()[1], state.shaderColour()[2], state.alpha());
    }

    public static VertexConsumer buffer(net.minecraft.resources.Identifier texture, boolean throughWalls) {
        // #if MC_26_4
        //| TextureSetup textureSetup = TextureSetup.singleTexture(Minecraft.getInstance().getTextureManager().getTexture(texture).textureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        // #else
        TextureSetup textureSetup = TextureSetup.singleTexture(Minecraft.getInstance().getTextureManager().getTexture(texture).getTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        // #endif
        return Renderer.getBuffer(throughWalls ? SkyblockerRenderPipelines.TEXTURE_THROUGH_WALLS : SkyblockerRenderPipelines.TEXTURE, textureSetup);
    }
}
