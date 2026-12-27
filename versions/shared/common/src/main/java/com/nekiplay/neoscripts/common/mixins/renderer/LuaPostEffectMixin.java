package com.nekiplay.neoscripts.common.mixins.renderer;

import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.nekiplay.neoscripts.client.utils.render.LuaPostEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.PostChain;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class LuaPostEffectMixin {
    @Shadow @Final private RenderTarget entityOutlineTarget;
    @Shadow @Final private GameRenderer gameRenderer;
    @Unique private boolean neo$rawMask;

    @Inject(method = "render", at = @At("HEAD"))
    private void neo$resetMask(CallbackInfo ci) {
        neo$rawMask = false;
    }

    // #if MC_26_2
    @Inject(method = "lambda$addMainPass$0", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;executeSolid()V"))
    // #else
    //| @Inject(method = "executeSolid", at = @At(value = "INVOKE",
    //|         target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;executeSolid(Lcom/mojang/renderpearl/api/commands/RenderPass;)V"))
    // #endif
    private void neo$opaqueDepth(CallbackInfo ci) {
        LuaPostEffects.prepareDepth(gameRenderer.mainRenderTarget(), neo$rawMask ? entityOutlineTarget : null);
    }


    // Only the first chain processes the entity mask. Leave transparency untouched.
    @Redirect(method = "render", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/renderer/PostChain;addToFrame(Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;IILnet/minecraft/client/renderer/PostChain$TargetBundle;)V"))
    private void neo$outline(PostChain chain, FrameGraphBuilder frame, int width, int height, PostChain.TargetBundle targets) {
        if (LuaPostEffects.hasOutline()) neo$rawMask = true;
        else chain.addToFrame(frame, width, height, targets);
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void neo$post(CallbackInfo ci) {
        LuaPostEffects.draw(gameRenderer.mainRenderTarget(), entityOutlineTarget, neo$rawMask);
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void neo$close(CallbackInfo ci) {
        LuaPostEffects.close();
    }
}
