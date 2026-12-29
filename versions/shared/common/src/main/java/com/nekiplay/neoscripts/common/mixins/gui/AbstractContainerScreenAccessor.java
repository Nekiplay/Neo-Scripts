package com.nekiplay.neoscripts.common.mixins.gui;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
// #if MC_26_4
//| import net.minecraft.client.gui.components.inventory.SlotWidget;
//| import org.spongepowered.asm.mixin.gen.Invoker;
// #else
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.gen.Accessor;
// #endif

@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {
    // #if MC_26_4
    //| @Invoker("getHoveredSlot")
    //| SlotWidget neoscripts$getHoveredSlotWidget();
    // #else
    @Accessor("hoveredSlot")
    Slot neoscripts$getHoveredSlot();
    // #endif
}
