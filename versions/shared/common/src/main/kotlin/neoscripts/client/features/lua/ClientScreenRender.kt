package com.nekiplay.neoscripts.client.features.lua

import com.nekiplay.neoscripts.ClientMain
import com.nekiplay.neoscripts.client.sugar.getFormattedString
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaItemStack
import com.nekiplay.neoscripts.client.features.lua.objects.render.TwoRenderObject
import com.nekiplay.neoscripts.common.features.lua.luaFn
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.world.inventory.ChestMenu
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue

object ClientScreenRender {
    internal fun draw(script: LuaClientScript, name: String, graphics: GuiGraphicsExtractor, event: LuaTable): Boolean {
        val previous = TwoRenderObject.context
        try {
            TwoRenderObject.context = graphics
            event.set("renderer", script.guiButtons.renderer(graphics))
            return script.tools.fire(name, event)
        } finally {
            TwoRenderObject.context = previous
        }
    }

    private var hidden: Set<String> = emptySet()

    private var actionBarLift = 0

    @JvmStatic fun actionBarHeight(height: Int) = height - actionBarLift

    @JvmStatic fun hidden(element: String) = "all" in hidden || element in hidden

    @JvmStatic fun beginHud(graphics: GuiGraphicsExtractor, actionBar: Component?, ticks: Int) {
        hidden = emptySet()
        actionBarLift = 0
        var itemDistance = 0
        val scripts = ClientMain.LUA_MANAGER?.scripts?.values ?: return
        val player = Minecraft.getInstance().player ?: return
        var frame: MutableSet<String>? = null
        for (script in scripts) {
            if (script !is LuaClientScript || !script.tools.listens("HudRender")) continue
            val requested = mutableSetOf<String>()
            val event = LuaTable().apply {
                set("getTabPlayers", luaFn { HudLists.tabPlayers() })
                set("getSidebar", luaFn { HudLists.sidebar() })
                set("firstPerson", LuaValue.valueOf(Minecraft.getInstance().options.cameraType.isFirstPerson))
                val held = player.mainHandItem
                if (!held.isEmpty) set("heldItem", LuaItemStack(held.copy()))
                if (ticks > 0 && actionBar != null) {
                    set("actionBar", actionBar.getFormattedString())
                    set("actionBarTicks", ticks)
                }
                set("pinItemName", luaFn { args ->
                    itemDistance = maxOf(itemDistance, args.optint(1, 70))
                    LuaValue.NIL
                })
                set("hideEffect", luaFn { args ->
                    val id = net.minecraft.resources.Identifier.tryParse(args.checkjstring(1))
                        ?: return@luaFn LuaValue.FALSE
                    requested.add("effect:$id")
                    LuaValue.TRUE
                })
                set("hide", luaFn { args ->
                    requested.add(args.checkjstring(1))
                    LuaValue.NIL
                })
                set("health", LuaValue.valueOf(player.health.toDouble()))
                set("maxHealth", LuaValue.valueOf(player.maxHealth.toDouble()))
                set("absorption", LuaValue.valueOf(player.absorptionAmount.toDouble()))
                set("hunger", player.foodData.foodLevel)
                set("armor", player.armorValue)
                set("xp", LuaValue.valueOf(player.experienceProgress.toDouble()))
                set("level", player.experienceLevel)
            }
            draw(script, "HudRender", graphics, event)
            if (frame == null) frame = mutableSetOf()
            frame.addAll(requested)
        }
        hidden = frame ?: emptySet()
        if (itemDistance <= 0 || hidden("itemname")) return
        val stack = player.mainHandItem
        if (stack.isEmpty) return
        val font = Minecraft.getInstance().font
        val width = graphics.guiWidth()
        val height = graphics.guiHeight()
        val lines = font.split(stack.hoverName, (width - 12).coerceAtLeast(1))
        val step = font.lineHeight + 2
        val top = height - itemDistance.coerceAtMost(height) - (lines.size - 1) * step
        lines.forEachIndexed { index, line ->
            graphics.text(font, line, (width - font.width(line)) / 2, top + index * step, -1, true)
        }
        // Vanilla centers the action bar 68 pixels from the bottom.
        actionBarLift = (height - top + step - 68).coerceAtLeast(0)
        hidden = hidden + "itemname"
    }

    @JvmStatic fun hotbar(graphics: GuiGraphicsExtractor): Boolean {
        val scripts = ClientMain.LUA_MANAGER?.scripts?.values ?: return true
        val player = Minecraft.getInstance().player ?: return true
        var allowed = true
        for (script in scripts) {
            if (script !is LuaClientScript || !script.tools.listens("HotbarRender")) continue
            val event = LuaTable()
            event.set("selected", player.inventory.selectedSlot)
            if (!draw(script, "HotbarRender", graphics, event)) allowed = false
        }
        return allowed
    }

    @JvmStatic fun line(original: MutableComponent, index: Int): MutableComponent {
        val scripts = ClientMain.LUA_MANAGER?.scripts?.values ?: return original
        var result = original
        for (script in scripts) {
            if (script !is LuaClientScript || !script.tools.listens("ScoreboardLine")) continue
            val text = result.string
            val event = LuaTable()
            event.set("index", index)
            event.set("text", text)
            script.tools.fire("ScoreboardLine", event)
            val replacement = event.get("text").takeIf { it.isstring() }?.tojstring() ?: text
            if (replacement != text) result = Component.literal(replacement)
        }
        return result
    }

    @JvmStatic fun allow(screen: Screen, graphics: GuiGraphicsExtractor, x: Int, y: Int): Boolean {
        val scripts = ClientMain.LUA_MANAGER?.scripts?.values ?: return true
        var allowed = true
        for (script in scripts) {
            if (script !is LuaClientScript || !script.tools.listens("ScreenRender")) continue
            val event = LuaTable().apply {
                set("mouseX", x)
                set("mouseY", y)
                set("isCurrent", luaFn { LuaValue.valueOf(Minecraft.getInstance().gui.screen() === screen) })
                set("screen", screen.javaClass.simpleName)
                set("className", screen.javaClass.name)
                set("title", screen.title.string)
                set("container", LuaValue.valueOf(screen is AbstractContainerScreen<*>))
                set("inventory", LuaValue.valueOf(screen is InventoryScreen || screen is CreativeModeInventoryScreen))
                set("chest", LuaValue.valueOf(screen is AbstractContainerScreen<*> && screen.menu is ChestMenu))
            }
            if (!draw(script, "ScreenRender", graphics, event)) allowed = false
        }
        // The normal GUI button pass will not replace the previous frame's hit boxes.
        if (!allowed) for (script in scripts) {
            if (script is LuaClientScript) script.guiButtons.clearHits()
        }
        return allowed
    }
}
