package com.nekiplay.neoscripts.common.mixins.gui;

import com.nekiplay.neoscripts.client.features.lua.ClientScreenRender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.client.gui.contextualbar.JumpableVehicleBar.class)
public abstract class JumpableVehicleBarMixin {
    @Inject(method = {"extractBackground", "extractRenderState"}, at = @At("HEAD"), cancellable = true)
    private void neoscripts$hide(CallbackInfo ci) {
        if (ClientScreenRender.hidden("jumpbar")) ci.cancel();
    }
}
