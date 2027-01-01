package com.nekiplay.neoscripts.client.features.lua

import com.nekiplay.neoscripts.ClientMain
import com.nekiplay.neoscripts.client.utils.misc.input.KeyAction
import net.minecraft.client.Minecraft
import net.minecraft.client.input.InputWithModifiers
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.input.MouseButtonInfo
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue

object ClientKeybinds {
    private val blockedKeys = mutableSetOf<Int>()

    @JvmStatic fun cancel(window: Long, input: InputWithModifiers, action: KeyAction): Boolean {
        val mc = Minecraft.getInstance()
        if (window != mc.window.handle()) return false
        val key = input.input()
        if (input is KeyEvent) {
            if (action == KeyAction.Repeat) return key in blockedKeys
            blockedKeys.remove(key)
        }
        if (action != KeyAction.Press) return false
        val scripts = ClientMain.LUA_MANAGER?.scripts?.values ?: return false
        if (scripts.none { it is LuaClientScript && it.tools.listens("KeybindPress") }) return false
        val x = mc.mouseHandler.getScaledXPos(mc.window)
        val y = mc.mouseHandler.getScaledYPos(mc.window)
        val mouse = if (input is MouseButtonInfo) MouseButtonEvent(x, y, input) else null
        val screen = mc.gui.screen()?.javaClass?.simpleName
        var cancelled = false
        for (binding in mc.options.keyMappings) {
            if (binding.isUnbound) continue
            val matches = when {
                input is KeyEvent -> binding.matches(input)
                mouse != null -> binding.matchesMouse(mouse)
                else -> false
            }
            if (!matches) continue
            for (script in scripts) {
                if (script !is LuaClientScript || !script.tools.listens("KeybindPress")) continue
                val event = LuaTable().apply {
                    set("name", binding.name)
                    set("key", binding.translatedKeyMessage.string)
                    set("mouse", LuaValue.valueOf(mouse != null))
                    set("mouseX", x.toInt())
                    set("mouseY", y.toInt())
                    set("ctrl", LuaValue.valueOf(input.hasControlDown()))
                    set("shift", LuaValue.valueOf(input.hasShiftDown()))
                    set("alt", LuaValue.valueOf(input.hasAltDown()))
                    if (screen != null) set("screen", screen)
                }
                if (!script.tools.fire("KeybindPress", event)) cancelled = true
            }
        }
        if (cancelled && input is KeyEvent) blockedKeys.add(key)
        return cancelled
    }
}
