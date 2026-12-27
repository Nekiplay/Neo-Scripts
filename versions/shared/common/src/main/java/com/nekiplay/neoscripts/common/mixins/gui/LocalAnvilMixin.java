package com.nekiplay.neoscripts.common.mixins.gui;

import com.nekiplay.neoscripts.client.features.lua.LocalMenuScreen;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AnvilScreen.class)
public abstract class LocalAnvilMixin {
    @Shadow private EditBox name;
    @Unique private boolean neoscripts$restoring;

    @Inject(method = "onNameChanged", at = @At("HEAD"), cancellable = true)
    private void neoscripts$rename(String text, CallbackInfo ci) {
        if (!(this instanceof LocalMenuScreen local)) return;
        ci.cancel();
        if (neoscripts$restoring) return;
        String previous = local.getLocalWindow().rename(text);
        if (previous != null) {
            neoscripts$restoring = true;
            try {
                name.setValue(previous);
            } finally {
                neoscripts$restoring = false;
            }
        }
    }
}
