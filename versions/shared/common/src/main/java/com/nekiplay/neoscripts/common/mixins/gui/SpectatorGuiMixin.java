package com.nekiplay.neoscripts.common.mixins.gui;

import com.nekiplay.neoscripts.client.features.lua.ClientScreenRender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.client.gui.components.spectator.SpectatorGui.class)
public abstract class SpectatorGuiMixin {
    // NeoForge can call the individual layers directly even in 26.4.
    @Inject(method = {"extractHotbar", "extractAction", "extractRenderState"}, at = @At("HEAD"), cancellable = true, require = 1)
    private void neoscripts$hide(CallbackInfo ci) {
        if (ClientScreenRender.hidden("spectator")) ci.cancel();
    }
}
