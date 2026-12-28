package com.nekiplay.neoscripts.client.features.lua.objects.render

import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaItemStack
import net.minecraft.client.renderer.item.ItemStackRenderState
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import com.nekiplay.neoscripts.ClientMain.mcSafe as mc
import com.nekiplay.neoscripts.client.utils.render.primitive.PrimitiveCollector
import com.nekiplay.neoscripts.client.sugar.isBlock
import com.nekiplay.neoscripts.client.sugar.isBlockPos
import com.nekiplay.neoscripts.client.sugar.isBox
import com.nekiplay.neoscripts.client.sugar.isVector
import com.nekiplay.neoscripts.client.sugar.toBlock
import com.nekiplay.neoscripts.client.sugar.toBlockPos
import com.nekiplay.neoscripts.client.sugar.toBox
import com.nekiplay.neoscripts.client.sugar.toVector
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaBlockState
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaBlockPos
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaVector3d
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.phys.LuaBox
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.util.CommonColors
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction
import java.io.File
import com.nekiplay.neoscripts.client.utils.render.LuaPostEffects
import com.nekiplay.neoscripts.client.utils.render.OutlineDepth
import com.nekiplay.neoscripts.client.utils.render.ShaderTarget
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity
import net.minecraft.world.entity.Mob
import com.nekiplay.neoscripts.client.utils.render.primitive.PrimitiveCollectorImpl
import net.minecraft.client.renderer.entity.state.*
import com.nekiplay.neoscripts.common.mixins.renderer.VisibleHandsMixin
import com.nekiplay.neoscripts.client.sugar.toEntity
import com.nekiplay.neoscripts.client.utils.render.WorldShaders
import java.io.FileInputStream
import java.util.LinkedHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Supplier

class WorldRendererObject(private val context: PrimitiveCollector?): LuaValue() {
    private var requestAssets: com.nekiplay.neoscripts.client.features.lua.ServerAssets? = null
    internal fun forRequest(assets: com.nekiplay.neoscripts.client.features.lua.ServerAssets) =
        WorldRendererObject(context).also { it.requestAssets = assets }

    companion object {
        private val graphicsTargets = setOf("sky", "player_armor", "horse_armor", "saddle", "world",
            "block_outline", "held_outline", "hand_outline", "hand_item_outline", "outline", "mob_outline")
        private val samplerName = Regex("[A-Za-z_][A-Za-z0-9_]*")
        private val skyFaces = setOf("left", "front", "right", "back", "up", "down")
        private val cubeFragment = LuaValue.valueOf("""#version 330
uniform sampler2D left;
uniform sampler2D front;
uniform sampler2D right;
uniform sampler2D back;
uniform sampler2D up;
uniform sampler2D down;
in vec2 texCoord;
out vec4 fragColor;
void main() {
    vec2 grid = texCoord * vec2(4.0, 3.0);
    vec2 uv = fract(grid);
    if (grid.y < 1.0) fragColor = texture(up, uv);
    else if (grid.y >= 2.0) fragColor = texture(down, uv);
    else if (grid.x < 1.0) fragColor = texture(left, uv);
    else if (grid.x < 2.0) fragColor = texture(front, uv);
    else if (grid.x < 3.0) fragColor = texture(right, uv);
    else fragColor = texture(back, uv);
}
""")
        private val globalShaderTargets = setOf("world", "sky", "hands", "items", "held", "third_person_held",
            "ground", "map", "hand_outline", "hand_item_outline")
        private const val GLYPH_CACHE_MAX = 256
        private val reportedShaderErrors = ConcurrentHashMap.newKeySet<String>()

        private val glyphCache = object : LinkedHashMap<String, Font.PreparedText>(GLYPH_CACHE_MAX, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Font.PreparedText>): Boolean {
                return size > GLYPH_CACHE_MAX
            }
        }

        fun clearGlyphCache() {
            synchronized(glyphCache) {
                glyphCache.clear()
            }
        }
    }

    private fun getOrPrepareGlyphs(text: String, color: Int): Font.PreparedText {
        val key = "$text|$color"

        synchronized(glyphCache) {
            glyphCache[key]?.let { return it }
        }

        val font = mc.font
        val formatted = Component.literal(text).getVisualOrderText()
        val xOffset = -font.width(formatted) / 2f
        val glyphs = font.prepareText(formatted, xOffset, 0.5f, color, false, false, 0)

        synchronized(glyphCache) {
            glyphCache[key] = glyphs
        }
        return glyphs
    }

    override fun call(): LuaValue {
        return this
    }

    private val functions: Map<LuaValue, LuaValue> by lazy {
        MaskShaders.drawings(hashMapOf(
            LuaValue.valueOf("renderShader") to object : VarArgFunction() {
                override fun invoke(args: Varargs): Varargs {
                    val first = if (args.arg1() === this@WorldRendererObject) 2 else 1
                    val target = args.arg(first)
                    val entity = target.toEntity()
                    if (entity != null && entity !is net.minecraft.world.entity.LivingEntity)
                        return varargsOf(FALSE, valueOf("Expected a living entity or target group"))
                    return try {
                        val stage = if (entity == null) shaderTarget(target.checkjstring()) else null
                        val second = args.arg(first + 1)
                        // A bare stage table stays valid. Only an explicit source field starts a request.
                        val request = if (second.istable() && !second.rawget("source").isnil()) second else null
                        require(request == null || args.narg() == first + 1) {
                            "Put all renderShader options in the source table"
                        }
                        val input = request?.rawget("source") ?: second
                        val prepass = request?.rawget("prepass") ?: NIL
                        if (!prepass.isnil()) {
                            require(stage == "held_outline" && prepass.type() == LuaValue.TSTRING && input.type() == LuaValue.TSTRING) {
                                "prepass requires held_outline and two fragment shader strings"
                            }
                        }
                        val option = args.arg(first + 2)
                        val depthOption = request?.rawget("depth")
                            ?: if (stage == "block_outline" && option.istable()) option.rawget("depth") else NIL
                        require(depthOption.isnil() || stage == "block_outline" || stage == "outline" || stage == "mob_outline") {
                            "depth is supported for block_outline, outline and mob_outline"
                        }
                        val depth = OutlineDepth.parse(depthOption)

                        val selector = request?.rawget("select") ?: option
                        val global = stage in globalShaderTargets
                        val shortCondition = global && option.isfunction() && args.arg(first + 3).isnil()
                        val condition = request?.rawget("condition") ?: if (shortCondition) option else args.arg(first + 3)
                        require(condition.isnil() || condition.isfunction()) { "Expected a shader condition function" }
                        if (global && condition.isfunction() && !condition.call().toboolean()) return TRUE
                        fun layout() = if (shortCondition) "auto" else (request?.rawget("layout") ?: option).optjstring("auto")
                        val cube = stage == "sky" && input.istable() && skyFaces.any { !input.rawget(it).isnil() }
                        val textures = request?.rawget("textures") ?: NIL
                        require(!cube || (textures.isnil() && layout() != "repeat")) {
                            "Six sky faces use the cross layout and supply their own textures"
                        }
                        val images = if (cube) shaderImages(input) else shaderImages(textures)
                        if (cube) require(images.keys == skyFaces) { "Expected sky faces: left, front, right, back, up, down" }
                        if (images.isNotEmpty()) require(stage in graphicsTargets) { "This target accepts a single image only" }
                        val source = if (cube) cubeFragment else requestAssets?.shaderSource(input) ?: input
                        when (stage) {
                            "world", "hand_outline", "hand_item_outline" -> LuaPostEffects.use(stage, source, images)
                            "block_outline" -> {
                                val options = (request ?: option).checktable()
                                val ids = options.get("blocks").checktable()
                                val blocks = (1..ids.length()).map { i ->
                                    val id = Identifier.parse(ids.get(i).checkjstring())
                                    BuiltInRegistries.BLOCK.get(id).orElseThrow {
                                        IllegalArgumentException("Unknown block: $id")
                                    }.value()
                                }.toSet()
                                require(blocks.isNotEmpty()) { "Expected a non-empty blocks list" }
                                val radius = options.get("radius").optint(16)
                                require(radius > 0) { "Expected a positive block radius" }
                                val separate = options.get("separate").optboolean(false)
                                val mode = options.get("model")
                                val model = when {
                                    mode.isnil() -> "resource"
                                    mode.isboolean() -> if (mode.toboolean()) "resource" else "cube"
                                    else -> mode.checkjstring()
                                }
                                require(model in setOf("resource", "vanilla", "cube")) {
                                    "Expected model = resource, vanilla or cube"
                                }
                                require(condition.isnil() || condition.isfunction()) { "Expected a block condition" }
                                val camera = (context as PrimitiveCollectorImpl).worldState().cameraRenderState
                                LuaPostEffects.selectBlocks(source, images, camera, blocks, radius, separate, model, depth) { state, pos ->
                                    condition.isnil() || condition.call(LuaBlockState(state), LuaBlockPos(pos)).toboolean()
                                }
                            }
                            "held_outline" -> {
                                val select = selector.checkfunction()
                                // #if MC_26_2
                                val hands = mc.gameRenderer.itemInHandRenderer as VisibleHandsMixin
                                // #else
                                //| val hands = mc.player!!.firstPersonHandsAndItems() as VisibleHandsMixin
                                // #endif
                                fun mask(stack: ItemStack, slot: String): Int {
                                    if (stack.isEmpty) return 0
                                    val item = LuaItemStack(stack.copy())
                                    if (condition.isfunction() && !condition.call(item, valueOf(slot)).toboolean()) return 0
                                    val result = select.invoke(varargsOf(arrayOf(item, valueOf(slot))))
                                    return maskFromResult(result) ?: 0
                                }
                                val main = mask(hands.`neo$mainHand`(), "main")
                                val off = mask(hands.`neo$offHand`(), "off")
                                if (main != 0 || off != 0) {
                                    if (prepass.isnil()) {
                                        LuaPostEffects.use(stage, source, images)
                                    } else {
                                        require("SceneSampler" !in images) { "SceneSampler is the original held mask" }
                                        LuaPostEffects.useHeldPasses(requestAssets?.shaderSource(prepass) ?: prepass, source, images)
                                    }
                                    LuaPostEffects.selectHands(main, off)
                                }
                            }
                            "outline", "mob_outline" -> {
                                val select = selector.checkfunction()
                                val states = (context as PrimitiveCollectorImpl).worldState().entityRenderStates
                                val selected = states.mapNotNull { state ->
                                    val targetValue: LuaValue = if (stage == "mob_outline") {
                                        val id = (state as? ShaderTarget)?.`neo$entityId`() ?: return@mapNotNull null
                                        val mob = mc.level?.getEntity(id) as? Mob ?: return@mapNotNull null
                                        LuaEntity(mob)
                                    } else {
                                        if (state !is ItemEntityRenderState) return@mapNotNull null
                                        val stack = (state as WorldShaders.DroppedItem).`neo$stack`()
                                        LuaItemStack(stack.copy())
                                    }
                                    if (condition.isfunction() && !condition.call(targetValue).toboolean()) return@mapNotNull null
                                    val mask = maskFromResult(select.invoke(varargsOf(arrayOf(targetValue)))) ?: return@mapNotNull null
                                    state to mask
                                }
                                if (selected.isNotEmpty()) {
                                    LuaPostEffects.useOutline(source, images, depth)
                                    selected.forEach { (state, color) -> state.outlineColor = color }
                                }
                            }
                            "sky" -> WorldShaders.bindSurface(stage, source, if (cube) "cross" else layout(), null, images)
                            "player_armor", "horse_armor", "saddle" -> {
                                require(condition.isnil() || condition.isfunction()) { "Expected an equipment condition" }
                                val selected = if (condition.isnil()) null else selectEquipment(stage, condition)
                                WorldShaders.bindSurface(stage, source, layout(), selected, images)
                            }
                            "players", "mobs" -> {
                                if (condition.isfunction()) {
                                    val states = (context as PrimitiveCollectorImpl).worldState().entityRenderStates
                                    states.forEach { state ->
                                        val shaderTarget = state as? ShaderTarget ?: return@forEach
                                        val isPlayer = state is net.minecraft.client.renderer.entity.state.AvatarRenderState
                                        if ((stage == "players") != isPlayer) return@forEach
                                        val targetEntity = mc.level?.getEntity(shaderTarget.`neo$entityId`())
                                            ?: return@forEach
                                        if (condition.call(LuaEntity(targetEntity)).toboolean())
                                            WorldShaders.bind(targetEntity.getId(), source.checkjstring(), layout())
                                    }
                                } else {
                                    WorldShaders.bind(stage, source.checkjstring(), layout())
                                }
                            }
                            else -> {
                                if (entity != null && condition.isfunction() &&
                                    !condition.call(LuaEntity(entity)).toboolean())
                                    WorldShaders.unbind(entity.id)
                                else WorldShaders.bind(entity?.id ?: stage, source.checkjstring(), layout())
                            }
                        }
                        TRUE
                    } catch (e: Exception) {
                        val message = e.message ?: "Shader load failed"
                        if (!message.startsWith("GLSL compilation/link failed") &&
                            reportedShaderErrors.add("${target}:${message}")) {
                            com.mojang.logging.LogUtils.getLogger().error("renderShader failed for target '{}': {}", target, message, e)
                        }
                        varargsOf(FALSE, valueOf(message))
                    }
                }
            },
            LuaValue.valueOf("renderFilled") to RenderFilledFunction(),
            LuaValue.valueOf("renderFilledCircle") to RenderFilledCircleFunction(),
            LuaValue.valueOf("renderOutline") to RenderOutlineFunction(),
            LuaValue.valueOf("renderOutlineCircle") to RenderOutlineCircleFunction(),
            LuaValue.valueOf("renderCylinder") to RenderCylinderFunction(),
            LuaValue.valueOf("renderSphere") to RenderSphereFunction(),
            LuaValue.valueOf("renderItemStack") to RenderItemFunction(),
            LuaValue.valueOf("renderText") to RenderTextFunction(),
            LuaValue.valueOf("renderLinesFromPoints") to RenderLinesFromPointsFunction(),
            LuaValue.valueOf("renderLineFromCursor") to RenderLineFromCursorFunction(),
            LuaValue.valueOf("renderModel") to object : VarArgFunction() {
                override fun invoke(args: Varargs): Varargs {
                    val collector = context ?: return NIL
                    val (pos, i) = parseVec3(args) ?: return NIL
                    return renderModel(args, i, 1.0, requestAssets == null, ::loadTexture) { faces, scale, rotation ->
                        collector.submitModel(ModelDraw(faces, pos, scale, rotation, args.optboolean(i + 6, false)))
                    }
                }
            },
            LuaValue.valueOf("renderImage") to RenderImageFunction(),
            LuaValue.valueOf("renderQuad") to SubmitQuadFunction(),
            LuaValue.valueOf("renderHologramBlock") to RenderHologramBlockFunction()
        ) + drawFunctions(true, ::drawPath), true, { requestAssets }) { context?.swapEffect(it) }
    }

    // Evaluate Lua during extraction. The equipment layers submit these same render-state stacks.
    private fun selectEquipment(stage: String, condition: LuaValue): Set<ItemStack> {
        val selected = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<ItemStack, Boolean>())
        val states = (context as PrimitiveCollectorImpl).worldState().entityRenderStates
        for (state in states) {
            fun checkPiece(stack: ItemStack) {
                if (stack.isEmpty) return
                val id = (state as? ShaderTarget)?.`neo$entityId`() ?: return
                val owner = mc.level?.getEntity(id) ?: return
                if (condition.call(LuaItemStack(stack.copy()), LuaEntity(owner)).toboolean()) selected.add(stack)
            }
            when (stage) {
                "player_armor" -> if (state is AvatarRenderState) {
                    checkPiece(state.headEquipment)
                    checkPiece(state.chestEquipment)
                    checkPiece(state.legsEquipment)
                    checkPiece(state.feetEquipment)
                }
                "horse_armor" -> if (state is EquineRenderState) checkPiece(state.bodyArmorItem)
                "saddle" -> when (state) {
                    is EquineRenderState -> checkPiece(state.saddle)
                    is CamelRenderState -> checkPiece(state.saddle)
                    is PigRenderState -> checkPiece(state.saddle)
                    is StriderRenderState -> checkPiece(state.saddle)
                    is NautilusRenderState -> checkPiece(state.saddle)
                }
            }
        }
        return selected
    }

    private fun shaderImages(value: LuaValue): Map<String, String> {
        if (value.isnil()) return emptyMap()
        val table = value.checktable()
        val keys = table.keys()
        require(keys.size <= 8) { "Expected at most 8 named textures" }
        return keys.associate { key ->
            val name = key.checkjstring()
            require(samplerName.matches(name) && !name.startsWith("gl_") &&
                name != "InSampler" && name != "DepthSampler") { "Invalid or reserved sampler: $name" }
            val path = table.rawget(key).checkjstring()
            name to (requestAssets?.shaderImage(path) ?: path)
        }
    }

    private fun shaderTarget(name: String): String = when (val key = name.lowercase()) {
        "block", "blocks", "bo" -> "block_outline"
        "mob", "mo" -> "mob_outline"
        "item", "drop", "item_outline", "io" -> "outline"
        "hand", "arm", "ho" -> "hand_outline"
        "held_item", "held_o" -> "held_outline"
        "hand_item", "combined" -> "hand_item_outline"
        "screen", "post" -> "world"
        "player" -> "players"
        "armor" -> "player_armor"
        "horse" -> "horse_armor"
        "third_held" -> "third_person_held"
        else -> key
    }

    private fun maskFromResult(result: Varargs): Int? {
        val colorValue = result.arg1()
        if (!colorValue.toboolean()) return null
        val color = if (colorValue.isnumber()) colorValue.toint() else -1
        val alpha = if (result.narg() >= 2 && result.arg(2).isnumber()) {
            val thickness = result.arg(2).todouble()
            (if (thickness <= 1.0) thickness * 255.0 else thickness).toInt().coerceIn(0, 255)
        } else 255
        return (color and 0x00ffffff) or (alpha shl 24)
    }

    private fun drawPath(path: DrawPath): Boolean {
        val ctx = context ?: return false
        fun channel(shift: Int) = ((path.color ushr shift) and 255) / 255f
        val rgb = floatArrayOf(channel(16), channel(8), channel(0))
        val alpha = channel(24)
        val p = path.points
        if (path.filled) {
            // Combine adjacent triangles in a convex fan into one quad.
            for (i in 1 until p.lastIndex step 2) {
                val quad = arrayOf(p[0], p[i], p[i + 1], p[minOf(i + 2, p.lastIndex)])
                ctx.submitQuad(quad, rgb, alpha, path.throughWalls)
            }
        } else {
            // LINES consumes independent vertex pairs with a common direction.
            for (i in 1 until p.size) {
                if (p[i - 1] == p[i]) continue
                ctx.submitLinesFromPoints(arrayOf(p[i - 1], p[i]), rgb, alpha, path.width, path.throughWalls)
            }
        }
        return true
    }

    private fun parseBlockPos(arg1: LuaValue?, arg2: LuaValue?, arg3: LuaValue?): BlockPos? {
        return when {
            arg1 != null && arg1.isBlockPos() -> arg1.toBlockPos()
            arg1?.isnumber() == true && arg2?.isnumber() == true && arg3?.isnumber() == true -> {
                BlockPos(arg1.toint(), arg2.toint(), arg3.toint())
            }
            else -> null
        }
    }

    private fun parseBlockPosWithBlockState(
        arg1: LuaValue?,
        arg2: LuaValue?,
        arg3: LuaValue?,
        arg4: LuaValue?
    ): Pair<BlockPos, BlockState>? {
        return when {
            arg1 != null && arg1.isBlockPos() -> {
                val pos = arg1.toBlockPos()
                val state = parseBlockState(arg2)
                if (pos != null && state != null) pos to state else null
            }
            arg1?.isnumber() == true && arg2?.isnumber() == true && arg3?.isnumber() == true -> {
                val pos = BlockPos(arg1.toint(), arg2.toint(), arg3.toint())
                val state = parseBlockState(arg4)
                if (state != null) pos to state else null
            }
            else -> null
        }
    }

    private fun parseBlockState(arg: LuaValue?): BlockState? {
        return when {
            arg != null && arg.isBlock() -> arg.toBlock()
            arg?.isnumber() == true -> {
                Block.stateById(arg.toint())
            }
            else -> null
        }
    }

    private fun parseVec3(args: Varargs): Pair<Vec3, Int>? {
        return when {
            args.arg(1).isVector() -> args.arg(1).toVector()?.let { it to 2 }
            args.arg(1).isnumber() && args.arg(2).isnumber() && args.arg(3).isnumber() -> {
                val vec = Vec3(args.arg(1).todouble(), args.arg(2).todouble(), args.arg(3).todouble())
                vec to 4
            }
            else -> null
        }
    }

    override fun get(key: LuaValue): LuaValue {
        if (key.type() != TSTRING) return NIL
        return functions[key] ?: NIL
    }

    private inner class RenderSphereFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            if (context == null) return NIL

            val (pos, offset) = parseVec3(args) ?: return NIL
            val radius = args.optdouble(offset, 1.0)
            val segments = args.optint(offset + 1, 1)
            val rings = args.optint(offset + 2, 4)
            val red = args.optint(offset + 3, 0)
            val green = args.optint(offset + 4, 0)
            val blue = args.optint(offset + 5, 0)
            val alpha = args.optint(offset + 6, 0)
            val throughWalls = args.optboolean(offset + 7, true)

            context.submitSphere(pos, radius.toFloat(), segments, rings, getArgb(alpha, red, green, blue), throughWalls)
            return TRUE
        }
    }

    private inner class RenderCylinderFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            if (context == null) return NIL

            val (pos, offset) = parseVec3(args) ?: return NIL
            val radius = args.optdouble(offset, 1.0)
            val height = args.optdouble(offset + 1, 1.0)
            val segments = args.optint(offset + 2, 1)
            val red = args.optint(offset + 3, 0)
            val green = args.optint(offset + 4, 0)
            val blue = args.optint(offset + 5, 0)
            val alpha = args.optint(offset + 6, 0)
            val throughWalls = args.optboolean(offset + 7, true)

            context.submitCylinder(pos, radius.toFloat(), height.toFloat(), segments, getArgb(alpha, red, green, blue), throughWalls)
            return TRUE
        }
    }

    private inner class RenderHologramBlockFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            if (context == null) return NIL

            val (blockPos, blockState) = parseBlockPosWithBlockState(args.arg(1), args.arg(2), args.arg(3), args.arg(4))
                ?: return NIL

            val alpha = args.optdouble(if (args.arg1().isBlockPos() && args.narg() < 5) 3 else 5, 1.0)
            context.submitBlockHologram(blockPos, blockState, alpha.toFloat())
            return TRUE
        }
    }

    private inner class SubmitQuadFunction : VarArgFunction() {
        private fun parsePoint(arg: LuaValue): Vec3? {
            return when {
                arg.isVector() -> arg.toVector()
                arg.istable() -> {
                    val x = arg.get("x").optdouble(0.0)
                    val y = arg.get("y").optdouble(0.0)
                    val z = arg.get("z").optdouble(0.0)
                    Vec3(x, y, z)
                }
                else -> null
            }
        }

        override fun invoke(args: Varargs): Varargs {
            if (context == null) return NIL

            val pointsTable = args.arg1()
            if (!pointsTable.istable()) return NIL

            val pointsList = mutableListOf<Vec3>()
            var i = 1
            while (true) {
                val point = pointsTable.get(i)
                if (point.istable() || point.isuserdata()) {
                    val vec = parsePoint(point)
                    if (vec != null) {
                        pointsList.add(vec)
                    }
                    i++
                } else {
                    break
                }
            }

            if (pointsList.size < 3) return NIL

            val points = pointsList.take(4).toTypedArray()

            val red = args.optint(2, 0)
            val green = args.optint(3, 0)
            val blue = args.optint(4, 0)
            val alpha = args.optint(5, 0)
            val throughWalls = args.optboolean(6, false)

            val colorComponents = floatArrayOf(
                red.toFloat() / 255.0f,
                green.toFloat() / 255.0f,
                blue.toFloat() / 255.0f
            )
            val alphaComponent = alpha / 255.0f

            context.submitQuad(points, colorComponents, alphaComponent, throughWalls)
            return TRUE
        }
    }

    private inner class RenderFilledCircleFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            if (context == null) return NIL

            val (pos, offset) = parseVec3(args) ?: return NIL
            val radius = args.optdouble(offset, 1.0)
            val segments = args.optint(offset + 1, 8)
            val red = args.optint(offset + 2, 0)
            val green = args.optint(offset + 3, 0)
            val blue = args.optint(offset + 4, 0)
            val alpha = args.optint(offset + 5, 0)
            val throughWalls = args.optboolean(offset + 6, true)

            context.submitFilledCircle(pos, radius.toFloat(), segments, getArgb(alpha, red, green, blue), throughWalls)
            return TRUE
        }
    }

    private inner class RenderOutlineCircleFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            if (context == null) return NIL

            val (pos, offset) = parseVec3(args) ?: return NIL
            val radius = args.optdouble(offset, 1.0)
            val segments = args.optint(offset + 1, 8)
            val thickness = args.optdouble(offset + 2, 1.0)
            val red = args.optint(offset + 3, 0)
            val green = args.optint(offset + 4, 0)
            val blue = args.optint(offset + 5, 0)
            val alpha = args.optint(offset + 6, 0)
            val throughWalls = args.optboolean(offset + 7, true)

            context.submitOutlinedCircle(pos, radius.toFloat(), thickness.toFloat(), segments, getArgb(alpha, red, green, blue), throughWalls)
            return TRUE
        }
    }

    private inner class RenderFilledFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            if (context == null) return NIL

            val boxArg = args.arg(1)
            val box = if (boxArg.isBox()) boxArg.toBox() else null
            if (box == null) return NIL

            val red = args.optint(2, 0)
            val green = args.optint(3, 0)
            val blue = args.optint(4, 0)
            val alpha = args.optint(5, 0)
            val throughWalls = args.optboolean(6, true)

            val colorComponents = floatArrayOf(
                red.toFloat() / 255.0f,
                green.toFloat() / 255.0f,
                blue.toFloat() / 255.0f
            )
            val alphaComponent = alpha.toFloat() / 255.0f

            context.submitFilledBox(box, colorComponents, alphaComponent, throughWalls)
            return TRUE
        }
    }

    private inner class RenderOutlineFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            if (context == null) return NIL

            val boxArg = args.arg(1)
            val box = if (boxArg.isBox()) boxArg.toBox() else null
            if (box == null) return NIL

            val red = args.optint(2, 0)
            val green = args.optint(3, 0)
            val blue = args.optint(4, 0)
            val alpha = args.optint(5, 0)
            val lineWidth = args.optdouble(6, 1.0).toFloat()
            val throughWalls = args.optboolean(7, true)

            val colorComponents = floatArrayOf(
                red.toFloat() / 255.0f,
                green.toFloat() / 255.0f,
                blue.toFloat() / 255.0f,
                alpha.toFloat() / 255.0f
            )

            context.submitOutlinedBox(box, colorComponents, lineWidth, throughWalls)
            return TRUE
        }
    }

    fun getArgb(alpha: Int, red: Int, green: Int, blue: Int): Int {
        return (alpha shl 24) or (red shl 16) or (green shl 8) or blue
    }

    // Position, item ID or stack, scale, spin speed, bob height, yaw, pitch, roll.
    private inner class RenderItemFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val collector = context ?: return NIL
            val (pos, i) = parseVec3(args) ?: return NIL
            val item = args.arg(i)
            val stack = when {
                item is LuaItemStack -> item.stack
                item.isuserdata() -> item.touserdata() as? ItemStack ?: return NIL
                item.isstring() -> {
                    val id = Identifier.tryParse(item.tojstring()) ?: return NIL
                    val entry = BuiltInRegistries.ITEM.get(id).orElse(null) ?: return NIL
                    ItemStack(entry.value())
                }
                else -> return NIL
            }
            if (stack.isEmpty) return NIL
            val scale = args.optdouble(i + 1, 1.0).toFloat()
            val speed = args.optdouble(i + 2, 45.0)
            val bob = args.optdouble(i + 3, 0.08)
            if (!scale.isFinite() || scale <= 0f || !speed.isFinite() || !bob.isFinite()) return NIL
            val seconds = System.nanoTime() / 1e9
            val spin = (seconds * speed % 360).toFloat()
            val rotation = worldRotation(args, i + 4)
            val effect = try {
                MaskShaders.prepare(args.arg(i + 7), stack, requestAssets)
            } catch (e: Exception) {
                return varargsOf(FALSE, valueOf(e.message ?: "Item shader failed"))
            }
            val height = pos.y + bob * kotlin.math.sin(seconds * Math.PI)
            val state = ItemStackRenderState()
            mc.itemModelResolver.updateForTopItem(state, stack, ItemDisplayContext.FIXED, mc.level, null, 0)
            collector.submitVanilla(state) { model, level, queue ->
                val camera = level.cameraRenderState.pos
                val pose = PoseStack()
                pose.translate(pos.x - camera.x, height - camera.y, pos.z - camera.z)
                // #if MC_26_2
                if (spin != 0f) pose.mulPose(Axis.YP.rotationDegrees(spin))
                if (rotation != null) pose.mulPose(rotation)
                // #else
                //| if (spin != 0f) pose.rotate(Axis.YP.rotationDegrees(spin))
                //| if (rotation != null) pose.rotate(rotation)
                // #endif
                pose.scale(scale, scale, scale)
                LuaPostEffects.submitWorldItem(effect, model, pose, queue, level.cameraRenderState.viewRotationMatrix)
            }
            return TRUE
        }
    }

    // Omitted angles keep the billboard. Explicit zeroes lock it to the world.
    private fun worldRotation(args: Varargs, first: Int): org.joml.Quaternionf? {
        if ((first..first + 2).all { args.arg(it).isnil() }) return null
        fun radians(index: Int) = Math.toRadians(args.optdouble(index, 0.0)).toFloat()
        return org.joml.Quaternionf().rotationYXZ(-radians(first), radians(first + 1), radians(first + 2))
    }

    private inner class RenderTextFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            if (context == null) return NIL

            val (pos, offset) = parseVec3(args) ?: return NIL

            val text = args.optjstring(offset, "Empty")
            val scale = args.optdouble(offset + 1, 1.0).toFloat()

            val red = args.optint(offset + 2, -1)
            val green = args.optint(offset + 3, -1)
            val blue = args.optint(offset + 4, -1)

            val color: Int = if (red in 0..255 && green in 0..255 && blue in 0..255) {
                (255 shl 24) or (red shl 16) or (green shl 8) or blue
            } else {
                CommonColors.WHITE
            }

            val throughWalls = args.optboolean(offset + 5, true)

            val effect = try {
                MaskShaders.text(args.arg(offset + 9), text, requestAssets)
            } catch (e: Exception) {
                return varargsOf(FALSE, valueOf(e.message ?: "Text shader failed"))
            }
            val glyphs = getOrPrepareGlyphs(text, color)

            context.submitTextPrepared(
                glyphs,
                pos,
                scale,
                0.5f,
                throughWalls,
                worldRotation(args, offset + 6), effect
            )
            return TRUE
        }
    }

    private inner class RenderLinesFromPointsFunction : VarArgFunction() {
        private fun parsePoint(arg: LuaValue): Vec3? {
            return when {
                arg.isVector() -> arg.toVector()
                arg.istable() -> {
                    val x = arg.get("x").optdouble(0.0)
                    val y = arg.get("y").optdouble(0.0)
                    val z = arg.get("z").optdouble(0.0)
                    Vec3(x, y, z)
                }
                else -> null
            }
        }

        override fun invoke(args: Varargs): Varargs {
            if (context == null) return NIL

            val pointsTable = args.arg1()
            if (!pointsTable.istable()) return NIL

            val pointsList = mutableListOf<Vec3>()
            var i = 1
            while (true) {
                val point = pointsTable.get(i)
                if (point.istable() || point.isuserdata()) {
                    val vec = parsePoint(point)
                    if (vec != null) {
                        pointsList.add(vec)
                    }
                    i++
                } else {
                    break
                }
            }

            if (pointsList.size < 2) return NIL

            val red = args.optint(2, 0)
            val green = args.optint(3, 0)
            val blue = args.optint(4, 0)
            val alpha = args.optint(5, 0)
            val lineWidth = args.optdouble(6, 1.0).toFloat()
            val throughWalls = args.optboolean(7, true)

            val colorComponents = floatArrayOf(
                red.toFloat() / 255.0f,
                green.toFloat() / 255.0f,
                blue.toFloat() / 255.0f,
            )
            val alphaComponent = alpha.toFloat() / 255.0f

            context.submitLinesFromPoints(
                pointsList.toTypedArray(),
                colorComponents,
                alphaComponent,
                lineWidth,
                throughWalls
            )
            return TRUE
        }
    }

    private inner class RenderLineFromCursorFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            if (context == null) return NIL

            val (pos, offset) = parseVec3(args) ?: return NIL
            val red = args.optint(offset, 0)
            val green = args.optint(offset + 1, 0)
            val blue = args.optint(offset + 2, 0)
            val alpha = args.optint(offset + 3, 0)
            val lineWidth = args.optdouble(offset + 4, 1.0).toFloat()

            val colorComponents = floatArrayOf(
                red.toFloat() / 255.0f,
                green.toFloat() / 255.0f,
                blue.toFloat() / 255.0f,
            )
            val alphaComponent = alpha.toFloat() / 255.0f

            context.submitLineFromCursor(pos, colorComponents, alphaComponent, lineWidth)
            return TRUE
        }
    }

    private inner class RenderImageFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            if (context == null) return NIL

            val path = args.optjstring(1, "") ?: return NIL
            if (path.isEmpty()) return NIL

            val directVec = if (args.arg(2).isVector()) args.arg(2).toVector() else null
            val (pos, offset) = when {
                directVec != null -> directVec to 3
                args.arg(2).isnumber() && args.arg(3).isnumber() && args.arg(4).isnumber() -> {
                    val vec = Vec3(args.arg(2).todouble(), args.arg(3).todouble(), args.arg(4).todouble())
                    vec to 5
                }
                else -> return NIL
            }

            val width = args.optdouble(offset, 0.0).toFloat()
            val height = args.optdouble(offset + 1, 0.0).toFloat()
            val regionWidth = args.optdouble(offset + 2, 1.0).toFloat()
            val regionHeight = args.optdouble(offset + 3, 1.0).toFloat()
            val ox = args.optdouble(offset + 4, 0.0)
            val oy = args.optdouble(offset + 5, 0.0)
            val oz = args.optdouble(offset + 6, 0.0)
            val red = args.optint(offset + 7, 255)
            val green = args.optint(offset + 8, 255)
            val blue = args.optint(offset + 9, 255)
            val alpha = args.optint(offset + 10, 255)
            val throughWalls = args.optboolean(offset + 11, true)

            val rgb = floatArrayOf(
                red.toFloat() / 255.0f,
                green.toFloat() / 255.0f,
                blue.toFloat() / 255.0f
            )
            val alphaFloat = alpha.toFloat() / 255.0f

            try {
                val identifier = loadTexture(path)
                if (identifier != null) {
                    context.submitTexturedQuad(pos, width, height, regionWidth, regionHeight, Vec3(ox, oy, oz), identifier, rgb, alphaFloat, throughWalls, worldRotation(args, offset + 12))
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            return TRUE
        }
    }

    private fun loadTexture(path: String): Identifier? {
        val scriptCacheId = "wd_global"

        val scriptCache = TwoRenderObject.Companion.textureCache.getOrPut(scriptCacheId) { ConcurrentHashMap() }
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

                val textureName = "neoscripts:texture_${scriptCacheId}_${TwoRenderObject.Companion.textureCounter.getAndIncrement()}"
                val texture = DynamicTexture(
                    Supplier { textureName },
                    nativeImage
                )

                val identifier = Identifier.fromNamespaceAndPath("neoscripts", "texture_${scriptCacheId}_${TwoRenderObject.Companion.textureCounter.get()}")
                // #if MC_26_4
                //| texture.register(mc.textureManager, identifier)
                // #else
                mc.textureManager.register(identifier, texture)
                // #endif

                scriptCache[path] = identifier

                return identifier
            }
        } catch (e: Exception) {
            e.printStackTrace()
            return null
        }
    }

    override fun typename(): String = "world_renderer"
    override fun tojstring(): String = "WorldRenderObject"
    override fun isnil(): Boolean = false
    override fun type(): Int {
        return TUSERDATA
    }
}
