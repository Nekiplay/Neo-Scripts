package com.nekiplay.neoscripts.client.utils.render;

import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

final class BlockModelQuads {
    static List<BakedQuad> resolve(BlockStateModel model, ClientLevel level, BlockPos pos,
                                   BlockState state, RandomSource random) {
        var quads = new java.util.ArrayList<BakedQuad>();
        // UVs already point into the block atlas. The sprite supplies the atlas ID.
        var sprite = model.particleMaterial().sprite();
        var emitter = net.fabricmc.fabric.api.client.renderer.v1.Renderer.get()
                .quadEmitter(quad -> quads.add(quad.toBakedQuad(sprite)));
        ((net.fabricmc.fabric.api.client.renderer.v1.model.FabricBlockStateModel) model)
                .emitQuads(emitter, level, pos, state, random, face -> false);
        return quads;
    }
}
