package com.nekiplay.neoscripts.common.mixins;

import com.nekiplay.neoscripts.ClientMain;
import com.nekiplay.neoscripts.client.features.lua.LuaClientScript;
import com.nekiplay.neoscripts.client.features.lua.objects.misc.Textures;
import com.nekiplay.neoscripts.client.utils.render.LuaPostEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class GameRendererMixin {

    @Redirect(method = "renderItemInHand", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;renderAllFeatures(Lnet/minecraft/client/renderer/SubmitNodeStorage;)V"))
    private void neo$drawHands(FeatureRenderDispatcher dispatcher, SubmitNodeStorage storage) {
        com.nekiplay.neoscripts.client.utils.render.LuaPostEffects.drawHands(dispatcher, storage);
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void neo$releaseWorldShaders(CallbackInfo ci) {
        if (net.minecraft.client.Minecraft.getInstance().level == null) {
            com.nekiplay.neoscripts.client.utils.render.WorldShaders.beginFrame();
        }
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V"))
    private void neo$beforeGui(CallbackInfo ci) {
        LuaPostEffects.drawHudShaders(((GameRenderer) (Object) this).mainRenderTarget(), true);
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V", shift = At.Shift.AFTER))
    private void neo$afterGui(CallbackInfo ci) {
        LuaPostEffects.drawHudShaders(((GameRenderer) (Object) this).mainRenderTarget(), false);
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void runTickTail(CallbackInfo ci) {
        LuaPostEffects.clearHudShaders();
        try {
            Textures.onFrameRendered();
        } catch (Exception ignored) {
        }
        ClientMain.LUA_MANAGER.getScripts().forEach((name, script) -> {
            if (script instanceof LuaClientScript clientScript && clientScript.getImguiLib() != null) {
                clientScript.getImguiLib().onFrameRender();
            }
        });
    }
}