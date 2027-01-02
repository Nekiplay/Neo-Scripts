package com.nekiplay.neoscripts.client.features.lua

import com.nekiplay.neoscripts.common.features.lua.luaFn
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaItemStack
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen
import net.minecraft.network.chat.Component
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ContainerInput
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue

internal object InventoryDrawing {
    private fun menu(carrying: Boolean = true): AbstractContainerMenu? {
        val mc = Minecraft.getInstance()
        val screen = mc.gui.screen() as? AbstractContainerScreen<*> ?: return null
        if (screen is CreativeModeInventoryScreen || screen is LocalMenuScreen) return null
        return mc.player?.containerMenu?.takeIf { it === screen.menu && it.carried.isEmpty != carrying }
    }

    private fun accepts(menu: AbstractContainerMenu, id: Int): Boolean {
        val slot = menu.slots.getOrNull(id) ?: return false
        val stack = menu.carried
        return slot.isActive && menu.canDragTo(slot) && slot.mayPlace(stack) &&
            AbstractContainerMenu.canItemQuickReplace(slot, stack, true) &&
            slot.item.count < slot.getMaxStackSize(stack)
    }

    val swapHotbar = luaFn { args ->
        val menu = menu(carrying = false) ?: return@luaFn LuaValue.FALSE
        val id = args.checkint(1)
        val button = args.checkint(2)
        val slot = menu.slots.getOrNull(id) ?: return@luaFn LuaValue.FALSE
        if (button !in 0..8 || !slot.isActive) return@luaFn LuaValue.FALSE
        val mc = Minecraft.getInstance()
        val player = mc.player ?: return@luaFn LuaValue.FALSE
        val mode = mc.gameMode ?: return@luaFn LuaValue.FALSE
        if (slot.container === player.inventory && slot.containerSlot == button) return@luaFn LuaValue.FALSE
        mode.handleContainerInput(menu.containerId, id, button, ContainerInput.SWAP, player)
        LuaValue.TRUE
    }

    val canDistribute = luaFn { args ->
        val id = args.checkint(1)
        LuaValue.valueOf(menu()?.let { accepts(it, id) } == true)
    }

    val distribute = luaFn { args ->
        val menu = menu() ?: return@luaFn LuaValue.FALSE
        val ids = args.checktable(1)
        val button = args.optint(2, 0)
        if (button !in 0..1 || ids.length() !in 1..menu.slots.size) return@luaFn LuaValue.FALSE
        val selected = linkedSetOf<Int>()
        for (i in 1..ids.length()) {
            val id = ids.get(i).checkint()
            if (accepts(menu, id)) selected.add(id)
            if (selected.size >= menu.carried.count) break
        }
        if (selected.isEmpty()) return@luaFn LuaValue.FALSE
        val mc = Minecraft.getInstance()
        val player = mc.player ?: return@luaFn LuaValue.FALSE
        val mode = mc.gameMode ?: return@luaFn LuaValue.FALSE
        // Send one complete drag only after filtering the destinations.
        fun send(stage: Int, id: Int) {
            mode.handleContainerInput(menu.containerId, id, AbstractContainerMenu.getQuickcraftMask(stage, button),
                ContainerInput.QUICK_CRAFT, player)
        }
        send(0, -999)
        for (id in selected) send(1, id)
        send(2, -999)
        LuaValue.TRUE
    }

    fun tooltip(gui: GuiGraphicsExtractor) = luaFn { args ->
        val mc = Minecraft.getInstance()
        val font = mc.font
        val width = mc.window.guiScaledWidth
        val height = mc.window.guiScaledHeight
        val x = args.checkint(1)
        val y = args.checkint(2)
        val source = args.arg(3)
        val style = args.opttable(4, null)
        fun color(key: String, fallback: Long) = (style?.get(key)?.optlong(fallback) ?: fallback).toInt()
        val content = when {
            source is LuaItemStack && !source.stack.isEmpty -> Screen.getTooltipFromItem(mc, source.stack)
            source.istable() -> (1..source.length().coerceAtMost(128)).map { Component.literal(source.get(it).checkjstring()) }
            else -> return@luaFn LuaValue.FALSE
        }
        if (content.isEmpty() || width < 32 || height < 32) return@luaFn LuaValue.FALSE
        val custom = style?.get("draw")?.takeIf { it.isfunction() }
        val icon = if (custom == null && source is LuaItemStack && width >= 52 &&
            style?.get("showItem")?.optboolean(true) != false) 20 else 0
        val limit = (style?.get("maxWidth")?.optint(240) ?: 240).coerceIn(16, width - 16 - icon)
        val step = font.lineHeight + 2
        if (custom != null) {
            // Keep the original glyph styles even when Lua rearranges or omits rows.
            val rows = LuaTable()
            var active = true
            for ((index, component) in content.withIndex()) {
                for (line in font.split(component, limit)) {
                    val text = StringBuilder()
                    line.accept { _, _, code -> text.appendCodePoint(code); true }
                    rows.set(rows.length() + 1, LuaTable().apply {
                        set("text", text.toString())
                        set("width", font.width(line))
                        set("sourceIndex", index + 1)
                        set("draw", luaFn drawLine@{ pos ->
                            if (!active) return@drawLine LuaValue.FALSE
                            gui.text(font, line, pos.checkint(1), pos.checkint(2), -1, pos.optboolean(3, false))
                            LuaValue.TRUE
                        })
                    })
                }
            }
            gui.nextStratum()
            try {
                custom.call(LuaTable().apply {
                    set("x", x)
                    set("y", y)
                    set("lineHeight", step)
                    set("lines", rows)
                })
            } finally {
                active = false
            }
            return@luaFn LuaValue.TRUE
        }
        val rows = content.flatMap { font.split(it, limit) }
        val capacity = (height - 16) / step
        val lines = rows.take(capacity).toMutableList()
        if (lines.isEmpty()) return@luaFn LuaValue.FALSE
        if (rows.size > capacity) lines[lines.lastIndex] = Component.literal("...").visualOrderText
        val w = lines.maxOf { font.width(it) } + 12 + icon
        val h = maxOf(lines.size * step, if (icon > 0) 16 else 0) + 10
        val left = (if (x + 12 + w < width) x + 12 else x - w - 10).coerceIn(1, maxOf(1, width - w - 2))
        val top = (y - 10).coerceIn(1, maxOf(1, height - h - 2))
        gui.nextStratum()
        gui.fill(left, top, left+w, top+h, color("border", 0xff486582))
        gui.fill(left+1, top+1, left+w-1, top+h-1, color("background", 0xff101929))
        gui.fill(left, top, left+2, top+h, color("accent", 0xff60ebd0))
        if (icon > 0 && source is LuaItemStack) gui.fakeItem(source.stack, left+6, top+5)
        for ((i, line) in lines.withIndex()) {
            gui.text(font, line, left+6+icon, top+5+i*step, -1, false)
        }
        LuaValue.TRUE
    }
}
