package com.nekiplay.neoscripts.common.mixins.gui;

import com.nekiplay.neoscripts.client.utils.render.LuaPostEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;

@Mixin(GuiRenderState.class)
abstract class GuiItemCaptureMixin {
    @Inject(method = "addItem", at = @At("HEAD"))
    private void neo$captureCarried(GuiItemRenderState state, CallbackInfo ci) {
        LuaPostEffects.captureGuiItem(state);
    }
}
