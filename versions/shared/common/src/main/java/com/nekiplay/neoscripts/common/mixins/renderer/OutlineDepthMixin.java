package com.nekiplay.neoscripts.common.mixins.renderer;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.nekiplay.neoscripts.client.utils.render.LuaPostEffects;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(PreparedRenderType.class)
abstract class OutlineDepthMixin {
    // #if MC_26_2
    @ModifyArg(method = "drawFromBuffer(Lcom/mojang/blaze3d/buffers/GpuBuffer;Lcom/mojang/blaze3d/buffers/GpuBuffer;Lcom/mojang/blaze3d/IndexType;III)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderPass;setPipeline(Lcom/mojang/blaze3d/pipeline/RenderPipeline;)V"), index = 0)
    // #elif MC_26_4
    //| @ModifyArg(method = "draw", at = @At(value = "INVOKE",
    //|         target = "Lcom/mojang/blaze3d/systems/RenderSystem;getCompiledPipeline(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lcom/mojang/renderpearl/api/pipeline/RenderPassLayout$Subpass;)Lcom/mojang/renderpearl/api/pipeline/CompiledRenderPipeline;"), index = 0)
    // #else
    //| @ModifyArg(method = "draw", at = @At(value = "INVOKE",
    //|         target = "Lcom/mojang/blaze3d/systems/RenderSystem;getCompiledPipeline(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;)Lcom/mojang/renderpearl/api/pipeline/CompiledRenderPipeline;"), index = 0)
    // #endif
    private RenderPipeline neo$outlineDepth(RenderPipeline pipeline) {
        return LuaPostEffects.entityPipeline(pipeline);
    }
}
