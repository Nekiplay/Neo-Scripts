package com.nekiplay.neoscripts.common.mixins.packets;

import net.minecraft.world.inventory.AnvilMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AnvilMenu.class)
public interface AnvilNameAccessor {
    @Accessor("itemName")
    String neoScriptsItemName();
}
