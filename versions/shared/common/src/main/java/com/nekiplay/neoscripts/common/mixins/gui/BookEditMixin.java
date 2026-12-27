package com.nekiplay.neoscripts.common.mixins.gui;

import com.nekiplay.neoscripts.client.features.lua.ClientBooks;
import net.minecraft.client.gui.screens.inventory.BookEditScreen;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.List;

@Mixin(BookEditScreen.class)
public abstract class BookEditMixin {
    @Shadow @Final private List<String> pages;
    @Shadow @Final private InteractionHand hand;

    @Inject(method = "saveChanges", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/screens/inventory/BookEditScreen;updateLocalCopy()V"), cancellable = true)
    private void neoScripts$edit(CallbackInfo ci) {
        if (ClientBooks.submit((BookEditScreen)(Object)this, pages, null, hand) == null) ci.cancel();
    }
}
