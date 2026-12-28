package com.nekiplay.neoscripts.client.features.lua.objects.misc.imgui

import com.mojang.blaze3d.pipeline.TextureTarget
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.textures.FilterMode
import com.nekiplay.neoscripts.client.features.lua.LuaClientScript
import com.nekiplay.neoscripts.client.features.lua.objects.render.MaskShaders
import com.nekiplay.neoscripts.client.imgui.GlyphAtlas
import com.nekiplay.neoscripts.client.imgui.TextureBindings
import com.nekiplay.neoscripts.client.utils.render.LuaPostEffects
import imgui.ImDrawData
import imgui.ImDrawList
import imgui.ImGui
import imgui.flag.ImGuiCol
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import kotlin.math.ceil

internal class ImGuiText(private val script: LuaClientScript) {
    private val atlas = GlyphAtlas()
    private val passes = mutableListOf<LuaPostEffects.TextPass>()
    private var texture = 0L

    private fun size(arg: LuaValue): Int {
        val n = arg.checkdouble()
        require(n in 1.0..128.0 && n == n.toInt().toDouble()) { "Expected integer font size 1..128" }
        return n.toInt()
    }

    fun measure(args: Varargs): Varargs {
        val text = args.checkjstring(1)
        val hide = args.optboolean(2, false)
        val wrap = args.optdouble(3, -1.0).toFloat()
        val bounds = if (args.arg(4).isnil()) ImGui.calcTextSize(text, hide, wrap)
            else ImGui.getFont().calcTextSizeA(size(args.arg(4)).toFloat(), Float.MAX_VALUE, wrap,
                if (hide) text.substringBefore("##") else text)
        return LuaValue.varargsOf(LuaValue.valueOf(ceil(bounds.x.toDouble())), LuaValue.valueOf(bounds.y.toDouble()))
    }

    fun draw(args: Varargs): Varargs {
        val x = args.optdouble(1, 0.0).toFloat()
        val y = args.optdouble(2, 0.0).toFloat()
        val text = args.optjstring(3, "")
        val color = ImGui.colorConvertFloat4ToU32(args.optint(4, 255) / 255f, args.optint(5, 255) / 255f,
            args.optint(6, 255) / 255f, args.optint(7, 255) / 255f)
        val pixels = if (args.arg(9).isnil()) ImGui.getFontSize() else size(args.arg(9))
        val list = ImGui.getBackgroundDrawList()
        return submit(args.arg(8), text, color, pixels, list, x, y, widget = false) {
            if (args.arg(9).isnil()) list.addText(x, y, color, text)
            else list.addText(ImGui.getFont(), pixels, x, y, color, text)
        }
    }

    fun widget(text: String, shader: LuaValue, color: Int = ImGui.getColorU32(ImGuiCol.Text)): Varargs {
        val pos = ImGui.getCursorScreenPos()
        return submit(shader, text, color, ImGui.getFontSize(), ImGui.getWindowDrawList(), pos.x, pos.y,
            widget = true) {
            ImGui.pushStyleColor(ImGuiCol.Text, color)
            try { ImGui.textUnformatted(text) } finally { ImGui.popStyleColor() }
        }
    }

    private fun submit(shader: LuaValue, text: String, color: Int, pixels: Int, list: ImDrawList,
                       x: Float, y: Float, widget: Boolean, plain: () -> Unit): Varargs {
        val success = if (widget) LuaValue.NIL else LuaValue.TRUE
        if (shader.isnil() || text.isEmpty()) {
            plain()
            return success
        }
        return try {
            fun field(key: String) = if (shader.istable()) shader.rawget(key) else LuaValue.NIL
            val condition = field("condition")
            if (!condition.isnil() && !condition.checkfunction().call(LuaValue.valueOf(text)).toboolean()) {
                plain()
                return success
            }
            val margin = field("margin").optdouble(4.0)
            require(margin in 0.0..128.0) { "Expected text shader margin 0..128" }
            val pad = ceil(margin).toInt()
            val source = field("source").takeUnless { it.isnil() } ?: shader
            val assets = script.serverAssets
            val resolved = assets?.shaderSource(source) ?: source
            val images = MaskShaders.shaderImages(field("textures"), assets)
            val params = MaskShaders.shaderVec4(field("params"), 0f, listOf("x", "y", "z", "w"))
            val rgba = FloatArray(4) { ((color ushr (8 * it)) and 255) / 255f }
            val font = ImGui.getFont()
            val bounds = font.calcTextSizeA(pixels.toFloat(), Float.MAX_VALUE, -1f, text)
            val w = ceil(bounds.x).toInt().coerceAtLeast(1)
            val h = ceil(bounds.y).toInt().coerceAtLeast(1)
            val pass = LuaPostEffects.TextPass(resolved, images, params, rgba, w, h, pad)
            if (texture == 0L) {
                val target = LuaPostEffects.prepareText(GlyphAtlas.WIDTH, GlyphAtlas.HEIGHT)
                texture = TextureBindings.INSTANCE.textureId(target.getColorTextureView()!!,
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST))
                check(texture != 0L) { "Unavailable text shader texture" }
            }
            val slot = atlas.add(font, pixels, text, w, h, pad)
            pass.place(slot.left(), slot.bottom())
            passes.add(pass)
            val u = slot.left().toFloat() / GlyphAtlas.WIDTH
            val v = slot.bottom().toFloat() / GlyphAtlas.HEIGHT
            list.addImage(texture, x - pad, y - pad, x + w + pad, y + h + pad,
                u, v + slot.height().toFloat() / GlyphAtlas.HEIGHT, u + slot.width().toFloat() / GlyphAtlas.WIDTH, v)
            if (widget) ImGui.dummy(w.toFloat(), h.toFloat())
            success
        } catch (e: Exception) {
            plain()
            LuaValue.varargsOf(LuaValue.FALSE, LuaValue.valueOf(e.message ?: "ImGui text shader failed"))
        }
    }

    fun flush(render: (TextureTarget, ImDrawData) -> Unit) {
        if (passes.isEmpty()) return
        render(LuaPostEffects.textMask(), atlas.draw())
        LuaPostEffects.shadeText(passes)
    }

    fun clear() {
        passes.clear()
        atlas.clear()
        texture = 0L
    }

    fun close() = atlas.close()
}
