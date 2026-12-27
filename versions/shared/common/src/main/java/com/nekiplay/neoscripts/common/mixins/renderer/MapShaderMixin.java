package com.nekiplay.neoscripts.common.mixins.renderer;

import com.nekiplay.neoscripts.client.utils.render.WorldShaders;
// #if MC_26_2
import net.minecraft.client.renderer.ItemInHandRenderer;
// #else
//| import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
// #endif
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// #if MC_26_2
@Mixin(ItemInHandRenderer.class)
// #else
//| @Mixin(FirstPersonHandsAndItemsRenderer.class)
// #endif
abstract class MapShaderMixin {
    // #if MC_26_4
    //| @Inject(method = "submitMap", at = @At("HEAD"))
    // #else
    @Inject(method = "renderMap", at = @At("HEAD"))
    // #endif
    // #if MC_26_2
    private void neo$beginMap(PoseStack pose, SubmitNodeCollector collector, int light, ItemStack stack, CallbackInfo ci) {
    // #else
    //| private void neo$beginMap(CallbackInfo ci) {
    // #endif
        WorldShaders.beginMapPlane();
    }

    // #if MC_26_4
    //| @Inject(method = "submitMap", at = @At("RETURN"))
    // #else
    @Inject(method = "renderMap", at = @At("RETURN"))
    // #endif
    // #if MC_26_2
    private void neo$endMap(PoseStack pose, SubmitNodeCollector collector, int light, ItemStack stack, CallbackInfo ci) {
    // #else
    //| private void neo$endMap(CallbackInfo ci) {
    // #endif
        WorldShaders.endMapPlane();
    }
}
