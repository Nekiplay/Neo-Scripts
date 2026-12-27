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
        // NeoForge uses the standard baked parts in BlockMask.
        return List.of();
    }
}
