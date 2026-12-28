package com.nekiplay.neoscripts.common.mixins.gui;

import com.nekiplay.neoscripts.client.utils.render.LuaPostEffects;
import net.minecraft.client.gui.render.GuiItemAtlas;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiRenderer.class)
abstract class GuiItemShaderMixin {
    @Inject(method = "submitBlitFromItemAtlas", at = @At("HEAD"))
    private void neo$item(GuiItemRenderState item, GuiItemAtlas.SlotView slot, CallbackInfo ci) {
        LuaPostEffects.matchGuiItem(item, slot);
    }

    // Wait for the orthographic GUI projection before rendering glyph masks.
    @Inject(method = "draw", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/renderer/GameRenderer;mainRenderTarget()Lcom/mojang/blaze3d/pipeline/RenderTarget;"))
    private void neo$underItems(CallbackInfo ci) {
        LuaPostEffects.drawGuiItems(true);
    }
}
