package com.nekiplay.neoscripts.common.mixins.renderer;

import com.nekiplay.neoscripts.client.utils.render.WorldShaders;
import net.minecraft.client.renderer.ItemInHandRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
abstract class MapShaderMixin {
    @Inject(method = "renderMap", at = @At("HEAD"))
    private void neo$beginMap(PoseStack pose, SubmitNodeCollector collector, int light, ItemStack stack, CallbackInfo ci) {
        WorldShaders.beginMapPlane();
    }

    @Inject(method = "renderMap", at = @At("RETURN"))
    private void neo$endMap(PoseStack pose, SubmitNodeCollector collector, int light, ItemStack stack, CallbackInfo ci) {
        WorldShaders.endMapPlane();
    }
}
