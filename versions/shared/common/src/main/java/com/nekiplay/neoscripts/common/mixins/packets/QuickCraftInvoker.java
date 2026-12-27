package com.nekiplay.neoscripts.common.mixins.packets;

import net.minecraft.world.inventory.AbstractContainerMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(AbstractContainerMenu.class)
public interface QuickCraftInvoker {
    @Invoker("resetQuickCraft")
    void neoScriptsResetQuickCraft();
}
