package com.nekiplay.neoscripts.client.features.lua.objects.render

import com.nekiplay.neoscripts.client.features.lua.LuaClientScript
import com.nekiplay.neoscripts.client.utils.render.LuaPostEffects
import com.nekiplay.neoscripts.client.features.lua.ServerAssets
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaItemStack
import com.nekiplay.neoscripts.common.mixins.gui.ContainerBounds
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.world.item.ItemStack
import net.minecraft.world.entity.HumanoidArm
import imgui.ImGui
import net.minecraft.client.Minecraft
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction

internal class Shader2D(private val script: LuaClientScript, private val mode: Mode) : VarArgFunction() {
    enum class Mode { IMGUI, DRAW_LIST, HUD }

    companion object {
        private val reportedShaderErrors = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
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
            val images = MaskShaders.shaderImages(field("textures"), script.serverAssets)
            val params = MaskShaders.shaderVec4(field("params"), 0f, listOf("x", "y", "z", "w"))
            val color = MaskShaders.shaderVec4(field("color"), 1f, listOf("r", "g", "b", "a"))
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
            val fbWidth = target.width.toDouble()
            val fbHeight = target.height.toDouble()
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
}

internal object MaskShaders {
    private val shaderSamplerName = Regex("[A-Za-z_][A-Za-z0-9_]*")

    fun prepare(input: LuaValue, stack: ItemStack, assets: ServerAssets?, slot: Int? = null): LuaPostEffects.MaskEffect? {
        return prepareMask(input, assets) { condition ->
            val item = LuaItemStack(stack.copy())
            if (slot == null) condition.call(item) else condition.call(item, LuaValue.valueOf(slot))
        }
    }

    fun text(input: LuaValue, text: String, assets: ServerAssets?) =
        prepareMask(input, assets) { it.call(LuaValue.valueOf(text)) }

    private val sourceFields = listOf("source", "fragment", "frag", "fs", "fsh", "pixel", "compute", "comp", "cs", "csh")

    fun drawings(functions: Map<LuaValue, LuaValue>, world: Boolean, assets: () -> ServerAssets?,
                 swap: (LuaPostEffects.MaskEffect?) -> LuaPostEffects.MaskEffect?) =
        functions.mapValues { (key, function) ->
            val name = key.tojstring()
            if (!name.startsWith("render") || name in setOf("renderShader", "renderInventoryShader", "renderItemStack", "renderText")) function
            else object : VarArgFunction() {
                override fun invoke(args: Varargs): Varargs {
                    val n = args.narg()
                    val last = args.arg(n.coerceAtLeast(1))
                    // A model ID or file path can itself be the final string.
                    val modelIndex = if (!world) 3 else if (args.arg1().isnumber()) 4 else 2
                    val hasShader = n > (if (name == "renderModel") modelIndex else 1) && when {
                        last.istable() -> sourceFields.any { !last.rawget(it).isnil() }
                        else -> last.type() == TSTRING && !last.isnumber()
                    }
                    if (!hasShader) return function.invoke(args)
                    val effect = try {
                        prepareMask(last, assets()) { it.call(key) }
                    } catch (e: Exception) {
                        return varargsOf(FALSE, valueOf(e.message ?: "Drawing shader failed"))
                    }
                    val plain = varargsOf(Array(n - 1) { args.arg(it + 1) })
                    val previous = swap(effect)
                    try {
                        val result = function.invoke(plain)
                        if (!world && effect != null) LuaPostEffects.guiShape(effect)
                        return result
                    } finally {
                        swap(previous)
                    }
                }
            }
        }

    private fun prepareMask(input: LuaValue, assets: ServerAssets?,
                                   select: (LuaValue) -> LuaValue): LuaPostEffects.MaskEffect? {
        if (input.isnil()) return null
        fun field(name: String) = if (input.istable()) input.rawget(name) else LuaValue.NIL
        val condition = field("condition")
        if (!condition.isnil() && !select(condition.checkfunction()).toboolean()) return null
        val source = field("source").takeUnless { it.isnil() } ?: input
        fun size(name: String, default: Double) = field(name).optdouble(default).toFloat().also {
            require(it.isFinite() && it >= 0) { "Expected a non-negative finite $name" }
        }
        val prepass = field("prepass")
        val resolvedPrepass = if (prepass.isnil()) prepass else assets?.shaderSource(prepass) ?: prepass
        return LuaPostEffects.maskEffect(assets?.shaderSource(source) ?: source,
            shaderImages(field("textures"), assets),
            shaderVec4(field("params"), 0f, listOf("x", "y", "z", "w")),
            shaderVec4(field("color"), 1f, listOf("r", "g", "b", "a")),
            size("radius", 0.0), size("margin", 32.0), field("under").optboolean(false), resolvedPrepass)
    }

    class Inventory(private val script: LuaClientScript) : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val mc = Minecraft.getInstance()
            val screen = mc.gui.screen() as? AbstractContainerScreen<*>
            return try {
                val input = args.checkvalue(1)
                mc.player?.let { player ->
                    val center = mc.window.guiScaledWidth / 2
                    val y = mc.window.guiScaledHeight - 19
                    fun hotbar(stack: ItemStack, index: Int, x: Int) {
                        if (stack.isEmpty) return
                        val effect = prepare(input, stack, script.serverAssets, index) ?: return
                        LuaPostEffects.hotbarItem(effect, x, y)
                    }
                    // Hud.extractItemHotbar positions before the pickup animation.
                    for (i in 0..8) hotbar(player.inventory.getItem(i), i, center - 88 + 20 * i)
                    hotbar(player.offhandItem, 40, center + if (player.mainArm == HumanoidArm.RIGHT) -117 else 101)
                }
                if (screen == null) return TRUE
                val carried = screen.menu.carried
                if (!carried.isEmpty) {
                    prepare(input, carried, script.serverAssets, -1)?.let { LuaPostEffects.carriedItem(it) }
                }
                val bounds = screen as? ContainerBounds ?: return TRUE
                for (slot in screen.menu.slots) {
                    if (!slot.isActive || !slot.hasItem()) continue
                    val effect = prepare(input, slot.item, script.serverAssets, slot.index) ?: continue
                    LuaPostEffects.guiItem(effect, (bounds.`neoscripts$getLeft`() + slot.x).toFloat(),
                        (bounds.`neoscripts$getTop`() + slot.y).toFloat(), 1f)
                }
                TRUE
            } catch (e: Exception) {
                varargsOf(FALSE, valueOf(e.message ?: "Inventory shader failed"))
            }
        }
    }

    fun shaderVec4(value: LuaValue, default: Float, keys: List<String>): FloatArray {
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

    fun shaderImages(value: LuaValue, assets: ServerAssets?): Map<String, String> {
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
            name to (assets?.shaderImage(path) ?: path)
        }
    }
}
