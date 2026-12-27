package com.nekiplay.neoscripts.client.features.lua.objects.render

import com.nekiplay.neoscripts.client.features.lua.LuaClientScript
import com.nekiplay.neoscripts.client.utils.render.LuaPostEffects
import imgui.ImGui
import net.minecraft.client.Minecraft
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction

internal class Shader2D(private val script: LuaClientScript, private val mode: Mode) : VarArgFunction() {
    enum class Mode { IMGUI, DRAW_LIST, HUD }

    companion object {
        private val reportedShaderErrors = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        private val shaderSamplerName = Regex("[A-Za-z_][A-Za-z0-9_]*")
        private val shaderTargets2D = setOf("2d", "ui", "imgui", "hud")
    }

    override fun invoke(args: Varargs): Varargs {
        val rect = mode == Mode.DRAW_LIST || (mode == Mode.HUD && (args.narg() >= 4 || args.arg(2).isnumber()))
        return try {
            val first = args.arg1()
            val offset = if (!rect && first.isstring() && first.tojstring().lowercase() in shaderTargets2D &&
                args.narg() >= 2) 2 else 1
            val input = args.arg(offset)
            val option = args.arg(if (rect) 6 else offset + 1)
            val request = input.takeIf { it.istable() && !it.rawget("source").isnil() }
            require(rect || request == null || args.narg() == offset) {
                "Put all renderShader options in the source table"
            }
            val options = request ?: option.takeIf { it.istable() }
            fun field(key: String) = options?.rawget(key) ?: NIL
            val condition = field("condition").let { if (it.isnil() && option.isfunction()) option else it }
            require(condition.isnil() || condition.isfunction()) { "Expected a shader condition function" }
            if (condition.isfunction() && !condition.call().toboolean()) return TRUE

            val source = request?.rawget("source") ?: input
            val resolved = script.serverAssets?.shaderSource(source) ?: source
            val images = shaderImages(field("textures"))
            val params = shaderVec4(field("params"), 0f, listOf("x", "y", "z", "w"))
            val color = shaderVec4(field("color"), 1f, listOf("r", "g", "b", "a"))
            if (mode == Mode.IMGUI) {
                LuaPostEffects.use2D(resolved, images, params, color)
                return TRUE
            }
            val under = field("under").optboolean(false)
            if (!rect) {
                LuaPostEffects.addHudShader(resolved, images, null, 0f, 0f, params, color, under)
                return TRUE
            }
            val x = args.checkdouble(2)
            val y = args.checkdouble(3)
            val width = args.checkdouble(4)
            val height = args.checkdouble(5)
            require(x.isFinite() && y.isFinite() && width.isFinite() && height.isFinite()) { "Expected a finite rect" }
            require(width > 0 && height > 0) { "Expected a positive width and height" }
            val radius = field("radius").optdouble(0.0)
            val margin = field("margin").optdouble(32.0)
            require(radius.isFinite() && radius >= 0) { "Expected a non-negative radius" }
            require(margin.isFinite() && margin >= 0) { "Expected a non-negative margin" }

            val mc = Minecraft.getInstance()
            val target = mc.gameRenderer.mainRenderTarget()
            val io = if (mode == Mode.DRAW_LIST) ImGui.getIO() else null
            val displayWidth = io?.displaySizeX?.toDouble() ?: mc.window.guiScaledWidth.toDouble()
            val displayHeight = io?.displaySizeY?.toDouble() ?: mc.window.guiScaledHeight.toDouble()
            val fbWidth = target?.width?.toDouble() ?: displayWidth * (io?.displayFramebufferScaleX ?: 1f)
            val fbHeight = target?.height?.toDouble() ?: displayHeight * (io?.displayFramebufferScaleY ?: 1f)
            val sx = if (displayWidth > 0) fbWidth / displayWidth else 1.0
            val sy = if (displayHeight > 0) fbHeight / displayHeight else 1.0
            val bounds = floatArrayOf((x * sx).toFloat(), (fbHeight - (y + height) * sy).toFloat(),
                (width * sx).toFloat(), (height * sy).toFloat())
            val pixelRadius = (radius * (sx + sy) * 0.5).toFloat()
            val pixelMargin = (margin * (sx + sy) * 0.5).toFloat()
            if (mode == Mode.HUD) {
                LuaPostEffects.addHudShader(resolved, images, bounds, pixelRadius, pixelMargin, params, color, under)
            } else {
                LuaPostEffects.add2DEffect(resolved, images, bounds, pixelRadius, pixelMargin, params, color, under)
            }
            TRUE
        } catch (e: Exception) {
            val message = e.message ?: "Shader load failed"
            reportShaderError(if (rect) "2d_effect" else "2d", message, e)
            varargsOf(FALSE, valueOf(message))
        }
    }

    private fun reportShaderError(target: String, message: String, failure: Exception) {
        if (!message.startsWith("GLSL compilation/link failed") &&
            reportedShaderErrors.add("${script.scriptName}:$message")) {
            com.mojang.logging.LogUtils.getLogger().error(
                "renderShader failed for target '{}' in '{}': {}", target, script.scriptName, message, failure
            )
        }
    }

    private fun shaderVec4(value: LuaValue, default: Float, keys: List<String>): FloatArray {
        val result = floatArrayOf(default, default, default, default)
        if (value.isnil()) return result
        val table = value.checktable()
        for (i in 0 until 4) {
            val indexed = table.get(i + 1)
            val named = table.get(keys[i])
            val number = when {
                indexed.isnumber() -> indexed
                named.isnumber() -> named
                else -> null
            }
            if (number != null) {
                val f = number.tofloat()
                require(f.isFinite()) { "Shader uniform value must be finite" }
                result[i] = f
            }
        }
        return result
    }

    private fun shaderImages(value: LuaValue): Map<String, String> {
        if (value.isnil()) return emptyMap()
        val table = value.checktable()
        val keys = table.keys()
        require(keys.size <= 8) { "Expected at most 8 named textures" }
        return keys.associate { key ->
            val name = key.checkjstring()
            require(shaderSamplerName.matches(name) && !name.startsWith("gl_") &&
                name != "InSampler" && name != "DepthSampler" && name != "SceneSampler") {
                "Invalid or reserved sampler: $name"
            }
            val path = table.rawget(key).checkjstring()
            name to (script.serverAssets?.shaderImage(path) ?: path)
        }
    }
}
