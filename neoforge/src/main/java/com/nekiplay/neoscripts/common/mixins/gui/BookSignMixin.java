package com.nekiplay.neoscripts.common.mixins.gui;

import com.nekiplay.neoscripts.client.features.lua.ClientBooks;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.BookEditScreen;
import net.minecraft.client.gui.screens.inventory.BookSignScreen;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.List;

@Mixin(BookSignScreen.class)
public abstract class BookSignMixin {
    @Shadow @Final private BookEditScreen bookEditScreen;
    @Shadow @Final private InteractionHand hand;
    @Shadow @Final private List<String> pages;
    @Shadow private EditBox titleBox;

    @Inject(method = "saveChanges", at = @At("HEAD"), cancellable = true)
    private void neoScripts$sign(CallbackInfo ci) {
        String title = ClientBooks.submit(bookEditScreen, pages, titleBox.getValue().trim(), hand);
        if (title == null) ci.cancel();
        else if (!title.equals(titleBox.getValue())) titleBox.setValue(title);
    }
}
