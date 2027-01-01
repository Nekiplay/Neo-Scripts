package com.nekiplay.neoscripts.client.features.lua.objects.render

import com.nekiplay.neoscripts.client.features.lua.LuaClientScript
import com.mojang.blaze3d.platform.NativeImage
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaItemStack
import com.nekiplay.neoscripts.client.features.lua.InventoryDrawing
import com.nekiplay.neoscripts.client.features.lua.TextureDrawing
import com.nekiplay.neoscripts.ClientMain.mc
import net.minecraft.client.DeltaTracker
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.ItemStack
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.function.Supplier
import kotlin.math.atan2
import kotlin.math.sqrt


class TwoRenderObject(private val gui: GuiGraphicsExtractor, private val script: LuaClientScript): LuaValue() {
    private val scriptId = script.scriptName
    // Кэш для загруженных текстур с разделением по скриптам
    companion object {
        val textureCache = ConcurrentHashMap<String, MutableMap<String, Identifier>>()
        val textureCounter = AtomicInteger(0)

        var context: GuiGraphicsExtractor? = null
        var deltaTracker: DeltaTracker? = null

        // Очистка кэша для конкретного скрипта
        fun clearScriptCache(scriptId: String) {
            textureCache[scriptId]?.values?.forEach { identifier ->
                mc.textureManager.release(identifier)
            }
            textureCache.remove(scriptId)
        }

        // Полная очистка всех кэшей
        fun clearAllCaches() {
            textureCache.values.forEach { scriptCache ->
                scriptCache.values.forEach { identifier ->
                    mc.textureManager.release(identifier)
                }
            }
            textureCache.clear()
        }

        fun extractBeforeMiscOverlay(graphics: GuiGraphicsExtractor, deltaTracker: DeltaTracker?) {
            Companion.context = graphics
            Companion.deltaTracker = deltaTracker
        }
    }

    override fun call(): LuaValue {
        return this
    }

    private val functions: Map<LuaValue, LuaValue> by lazy {
        MaskShaders.drawings(hashMapOf(
            LuaValue.valueOf("getWindowScale") to GetWindowScaleFunction(),
            LuaValue.valueOf("getTextWidth") to GetTextWidthFunction(),
            LuaValue.valueOf("renderText") to RenderTextFunction(),
            LuaValue.valueOf("renderShader") to Shader2D(script, Shader2D.Mode.HUD),
            LuaValue.valueOf("renderModel") to object : VarArgFunction() {
                override fun invoke(args: Varargs): Varargs {
                    val ctx = context ?: return NIL
                    return renderModel(args, 3, 32.0, !script.fromServer, ::loadTexture) { faces, size, rotation ->
                        drawHudModel(ctx, args.checkdouble(1).toFloat(), args.checkdouble(2).toFloat(),
                            faces, size, rotation, shapeEffect)
                    }
                }
            },
            LuaValue.valueOf("renderImage") to RenderImageFunction(),
            LuaValue.valueOf("renderTexture") to TextureDrawing.renderTexture,
            LuaValue.valueOf("renderSprite") to TextureDrawing.renderSprite,
            LuaValue.valueOf("renderRect") to RenderRectFunction(),
            LuaValue.valueOf("renderLine") to RenderLineFunction(),
            LuaValue.valueOf("renderPolygon") to RenderPolygonFunction(),
            LuaValue.valueOf("renderCircle") to RenderCircleFunction(),
            LuaValue.valueOf("renderArc") to RenderArcFunction(),
            LuaValue.valueOf("renderRing") to RenderArcFunction(ArcShape.RING),
            LuaValue.valueOf("renderSector") to RenderArcFunction(ArcShape.SECTOR),
            LuaValue.valueOf("renderArcStroke") to RenderArcFunction(ArcShape.STROKE),
            LuaValue.valueOf("renderInventoryShader") to MaskShaders.Inventory(script),
            LuaValue.valueOf("renderTooltip") to InventoryDrawing.tooltip(gui),
            LuaValue.valueOf("renderItemStack") to RenderItemStackFunction()
        ) + drawFunctions(false, ::drawPath), false, { script.serverAssets }) { next -> shapeEffect.also { shapeEffect = next } }
    }

    private var shapeEffect: com.nekiplay.neoscripts.client.utils.render.LuaPostEffects.MaskEffect? = null

    private fun horizontalLine(ctx: GuiGraphicsExtractor, left: Int, right: Int, y: Int, color: Int) {
        fill(ctx, minOf(left, right), y, maxOf(left, right) + 1, y + 1, color)
    }

    private fun fill(ctx: GuiGraphicsExtractor, x: Int, y: Int, right: Int, bottom: Int, color: Int) {
        shapeEffect?.quad(ctx.pose(), x, y, right, bottom, color, null, 0f, 0f, 1f, 1f)
        ctx.fill(x, y, right, bottom, color)
    }

    private fun drawPath(path: DrawPath): Boolean {
        val ctx = context ?: return false
        if (path.filled) {
            fillPolygonScanlines(ctx, path.points.map { it.x to it.y }, path.color)
        } else {
            path.points.zipWithNext { a, b ->
                drawLine(ctx, Math.round(a.x).toInt(), Math.round(a.y).toInt(),
                    Math.round(b.x).toInt(), Math.round(b.y).toInt(), path.color, Math.round(path.width))
            }
        }
        return true
    }

    override fun get(key: LuaValue): LuaValue {
        if (key.type() != TSTRING) return NIL
        when (key.tojstring()) {
            "mouseX" -> return valueOf(mc.mouseHandler.getScaledXPos(mc.window).toInt())
            "mouseY" -> return valueOf(mc.mouseHandler.getScaledYPos(mc.window).toInt())
            "leftMouseDown" -> return valueOf(com.nekiplay.neoscripts.client.utils.misc.input.Input.isButtonPressed(0))
            "rightMouseDown" -> return valueOf(com.nekiplay.neoscripts.client.utils.misc.input.Input.isButtonPressed(1))
            "screenWidth" -> return valueOf(mc.window.guiScaledWidth)
            "screenHeight" -> return valueOf(mc.window.guiScaledHeight)
        }
        return functions[key] ?: NIL
    }

    private inner class GetTextWidthFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val text = args.arg1()
            if (text.isstring()) {
                val textRenderer: Font? = mc.font
                val width: Int? = textRenderer?.width(text.tojstring())
                if (width != null) {
                    return valueOf(width)
                }
            }
            return NIL
        }
    }

    private inner class GetWindowScaleFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val table = tableOf()
            val width: Int = mc.window.guiScaledWidth
            val height: Int = mc.window.guiScaledHeight

            table.set("width", width)
            table.set("height", height)
            // Logical window pixels match ImGui, even on a HiDPI framebuffer.
            table.set("screenWidth", mc.window.screenWidth)
            table.set("screenHeight", mc.window.screenHeight)
            return table
        }
    }

    private inner class RenderTextFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val ctx = context ?: return NIL

            val x = args.optint(1, 0)
            val y = args.optint(2, 0)
            val text = args.optjstring(3, "Empty")
            val red = args.optint(4, 255)
            val green = args.optint(5, 255)
            val blue = args.optint(6, 255)
            val alpha = args.optint(7, 255)
            val shadow = args.optboolean(8, true)
            val scale = args.optdouble(9, 1.0).toFloat()

            val color = (alpha and 0xFF shl 24) or
                    (red and 0xFF shl 16) or
                    (green and 0xFF shl 8) or
                    (blue and 0xFF)

            val textRenderer: Font? = mc.font
            if (textRenderer != null) {
                if (!args.arg(10).isnil()) {
                    try {
                        val effect = MaskShaders.text(args.arg(10), text, script.serverAssets)
                        if (effect != null && text.isNotEmpty()) {
                            com.nekiplay.neoscripts.client.utils.render.LuaPostEffects.guiText(
                                effect, textRenderer, text, ctx.pose(), x, y, scale, color, shadow)
                        }
                    } catch (e: Exception) {
                        return varargsOf(FALSE, valueOf(e.message ?: "Text shader failed"))
                    }
                }
                if (scale != 1.0f) {
                    ctx.pose().pushMatrix()
                    ctx.pose().translate(x.toFloat(), y.toFloat())
                    ctx.pose().scale(scale, scale)

                    ctx.text(textRenderer, text, 0, 0, color, shadow)

                    ctx.pose().popMatrix()
                } else {
                    ctx.text(textRenderer, text, x, y, color, shadow)
                }
            }
            return TRUE
        }
    }

    private inner class RenderImageFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val ctx = context ?: return NIL

            val path = args.optjstring(1, "") ?: return NIL
            if (path.isEmpty()) return NIL

            val x = args.optint(2, 0)
            val y = args.optint(3, 0)
            val width = args.optint(4, 0)
            val height = args.optint(5, 0)
            val u = args.optint(6, 0)
            val v = args.optint(7, 0)
            val regionWidth = args.optint(8, width)
            val regionHeight = args.optint(9, height)

            try {
                val identifier = loadTexture(path)
                if (identifier != null) {
                    shapeEffect?.quad(ctx.pose(), x, y, x + width, y + height, -1, identifier,
                        u.toFloat() / regionWidth, v.toFloat() / regionHeight,
                        (u + width).toFloat() / regionWidth, (v + height).toFloat() / regionHeight)
                    ctx.blit(
                        RenderPipelines.GUI_TEXTURED, identifier,
                        x, y,
                        u.toFloat(), v.toFloat(),
                        width, height,
                        regionWidth, regionHeight
                    )
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            return TRUE
        }
    }

    private inner class ClearImageCacheFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            // Очищаем кэш текстур только для текущего скрипта
            clearScriptCache(scriptId)
            return NIL
        }
    }

    /**
     * Загружает текстуру из файла и возвращает её Identifier
     */
    private fun loadTexture(path: String): Identifier? {
        val scriptCacheId = scriptId

        // Проверяем кэш для текущего скрипта
        val scriptCache = textureCache.getOrPut(scriptCacheId) { ConcurrentHashMap() }
        if (scriptCache.containsKey(path)) {
            return scriptCache[path]
        }

        try {
            val file = File(path)
            if (!file.exists() || !file.isFile) {
                return null
            }

            FileInputStream(file).use { inputStream ->
                val nativeImage = NativeImage.read(inputStream)

                // Используем правильный конструктор NativeImageBackedTexture
                val textureName = "neoscripts:texture_${scriptCacheId}_${textureCounter.getAndIncrement()}"
                val texture = DynamicTexture(
                    Supplier { textureName },
                    nativeImage
                )

                // Создаем идентификатор
                val identifier = Identifier.fromNamespaceAndPath("neoscripts", "texture_${scriptCacheId}_${textureCounter.get()}")
                // #if MC_26_4
                //| texture.register(mc.textureManager, identifier)
                // #else
                mc.textureManager.register(identifier, texture)
                // #endif

                // Сохраняем в кэш текущего скрипта
                scriptCache[path] = identifier

                return identifier
            }
        } catch (e: Exception) {
            e.printStackTrace()
            return null
        }
    }

    private inner class RenderLineFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val ctx = context ?: return NIL

            val x1 = args.optint(1, 0)
            val y1 = args.optint(2, 0)
            val x2 = args.optint(3, 0)
            val y2 = args.optint(4, 0)
            val red = args.optint(5, 255)
            val green = args.optint(6, 255)
            val blue = args.optint(7, 255)
            val alpha = args.optint(8, 255)
            val thickness = args.optint(9, 1)

            val color = (alpha and 0xFF shl 24) or
                    (red and 0xFF shl 16) or
                    (green and 0xFF shl 8) or
                    (blue and 0xFF)

            drawLine(ctx, x1, y1, x2, y2, color, thickness)
            return TRUE
        }
    }

    private fun drawLine(context: GuiGraphicsExtractor, x1: Int, y1: Int, x2: Int, y2: Int, color: Int, width: Int = 1) {
        val thickness = width.coerceAtLeast(1)
        val half = thickness / 2
        if (x1 == x2 && y1 == y2) {
            fill(context, x1 - half, y1 - half, x1 + half + 1, y1 + half + 1, color)
            return
        }
        if (y1 == y2) {
            fill(context, minOf(x1, x2), y1 - half, maxOf(x1, x2) + 1, y1 - half + thickness, color)
            return
        }
        if (x1 == x2) {
            fill(context, x1 - half, minOf(y1, y2), x1 - half + thickness, maxOf(y1, y2) + 1, color)
            return
        }

        // Transform one quad along the segment, including both endpoint pixel centers.
        val dx = x2.toDouble() - x1
        val dy = y2.toDouble() - y1
        val length = sqrt(dx * dx + dy * dy).toFloat()
        val pose = context.pose()
        pose.pushMatrix()
        try {
            pose.translate(x1 + 0.5f, y1 + 0.5f)
            pose.rotate(atan2(dy, dx).toFloat())
            pose.translate(-0.5f, -thickness * 0.5f)
            pose.scale(length + 1f, thickness.toFloat())
            fill(context, 0, 0, 1, 1, color)
        } finally {
            pose.popMatrix()
        }
    }

    private inner class RenderPolygonFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val ctx = context ?: return NIL

            val table = args.arg1()
            if (!table.istable()) return NIL

            val pointsTable = table.get("points")
            if (!pointsTable.istable()) return NIL

            val red = table.get("red").optint(255)
            val green = table.get("green").optint(255)
            val blue = table.get("blue").optint(255)
            val alpha = table.get("alpha").optint(255)

            val color = (alpha and 0xFF shl 24) or
                    (red and 0xFF shl 16) or
                    (green and 0xFF shl 8) or
                    (blue and 0xFF)

            val points = mutableListOf<Pair<Float, Float>>()
            var i = 1
            while (true) {
                val pointTable = pointsTable.get(i)
                if (pointTable.istable()) {
                    val x = pointTable.get("x").optdouble(0.0).toFloat()
                    val y = pointTable.get("y").optdouble(0.0).toFloat()
                    points.add(x to y)
                    i++
                } else {
                    break
                }
            }

            if (points.size >= 3) {
                drawPolygon(ctx, points, color)
            }
            return TRUE
        }
    }

    private inner class RenderCircleFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val ctx = context ?: return NIL
            val cx = args.optint(1, 0)
            val cy = args.optint(2, 0)
            val radius = args.optint(3, 0).coerceIn(0, 2048)
            if (radius == 0) return TRUE
            val red = args.optint(4, 255)
            val green = args.optint(5, 255)
            val blue = args.optint(6, 255)
            val alpha = args.optint(7, 255)
            val color = (alpha and 0xFF shl 24) or (red and 0xFF shl 16) or
                (green and 0xFF shl 8) or (blue and 0xFF)
            for (dy in -radius..radius) {
                val half = sqrt((radius.toDouble() * radius - dy.toDouble() * dy).coerceAtLeast(0.0)).toInt()
                horizontalLine(ctx, cx - half, cx + half, cy + dy, color)
            }
            return TRUE
        }
    }

    private enum class ArcShape { ARC, RING, SECTOR, STROKE }

    private inner class RenderArcFunction(private val shape: ArcShape = ArcShape.ARC) : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val ctx = context ?: return NIL
            val cx = args.optint(1, 0)
            val cy = args.optint(2, 0)
            val outer = args.optint(3, 0).coerceIn(0, 2048)
            val inner = when (shape) {
                ArcShape.SECTOR -> 0
                ArcShape.STROKE -> outer - args.optint(4, 1).coerceIn(0, outer)
                else -> args.optint(4, 0).coerceIn(0, outer)
            }
            val angleIndex = if (shape == ArcShape.SECTOR) 4 else 5
            val ring = shape == ArcShape.RING
            val turn = 2 * Math.PI
            val start = if (ring) 0.0 else args.optdouble(angleIndex, 0.0)
            val end = if (ring) turn else args.optdouble(angleIndex + 1, turn)
            if (inner == outer || !start.isFinite() || !end.isFinite() || end <= start) return TRUE
            val rgba = if (ring) 5 else angleIndex + 2
            fun channel(offset: Int) = args.optint(rgba + offset, 255) and 255
            val color = (channel(3) shl 24) or (channel(0) shl 16) or
                (channel(1) shl 8) or channel(2)

            // Draw complete rings without a seam or polygon allocation.
            if (end - start >= turn) {
                for (dy in -outer..outer) {
                    val half = sqrt((outer * outer - dy * dy).toDouble()).toInt()
                    val hole = inner * inner - dy * dy
                    if (hole <= 0) {
                        horizontalLine(ctx, cx - half, cx + half, cy + dy, color)
                    } else {
                        val edge = kotlin.math.ceil(sqrt(hole.toDouble())).toInt()
                        horizontalLine(ctx, cx - half, cx - edge, cy + dy, color)
                        horizontalLine(ctx, cx + edge, cx + half, cy + dy, color)
                    }
                }
                return TRUE
            }
            val polygon = ArrayList<Pair<Double, Double>>()
            val steps = maxOf(2, kotlin.math.ceil((end - start) * outer / 3.0).toInt().coerceAtMost(512))
            for (i in 0..steps) {
                val a = start + (end - start) * i / steps
                polygon.add(cx + kotlin.math.cos(a) * outer to cy + kotlin.math.sin(a) * outer)
            }
            if (inner > 0) {
                for (i in steps downTo 0) {
                    val a = start + (end - start) * i / steps
                    polygon.add(cx + kotlin.math.cos(a) * inner to cy + kotlin.math.sin(a) * inner)
                }
            } else {
                polygon.add(cx.toDouble() to cy.toDouble())
            }
            fillPolygonScanlines(ctx, polygon, color)
            return TRUE
        }
    }

    private fun fillPolygonScanlines(context: GuiGraphicsExtractor, points: List<Pair<Double, Double>>, color: Int) {
        if (points.size < 3) return
        val minY = kotlin.math.floor(points.minOf { it.second }).toInt()
        val maxY = kotlin.math.ceil(points.maxOf { it.second }).toInt()
        val intersections = ArrayList<Double>(points.size)
        for (y in minY..maxY) {
            intersections.clear()
            for (i in points.indices) {
                val (x1, y1) = points[i]
                val (x2, y2) = points[(i + 1) % points.size]
                if ((y1 <= y && y2 > y) || (y2 <= y && y1 > y)) {
                    intersections.add(x1 + (y - y1) * (x2 - x1) / (y2 - y1))
                }
            }
            intersections.sort()
            var i = 0
            while (i + 1 < intersections.size) {
                val left = kotlin.math.ceil(intersections[i]).toInt()
                val right = kotlin.math.floor(intersections[i + 1]).toInt()
                if (right >= left) horizontalLine(context, left, right, y, color)
                i += 2
            }
        }
    }

    private inner class RenderRectFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val ctx = context ?: return NIL

            val x = args.optint(1, 0)
            val y = args.optint(2, 0)
            val width = args.optint(3, 0)
            val height = args.optint(4, 0)
            val red = args.optint(5, 255)
            val green = args.optint(6, 255)
            val blue = args.optint(7, 255)
            val alpha = args.optint(8, 255)

            val color = (alpha and 0xFF shl 24) or
                    (red and 0xFF shl 16) or
                    (green and 0xFF shl 8) or
                    (blue and 0xFF)

            fill(ctx, x, y, x + width, y + height, color)
            return TRUE
        }
    }

    private fun drawPolygon(context: GuiGraphicsExtractor, points: List<Pair<Float, Float>>, color: Int) {
        if (points.size < 3) return

        // Кэшируем первую вершину
        val (x0, y0) = points[0]

        // Рисуем треугольники фана без повторных обращений к списку точек
        for (i in 1 until points.size - 1) {
            val (x1, y1) = points[i]
            val (x2, y2) = points[i + 1]

            // Fill the fan triangles without outlining their shared internal edges.
            fillTriangle(context, x0, y0, x1, y1, x2, y2, color)
        }
    }

    private inner class RenderItemStackFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            if (args.narg() < 3) return NIL
            val item = args.arg(3)
            val stack = if (item is LuaItemStack) item.stack else item.touserdata() as? ItemStack ?: return NIL
            if (stack.isEmpty) return FALSE
            val scale = args.optdouble(4, 1.0).toFloat()
            if (!scale.isFinite() || scale <= 0f) return FALSE
            val owner = args.arg(5).touserdata() as? LivingEntity
            val decorations = args.optboolean(6, false)
            val effect = try {
                MaskShaders.prepare(args.arg(7), stack, script.serverAssets)
            } catch (e: Exception) {
                return varargsOf(FALSE, valueOf(e.message ?: "Item shader failed"))
            }
            val pose = gui.pose()
            pose.pushMatrix()
            try {
                pose.translate(args.checkdouble(1).toFloat(), args.checkdouble(2).toFloat())
                pose.scale(scale, scale)
                // Keep the original stack and holder for component- and use-dependent models.
                if (owner != null) {
                    gui.item(owner, stack, 0, 0, 0)
                } else {
                    gui.fakeItem(stack, 0, 0)
                }
                if (effect != null) {
                    com.nekiplay.neoscripts.client.utils.render.LuaPostEffects.guiItem(
                        effect, pose.m20(), pose.m21(), pose.m00())
                }
                if (decorations) gui.itemDecorations(mc.font, stack, 0, 0)
            } finally {
                pose.popMatrix()
            }
            return TRUE
        }
    }

    private fun drawTriangle(context: GuiGraphicsExtractor,
                             x1: Float, y1: Float,
                             x2: Float, y2: Float,
                             x3: Float, y3: Float,
                             color: Int) {
        // Рисуем контур треугольника
        drawTriangleOutline(context, x1, y1, x2, y2, x3, y3, color)

        // Заливка треугольника
        fillTriangle(context, x1, y1, x2, y2, x3, y3, color)
    }

    private fun drawTriangleOutline(context: GuiGraphicsExtractor,
                                    x1: Float, y1: Float,
                                    x2: Float, y2: Float,
                                    x3: Float, y3: Float,
                                    color: Int) {
        // Рисуем три линии треугольника
        drawLine(context, x1.toInt(), y1.toInt(), x2.toInt(), y2.toInt(), color)
        drawLine(context, x2.toInt(), y2.toInt(), x3.toInt(), y3.toInt(), color)
        drawLine(context, x3.toInt(), y3.toInt(), x1.toInt(), y1.toInt(), color)
    }

    private fun fillTriangle(context: GuiGraphicsExtractor,
                             x1: Float, y1: Float,
                             x2: Float, y2: Float,
                             x3: Float, y3: Float,
                             color: Int) {
        // Оптимизированная заливка через scanline алгоритм
        val minY = minOf(y1, y2, y3).toInt()
        val maxY = maxOf(y1, y2, y3).toInt()

        for (y in minY..maxY) {
            val intersections = mutableListOf<Int>()

            // Находим пересечения с каждой стороной треугольника
            addIntersection(intersections, x1, y1, x2, y2, y.toFloat())
            addIntersection(intersections, x2, y2, x3, y3, y.toFloat())
            addIntersection(intersections, x3, y3, x1, y1, y.toFloat())

            if (intersections.size >= 2) {
                intersections.sort()
                for (i in 0 until intersections.size step 2) {
                    if (i + 1 < intersections.size) {
                        val ix1 = intersections[i]
                        val ix2 = intersections[i + 1]
                        horizontalLine(context, ix1, ix2, y, color)
                    }
                }
            }
        }
    }

    private fun addIntersection(intersections: MutableList<Int>,
                                x1: Float, y1: Float,
                                x2: Float, y2: Float,
                                y: Float) {
        if ((y1 <= y && y <= y2) || (y2 <= y && y <= y1)) {
            if (y1 != y2) {
                val x = x1 + (x2 - x1) * (y - y1) / (y2 - y1)
                intersections.add(x.toInt())
            }
        }
    }

    override fun typename(): String = "2d_renderer"
    override fun tojstring(): String = "2DRenderObject"
    override fun isnil(): Boolean = false
    override fun type(): Int {
        return TUSERDATA
    }
}
