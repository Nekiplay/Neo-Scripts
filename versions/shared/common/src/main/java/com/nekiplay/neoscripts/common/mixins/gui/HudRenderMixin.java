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
    @org.spongepowered.asm.mixin.Shadow private net.minecraft.network.chat.Component overlayMessageString;
    @org.spongepowered.asm.mixin.Shadow private int overlayMessageTime;

    @Inject(method = "extractRenderState", at = @At("HEAD"))
    // #if MC_26_4
    //| private void neoscripts$hud(GuiGraphicsExtractor graphics, CallbackInfo ci) {
    // #else
    private void neoscripts$hud(GuiGraphicsExtractor graphics, net.minecraft.client.DeltaTracker delta, CallbackInfo ci) {
    // #endif
        ClientScreenRender.beginHud(graphics, overlayMessageString, overlayMessageTime);
    }

    // NeoForge splits the level into its own HUD layer.
    @com.llamalad7.mixinextras.injector.v2.WrapWithCondition(method = {"extractHotbarAndDecorations", "extractExperienceLevel"}, require = 1,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/contextualbar/ContextualBar;extractExperienceLevel(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;I)V"))
    private boolean neoscripts$level(GuiGraphicsExtractor graphics, net.minecraft.client.gui.Font font, int level) {
        return !ClientScreenRender.hidden("xpbar") && !ClientScreenRender.hidden("xplevel");
    }


    @Inject(method = "extractHearts", at = @At("HEAD"), cancellable = true)
    private void neoscripts$health(CallbackInfo ci) {
        if (ClientScreenRender.hidden("health")) ci.cancel();
    }

    @Inject(method = "extractFood", at = @At("HEAD"), cancellable = true)
    private void neoscripts$hunger(CallbackInfo ci) {
        if (ClientScreenRender.hidden("hunger")) ci.cancel();
    }

    @Inject(method = "extractArmor", at = @At("HEAD"), cancellable = true)
    private static void neoscripts$armor(CallbackInfo ci) {
        if (ClientScreenRender.hidden("armor")) ci.cancel();
    }

    @Inject(method = "extractAirBubbles", at = @At("HEAD"), cancellable = true)
    private void neoscripts$air(CallbackInfo ci) {
        if (ClientScreenRender.hidden("air")) ci.cancel();
    }

    @Inject(method = "extractVehicleHealth", at = @At("HEAD"), cancellable = true)
    private void neoscripts$mount(CallbackInfo ci) {
        if (ClientScreenRender.hidden("mount")) ci.cancel();
    }

    @Inject(method = "extractScoreboardSidebar", at = @At("HEAD"), cancellable = true)
    private void neoscripts$scoreboard(CallbackInfo ci) {
        if (ClientScreenRender.hidden("scoreboard")) ci.cancel();
    }

    @Inject(method = "extractBossOverlay", at = @At("HEAD"), cancellable = true)
    private void neoscripts$bossbar(CallbackInfo ci) {
        if (ClientScreenRender.hidden("bossbar")) ci.cancel();
    }

    @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
    private void neoscripts$crosshair(CallbackInfo ci) {
        if (ClientScreenRender.hidden("crosshair")) ci.cancel();
    }

    @Inject(method = "extractEffects", at = @At("HEAD"), cancellable = true)
    private void neoscripts$effects(CallbackInfo ci) {
        if (ClientScreenRender.hidden("effects")) ci.cancel();
    }

    @ModifyExpressionValue(method = "extractOverlayMessage", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;guiHeight()I"))
    private int neoscripts$actionBarHeight(int height) {
        return ClientScreenRender.actionBarHeight(height);
    }

    @Inject(method = "extractOverlayMessage", at = @At("HEAD"), cancellable = true)
    private void neoscripts$actionbar(CallbackInfo ci) {
        if (ClientScreenRender.hidden("actionbar")) ci.cancel();
    }

    @Inject(method = "extractTitle", at = @At("HEAD"), cancellable = true)
    private void neoscripts$title(CallbackInfo ci) {
        if (ClientScreenRender.hidden("title")) ci.cancel();
    }

    @Inject(method = "extractChat", at = @At("HEAD"), cancellable = true)
    private void neoscripts$chat(CallbackInfo ci) {
        if (ClientScreenRender.hidden("chat")) ci.cancel();
    }

    @Inject(method = "extractSelectedItemName", at = @At("HEAD"), cancellable = true)
    private void neoscripts$itemname(CallbackInfo ci) {
        if (ClientScreenRender.hidden("itemname")) ci.cancel();
    }

    @Inject(method = "extractItemHotbar", at = @At("HEAD"), cancellable = true)
    // #if MC_26_4
    //| private void neoscripts$hotbar(GuiGraphicsExtractor graphics, CallbackInfo ci) {
    // #else
    private void neoscripts$hotbar(GuiGraphicsExtractor graphics, net.minecraft.client.DeltaTracker delta, CallbackInfo ci) {
    // #endif
        if (ClientScreenRender.hidden("hotbar") || !ClientScreenRender.hotbar(graphics)) ci.cancel();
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

    @Inject(method = "extractDebugOverlay", at = @At("HEAD"), cancellable = true)
    private void neoscripts$debug(CallbackInfo ci) {
        if (ClientScreenRender.hidden("debug")) ci.cancel();
    }

    @Inject(method = "extractSubtitleOverlay", at = @At("HEAD"), cancellable = true)
    private void neoscripts$subtitles(CallbackInfo ci) {
        if (ClientScreenRender.hidden("subtitles")) ci.cancel();
    }

    @Inject(method = "extractCameraOverlays", at = @At("HEAD"), cancellable = true)
    private void neoscripts$camera(CallbackInfo ci) {
        if (ClientScreenRender.hidden("camera")) ci.cancel();
    }

    @Inject(method = "extractSleepOverlay", at = @At("HEAD"), cancellable = true)
    private void neoscripts$sleep(CallbackInfo ci) {
        if (ClientScreenRender.hidden("sleep")) ci.cancel();
    }

    @Inject(method = "extractDemoOverlay", at = @At("HEAD"), cancellable = true)
    private void neoscripts$demo(CallbackInfo ci) {
        if (ClientScreenRender.hidden("demo")) ci.cancel();
    }

    @Inject(method = "extractTextureOverlay", at = @At("HEAD"), cancellable = true)
    private void neoscripts$textures(CallbackInfo ci) {
        if (ClientScreenRender.hidden("textures")) ci.cancel();
    }

    @Inject(method = "extractSpyglassOverlay", at = @At("HEAD"), cancellable = true)
    private void neoscripts$spyglass(CallbackInfo ci) {
        if (ClientScreenRender.hidden("spyglass")) ci.cancel();
    }

    @Inject(method = "extractVignette", at = @At("HEAD"), cancellable = true)
    private void neoscripts$vignette(CallbackInfo ci) {
        if (ClientScreenRender.hidden("vignette")) ci.cancel();
    }

    @Inject(method = "extractPortalOverlay", at = @At("HEAD"), cancellable = true)
    private void neoscripts$portal(CallbackInfo ci) {
        if (ClientScreenRender.hidden("portal")) ci.cancel();
    }

    @Inject(method = "extractConfusionOverlay", at = @At("HEAD"), cancellable = true)
    private void neoscripts$confusion(CallbackInfo ci) {
        if (ClientScreenRender.hidden("confusion")) ci.cancel();
    }

    @Inject(method = "extractSavingIndicator", at = @At("HEAD"), cancellable = true)
    private void neoscripts$saving(CallbackInfo ci) {
        if (ClientScreenRender.hidden("saving")) ci.cancel();
    }
}
