package com.nekiplay.neoscripts.common.mixins.gui;

import com.nekiplay.neoscripts.client.features.lua.ClientScreenRender;
import com.nekiplay.neoscripts.client.features.lua.GuiButtons;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
public abstract class ScreenButtonsMixin {
    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("HEAD"), cancellable = true)
    // #if MC_26_4
    //| private void neoscripts$beforeScreenRender(GuiGraphicsExtractor graphics, CallbackInfo ci) {
    //|     int x = graphics.mouseX(), y = graphics.mouseY();
    // #else
    private void neoscripts$beforeScreenRender(GuiGraphicsExtractor graphics, int x, int y, float delta, CallbackInfo ci) {
    // #endif
        if (!ClientScreenRender.allow((Screen) (Object) this, graphics, x, y)) ci.cancel();
    }

    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At(value = "INVOKE",
            // #if MC_26_4
            //| target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;extractDeferredElements()V"))
            // #else
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;extractDeferredElements(IIF)V"))
            // #endif
    // #if MC_26_4
    //| private void neoscripts$buttons(GuiGraphicsExtractor graphics, CallbackInfo ci) {
    // #else
    private void neoscripts$buttons(GuiGraphicsExtractor graphics, int x, int y, float delta, CallbackInfo ci) {
    // #endif
        // #if MC_26_4
        //| GuiButtons.render((Screen)(Object)this, graphics, graphics.mouseX(), graphics.mouseY());
        // #else
        GuiButtons.render((Screen)(Object)this, graphics, x, y);
        // #endif
    }
}
