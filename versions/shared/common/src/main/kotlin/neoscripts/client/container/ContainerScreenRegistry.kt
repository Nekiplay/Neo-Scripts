package com.nekiplay.neoscripts.client.container

import com.nekiplay.neoscripts.common.container.DynamicContainerMenu
import net.minecraft.client.gui.screens.MenuScreens
import net.minecraft.world.inventory.MenuType

object ContainerScreenRegistry {
    @JvmStatic
    @Suppress("DEPRECATION")
    fun register(menuType: MenuType<DynamicContainerMenu>) {
        try {
            // #if MC_26_4
            //| val registry = net.minecraft.client.core.registries.BuiltInClientRegistries.MENU_SCREEN
            //| val key = net.minecraft.core.registries.BuiltInRegistries.MENU.getKey(menuType) ?: return
            //| val factory = MenuScreens.ScreenConstructor<DynamicContainerMenu, DynamicContainerScreen>(::DynamicContainerScreen)
            //| net.minecraft.core.Registry.register(registry, key, factory)
            // #else
            MenuScreens.register(menuType, ::DynamicContainerScreen)
            // #endif
        } catch (_: Exception) {}
    }
}
