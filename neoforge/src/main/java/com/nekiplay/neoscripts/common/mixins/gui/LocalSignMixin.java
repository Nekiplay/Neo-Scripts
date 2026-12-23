package com.nekiplay.neoscripts.common.mixins.gui;

import com.nekiplay.neoscripts.client.features.lua.ClientSign;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractSignEditScreen.class)
public abstract class LocalSignMixin {
    @Inject(method = "onDone", at = @At("HEAD"), cancellable = true)
    private void neoScripts$submitLocalSign(CallbackInfo ci) {
        if ((Object) this instanceof ClientSign prompt) {
            ci.cancel();
            prompt.submit();
        }
    }
}
