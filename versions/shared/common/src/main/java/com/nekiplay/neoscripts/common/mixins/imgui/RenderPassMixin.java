package com.nekiplay.neoscripts.common.mixins.imgui;

import com.mojang.blaze3d.systems.RenderPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// #if MC_26_2
@Mixin(RenderPass.class)
// #else
//| @Mixin(com.mojang.renderpearl.frontend.FrontendRenderPass.class)
// #endif
public interface RenderPassMixin {
    @Accessor("renderArea")
    RenderPass.RenderArea imgui$getRenderArea();
}
