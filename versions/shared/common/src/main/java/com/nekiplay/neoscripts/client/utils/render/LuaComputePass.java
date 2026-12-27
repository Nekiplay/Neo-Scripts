package com.nekiplay.neoscripts.client.utils.render;

import com.mojang.blaze3d.pipeline.RenderTarget;

interface LuaComputePass extends AutoCloseable {
    void dispatch(RenderTarget input, RenderTarget output);
    @Override void close();
}
