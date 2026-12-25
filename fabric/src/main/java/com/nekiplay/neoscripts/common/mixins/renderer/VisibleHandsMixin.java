package com.nekiplay.neoscripts.common.mixins.renderer;

import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ItemInHandRenderer.class)
public interface VisibleHandsMixin {
    @Accessor("mainHandItem") ItemStack neo$mainHand();
    @Accessor("offHandItem") ItemStack neo$offHand();
}
