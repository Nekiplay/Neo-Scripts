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