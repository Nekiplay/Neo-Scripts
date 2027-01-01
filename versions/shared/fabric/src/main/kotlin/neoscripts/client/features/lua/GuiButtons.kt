package com.nekiplay.neoscripts.client.features.lua

import com.nekiplay.neoscripts.ClientMain
import com.nekiplay.neoscripts.client.features.lua.objects.render.TwoRenderObject
import com.nekiplay.neoscripts.common.mixins.gui.ContainerBounds
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.lib.OneArgFunction
// #if MC_26_2
import org.lwjgl.glfw.GLFW
// #else
//| import com.mojang.blaze3d.platform.InputConstants
// #endif
import kotlin.math.min
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList

class GuiButtons internal constructor(private val script: LuaClientScript, private val serverApi: ServerLuaApi? = null) {
    private val name = script.name
    private val callbacks = CopyOnWriteArrayList<LuaValue>()
    private val mouseCallbacks = CopyOnWriteArrayList<LuaValue>()
    private var screen: WeakReference<Screen>? = null
    private var hits = emptyList<Hit>()

    fun install(globals: LuaValue) {
        globals.set("registerGuiButtons", object : OneArgFunction() {
            override fun call(arg: LuaValue) = valueOf(arg.isfunction() && callbacks.addIfAbsent(arg))
        })
        globals.set("unregisterGuiButtons", object : OneArgFunction() {
            override fun call(arg: LuaValue) = valueOf(callbacks.remove(arg))
        })
        globals.set("registerMouseButtonEvent", object : OneArgFunction() {
            override fun call(arg: LuaValue) = valueOf(arg.isfunction() && mouseCallbacks.addIfAbsent(arg))
        })
        globals.set("unregisterMouseButtonEvent", object : OneArgFunction() {
            override fun call(arg: LuaValue) = valueOf(mouseCallbacks.remove(arg))
        })
    }

    fun clear() {
        callbacks.clear()
        mouseCallbacks.clear()
        clearHits()
    }

    internal fun clearHits() {
        hits = emptyList()
        screen = null
    }

    private data class Hit(val owner: LuaValue, val click: LuaValue, val x: Int, val y: Int, val w: Int, val h: Int) {
        fun contains(mx: Int, my: Int) = mx >= x && mx < x + w && my >= y && my < y + h
    }

    internal fun renderer(g: GuiGraphicsExtractor): LuaValue =
        TwoRenderObject(g, script).let { serverApi?.expose(it) ?: it }

    private fun draw(s: Screen, g: GuiGraphicsExtractor, mx: Int, my: Int) {
        val bounds = s as? ContainerBounds
        val frame = ArrayList<Hit>()
        val gui = LuaTable().apply {
            set("screen", s.javaClass.simpleName)
            set("className", s.javaClass.name)
            set("title", s.title.string)
            set("width", s.width)
            set("height", s.height)
            set("mouseX", mx)
            set("mouseY", my)
            set("container", LuaValue.valueOf(bounds != null))
            set("left", bounds?.`neoscripts$getLeft`() ?: 0)
            set("top", bounds?.`neoscripts$getTop`() ?: 0)
            set("imageWidth", bounds?.`neoscripts$getWidth`() ?: s.width)
            set("imageHeight", bounds?.`neoscripts$getHeight`() ?: s.height)
        }
        val renderer = renderer(g)
        val previous = TwoRenderObject.context
        TwoRenderObject.context = g
        try {
            for (callback in callbacks) {
                val button = object : OneArgFunction() {
                    var active = true
                    override fun call(arg: LuaValue): LuaValue {
                        if (!active || !arg.get("visible").optboolean(true)) return FALSE
                        val x = arg.get("x").checkint()
                        val y = arg.get("y").checkint()
                        val w = arg.get("width").optint(80)
                        val h = arg.get("height").optint(20)
                        if (w <= 0 || h <= 0) return FALSE
                        val enabled = arg.get("enabled").optboolean(true)
                        val hit = Hit(callback, if (enabled) arg.get("onClick") else NIL, x, y, w, h)
                        val hover = hit.contains(mx, my)
                        val custom = arg.get("draw")
                        if (custom.isfunction()) {
                            custom.call(renderer, arg, valueOf(hover))
                        } else {
                            fun color(key: String, default: Int) = arg.get(key).optlong(default.toLong()).toInt()
                            val bg = color("background", 0xED202530.toInt())
                            val fill = when {
                                !enabled -> color("disabledBackground", 0xCC303030.toInt())
                                hover -> color("hoverBackground", 0xFF36578A.toInt())
                                else -> bg
                            }
                            val border = color("border", if (hover && enabled) -1 else 0xFF79859A.toInt())
                            val b = arg.get("borderWidth").optint(1).coerceIn(0, minOf(w, h) / 2)
                            if (b > 0) {
                                g.fill(x, y, x + w, y + b, border)
                                g.fill(x, y + h - b, x + w, y + h, border)
                                g.fill(x, y + b, x + b, y + h - b, border)
                                g.fill(x + w - b, y + b, x + w, y + h - b, border)
                            }
                            g.fill(x + b, y + b, x + w - b, y + h - b, fill)
                            val text = arg.get("text").optjstring("")
                            val font = Minecraft.getInstance().font
                            val fg = color("textColor", if (enabled) -1 else 0xFF999999.toInt())
                            g.text(font, text, x + (w - font.width(text)) / 2, y + (h - font.lineHeight) / 2,
                                fg, arg.get("shadow").optboolean(true))
                        }
                        if (hover && arg.get("tooltip").isstring()) {
                            g.setTooltipForNextFrame(Component.literal(arg.get("tooltip").tojstring()), mx, my)
                        }
                        frame.add(hit)
                        return valueOf(hover)
                    }
                }
                gui.set("button", button)
                try {
                    callback.call(gui)
                } catch (e: Exception) {
                    ClientMain.LOGGER?.error("GUI buttons in $name", e)
                } finally {
                    button.active = false
                }
            }
        } finally {
            TwoRenderObject.context = previous
        }
        screen = WeakReference(s)
        hits = frame
    }

    companion object {
        private val captured = mutableSetOf<Int>()

        private fun layers() = ClientMain.LUA_MANAGER?.scripts?.values.orEmpty()
            .filterIsInstance<LuaClientScript>().map { it.guiButtons }
            .filter { it.callbacks.isNotEmpty() || it.mouseCallbacks.isNotEmpty() }.sortedBy { it.name }

        @JvmStatic fun render(s: Screen, g: GuiGraphicsExtractor, x: Int, y: Int) {
            if (Minecraft.getInstance().gui.screen() !== s) return
            val layers = layers()
            if (layers.isEmpty()) return
            g.nextStratum()
            for (layer in layers) layer.draw(s, g, x, y)
        }

        @JvmStatic fun mouse(window: Long, button: Int, action: Int): Boolean {
            val mc = Minecraft.getInstance()
            if (window != mc.window.handle()) return false
            val mouseX = mc.mouseHandler.getScaledXPos(mc.window).toInt()
            val mouseY = mc.mouseHandler.getScaledYPos(mc.window).toInt()
            for (layer in layers().asReversed()) {
                for (callback in layer.mouseCallbacks) {
                    try {
                        val result = callback.invoke(arrayOf(LuaValue.valueOf(button),
                            LuaValue.valueOf(when (action) {
                                // #if MC_26_2
                                GLFW.GLFW_PRESS -> "Press"
                                GLFW.GLFW_RELEASE -> "Release"
                                GLFW.GLFW_REPEAT -> "Repeat"
                                // #else
                                //| InputConstants.PRESS -> "Press"
                                //| InputConstants.RELEASE -> "Release"
                                //| InputConstants.REPEAT -> "Repeat"
                                // #endif
                                else -> "Unknown"
                            }), LuaValue.valueOf(mouseX), LuaValue.valueOf(mouseY))).arg1()
                        if (result.isboolean() && !result.toboolean()) return true
                    } catch (e: Exception) {
                        ClientMain.LOGGER?.error("Mouse callback in ${layer.name}", e)
                    }
                }
            }
            // #if MC_26_2
            if (action == GLFW.GLFW_RELEASE) return captured.remove(button)
            // #else
            //| if (action == InputConstants.RELEASE) return captured.remove(button)
            // #endif
            val s = mc.gui.screen() ?: return false
            // #if MC_26_2
            if (action != GLFW.GLFW_PRESS || mc.gui.overlay() != null) return false
            // #else
            //| if (action != InputConstants.PRESS || mc.gui.overlay() != null) return false
            // #endif
            val x = mouseX
            val y = mouseY
            for (layer in layers().asReversed()) {
                if (layer.screen?.get() !== s) continue
                val hit = layer.hits.lastOrNull { it.contains(x, y) && it.owner in layer.callbacks } ?: continue
                captured.add(button)
                try {
                    if (hit.click.isfunction()) hit.click.call(LuaValue.valueOf(button), LuaValue.valueOf(x), LuaValue.valueOf(y))
                } catch (e: Exception) {
                    ClientMain.LOGGER?.error("GUI button click in ${layer.name}", e)
                }
                return true
            }
            return false
        }
    }
}
