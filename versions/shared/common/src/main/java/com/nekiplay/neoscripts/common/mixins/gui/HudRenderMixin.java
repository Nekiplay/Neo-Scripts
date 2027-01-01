package com.nekiplay.neoscripts.common.mixins.gui;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.nekiplay.neoscripts.client.features.lua.ClientScreenRender;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.MutableComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public abstract class HudRenderMixin {
    @Unique private int neoscripts$line;

    @Inject(method = "extractItemHotbar", at = @At("HEAD"), cancellable = true)
    // #if MC_26_4
    //| private void neoscripts$hotbar(GuiGraphicsExtractor graphics, CallbackInfo ci) {
    // #else
    private void neoscripts$hotbar(GuiGraphicsExtractor graphics, net.minecraft.client.DeltaTracker delta, CallbackInfo ci) {
    // #endif
        if (!ClientScreenRender.hotbar(graphics)) ci.cancel();
    }

    @Inject(method = "displayScoreboardSidebar", at = @At("HEAD"))
    private void neoscripts$startSidebar(CallbackInfo ci) {
        neoscripts$line = 0;
    }

    // Vanilla maps the sorted visible entries before measuring their widths.
    @ModifyExpressionValue(method = "lambda$displayScoreboardSidebar$1", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/scores/PlayerTeam;formatNameForTeam(Lnet/minecraft/world/scores/Team;Lnet/minecraft/network/chat/Component;)Lnet/minecraft/network/chat/MutableComponent;"))
    private MutableComponent neoscripts$sidebarLine(MutableComponent original) {
        return ClientScreenRender.line(original, ++neoscripts$line);
    }
}
