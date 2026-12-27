package com.nekiplay.neoscripts.common.mixins.renderer;

// #if MC_26_2
import net.minecraft.client.renderer.ItemInHandRenderer;
// #else
//| import net.minecraft.client.player.FirstPersonHandsAndItems;
// #endif
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// #if MC_26_2
@Mixin(ItemInHandRenderer.class)
// #else
//| @Mixin(FirstPersonHandsAndItems.class)
// #endif
public interface VisibleHandsMixin {
    @Accessor("mainHandItem") ItemStack neo$mainHand();
    @Accessor("offHandItem") ItemStack neo$offHand();
}
