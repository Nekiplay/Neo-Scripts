package com.nekiplay.neoscripts.client.utils.render.primitive;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nekiplay.neoscripts.client.utils.render.MatrixHelper;
import com.nekiplay.neoscripts.client.utils.render.state.BlockHologramRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import org.joml.Matrix4f;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.nekiplay.neoscripts.client.utils.render.Renderer;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.RenderPipelines;
import java.util.ArrayList;
import java.util.List;

/**
 * NeoForge 26.2 port of the Fabric hologram renderer. Instead of the Fabric
 * renderer API it submits the block model through the vanilla
 * {@link SubmitNodeCollector} used by the level renderer.
 */
public final class BlockHologramRenderer implements PrimitiveRenderer<BlockHologramRenderState> {
    private static final Minecraft MINECRAFT = Minecraft.getInstance();
    private final SubmitNodeCollector submitNodeCollector;
    private final BlockColors blockColors;

    protected BlockHologramRenderer(SubmitNodeCollector submitNodeCollector, BlockColors blockColors) {
        this.submitNodeCollector = submitNodeCollector;
        this.blockColors = blockColors;
    }

    // Shaded holograms need an owned vertex range for the depth replay.
    void submitShaded(BlockHologramRenderState state, CameraRenderState cameraState) {
        var pose = MatrixHelper.toStack(new Matrix4f().translate(
                (float) (state.pos().getX() - cameraState.pos.x()),
                (float) (state.pos().getY() - cameraState.pos.y()),
                (float) (state.pos().getZ() - cameraState.pos.z())));
        @SuppressWarnings("deprecation")
        // #if MC_26_4
        //| GpuTextureView blocksAtlasTexture = MINECRAFT.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).textureView();
        // #else
        GpuTextureView blocksAtlasTexture = MINECRAFT.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).getTextureView();
        // #endif
        GpuSampler sampler = RenderSystem.getSamplerCache().getSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.NEAREST, true);
        VertexConsumer buffer = Renderer.getBuffer(RenderPipelines.TRANSLUCENT_BLOCK, TextureSetup.singleTextureWithLightmap(blocksAtlasTexture, sampler), state.alpha());
        var model = MINECRAFT.getModelManager().getBlockStateModelSet().get(state.state());
        var renderer = new net.minecraft.client.renderer.block.ModelBlockRenderer(false, false, blockColors);
        renderer.tesselateBlock((x, y, z, quad, instance) -> buffer.putBakedQuad(pose.last(), quad, instance),
                0, 0, 0, MINECRAFT.level, state.pos(), state.state(), model, state.state().getSeed(state.pos()));
    }

    @Override
    @SuppressWarnings("deprecation") // NeoForge also exposes loader-specific overloads.
    public void submitPrimitives(BlockHologramRenderState state, CameraRenderState cameraState) {
        Matrix4f positionMatrix = new Matrix4f()
                .translate((float) (state.pos().getX() - cameraState.pos.x()),
                        (float) (state.pos().getY() - cameraState.pos.y()),
                        (float) (state.pos().getZ() - cameraState.pos.z()));
        PoseStack pose = MatrixHelper.toStack(positionMatrix);

        BlockStateModel model = MINECRAFT.getModelManager().getBlockStateModelSet().get(state.state());
        long blockSeed = state.state().getSeed(state.pos());
        List<BlockStateModelPart> parts = new ArrayList<>();
        model.collectParts(RandomSource.create(blockSeed), parts);

        int[] tintColors = new int[parts.size() * 4];
        int tintIndex = 0;
        for (BlockStateModelPart part : parts) {
            for (int i = 0; i < 4; i++) {
                tintColors[tintIndex++] = -1;
            }
        }

        this.submitNodeCollector.submitBlockModel(
                pose,
                RenderTypes.translucentMovingBlock(),
                parts,
                tintColors,
                LightCoordsUtil.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY,
                0
        );
    }
}