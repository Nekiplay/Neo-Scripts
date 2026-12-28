package com.nekiplay.neoscripts.common.mixins.gui;

import com.nekiplay.neoscripts.client.utils.render.LuaPostEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

@Mixin(AbstractContainerScreen.class)
abstract class CarriedItemShaderMixin {
    @Inject(method = "extractFloatingItem", at = @At("HEAD"))
    private void neo$beginCarried(CallbackInfo ci) {
        LuaPostEffects.extractingCarried(true);
    }

    @Inject(method = "extractFloatingItem", at = @At("RETURN"))
    private void neo$endCarried(CallbackInfo ci) {
        LuaPostEffects.extractingCarried(false);
    }
}
