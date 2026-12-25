package com.nekiplay.neoscripts.common.mixins.renderer;

import com.nekiplay.neoscripts.client.utils.render.WorldShaders;
import net.minecraft.client.renderer.entity.state.ItemClusterRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemClusterRenderState.class)
abstract class DroppedItemShaderMixin implements WorldShaders.DroppedItem {
    @Unique private ItemStack neo$stack;

    @Inject(method = "extractItemGroupRenderState", at = @At("HEAD"))
    private void neo$rememberItem(Entity entity, ItemStack stack, ItemModelResolver resolver, CallbackInfo ci) {
        neo$stack = stack;
    }

    public ItemStack neo$stack() {
        return neo$stack;
    }
}
