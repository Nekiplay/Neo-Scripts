package com.nekiplay.neoscripts.common.mixins.gui;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractContainerScreen.class)
public interface ContainerBounds {
    @Accessor("leftPos") int neoscripts$getLeft();
    @Accessor("topPos") int neoscripts$getTop();
    @Accessor("imageWidth") int neoscripts$getWidth();
    @Accessor("imageHeight") int neoscripts$getHeight();
}
