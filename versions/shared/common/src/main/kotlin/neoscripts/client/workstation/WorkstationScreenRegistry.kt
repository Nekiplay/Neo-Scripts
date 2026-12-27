package com.nekiplay.neoscripts.client.workstation

import com.nekiplay.neoscripts.common.workstation.DynamicWorkstationMenu
import net.minecraft.client.gui.screens.MenuScreens
import net.minecraft.world.inventory.MenuType

object WorkstationScreenRegistry {
    @JvmStatic
    @Suppress("DEPRECATION")
    fun register(menuType: MenuType<DynamicWorkstationMenu>) {
        try {
            // #if MC_26_4
            //| val registry = net.minecraft.client.core.registries.BuiltInClientRegistries.MENU_SCREEN
            //| val key = net.minecraft.core.registries.BuiltInRegistries.MENU.getKey(menuType) ?: return
            //| val factory = MenuScreens.ScreenConstructor<DynamicWorkstationMenu, DynamicWorkstationScreen>(::DynamicWorkstationScreen)
            //| net.minecraft.core.Registry.register(registry, key, factory)
            // #else
            MenuScreens.register(menuType, ::DynamicWorkstationScreen)
            // #endif
        } catch (_: Exception) {}
    }
}
