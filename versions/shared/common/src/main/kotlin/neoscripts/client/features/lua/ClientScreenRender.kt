package com.nekiplay.neoscripts.client.features.lua

import com.nekiplay.neoscripts.ClientMain
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.world.inventory.ChestMenu
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue

object ClientScreenRender {
    @JvmStatic fun allow(screen: Screen): Boolean {
        val scripts = ClientMain.LUA_MANAGER?.scripts?.values ?: return true
        var allowed = true
        for (script in scripts) {
            if (script !is LuaClientScript || !script.tools.listens("ScreenRender")) continue
            val event = LuaTable().apply {
                set("screen", screen.javaClass.simpleName)
                set("className", screen.javaClass.name)
                set("title", screen.title.string)
                set("container", LuaValue.valueOf(screen is AbstractContainerScreen<*>))
                set("inventory", LuaValue.valueOf(screen is InventoryScreen || screen is CreativeModeInventoryScreen))
                set("chest", LuaValue.valueOf(screen is AbstractContainerScreen<*> && screen.menu is ChestMenu))
            }
            if (!script.tools.fire("ScreenRender", event)) allowed = false
        }
        // The normal GUI button pass will not replace the previous frame's hit boxes.
        if (!allowed) for (script in scripts) {
            if (script is LuaClientScript) script.guiButtons.clearHits()
        }
        return allowed
    }
}
