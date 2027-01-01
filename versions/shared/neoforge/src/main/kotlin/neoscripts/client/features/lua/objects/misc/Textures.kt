package com.nekiplay.neoscripts.client.features.lua.objects.misc

import com.nekiplay.neoscripts.client.imgui.TextureBindings
import com.mojang.blaze3d.platform.NativeImage
import com.nekiplay.neoscripts.client.utils.render.SkinRelief
import com.nekiplay.neoscripts.client.features.lua.LuaClientScript
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaBlockState
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaItemStack
import com.nekiplay.neoscripts.common.mixins.SpriteContentsAccessor
import com.nekiplay.neoscripts.common.mixins.renderer.ItemStackRenderStateAccessor
import net.minecraft.client.Minecraft
import net.minecraft.client.Screenshot
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.model.EntityModel
import net.minecraft.client.player.AbstractClientPlayer
import net.minecraft.client.renderer.entity.LivingEntityRenderer
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState
import net.minecraft.client.renderer.item.ItemStackRenderState
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.client.renderer.texture.TextureAtlasSprite
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.util.RandomSource
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.level.block.Block
import org.luaj.vm2.LuaUserdata
import org.luaj.vm2.LuaValue
import org.luaj.vm2.lib.OneArgFunction
import org.luaj.vm2.lib.ZeroArgFunction
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.function.Supplier

class Textures(private val script: LuaClientScript? = null) : LuaValue() {

    init {
        instances.add(this)
    }

    override fun typename(): String = "textures"
    override fun tojstring(): String = "TexturesObject"
    override fun isnil(): Boolean = false
    override fun type(): Int = TUSERDATA

    override fun call(): LuaValue {
        return this
    }

    override fun get(key: LuaValue): LuaValue {
        return when (key.tojstring()) {
            "getFromItem", "getItemTexture", "item" -> GetFromItem()
            "pixels" -> object : org.luaj.vm2.lib.TwoArgFunction() {
                override fun call(kind: LuaValue, target: LuaValue): LuaValue {
                    val type = kind.checkjstring()
                    require(type in setOf("block", "item", "entity")) { "Expected block, item or entity" }
                    return readPixels(type, target) ?: NIL
                }
            }
            "skinRelief" -> object : org.luaj.vm2.lib.TwoArgFunction() {
                override fun call(target: LuaValue, callback: LuaValue): LuaValue {
                    val player = if (target.tojstring() == "self") Minecraft.getInstance().player
                        else target.toEntity() as? AbstractClientPlayer
                    player ?: return FALSE
                    val height = callback.checkfunction()
                    val file = player.skin.body().texturePath()
                    if (SkinRelief.matches(this@Textures, player.id, file)) return TRUE
                    val source = resourcePixels(file, false) ?: return FALSE
                    if (source.width != 64 || source.height != 64) return FALSE
                    val heights = FloatArray(64 * 64)
                    source.each(height, true, { x, y ->
                        (y < 16 && x >= 32) || (y in 32..47 && x < 56) ||
                            (y >= 48 && (x < 16 || x >= 48))
                    }) { x, y, _, result ->
                        val value = result.arg1()
                        if (!value.isnil() && value != FALSE) {
                            val depth = value.checkdouble()
                            require(depth in 0.0..2.0) { "Expected skin depth 0..2 at ($x,$y)" }
                            heights[y * 64 + x] = depth.toFloat()
                        }
                    }
                    SkinRelief.install(this@Textures, player.id, file, heights)
                    return TRUE
                }
            }
            "heldPixels" -> object : OneArgFunction() {
                override fun call(hand: LuaValue): LuaValue = readPixels("held", hand) ?: NIL
            }
            "edit" -> object : org.luaj.vm2.lib.ThreeArgFunction() {
                override fun call(kind: LuaValue, name: LuaValue, callback: LuaValue): LuaValue {
                    ReliefModels.edit(this@Textures, kind.checkjstring(), name.checkjstring(), callback.checkfunction())
                    return TRUE
                }
            }
            "replace" -> object : org.luaj.vm2.lib.ThreeArgFunction() {
                override fun call(kind: LuaValue, name: LuaValue, path: LuaValue): LuaValue {
                    ReliefModels.replace(this@Textures, kind.checkjstring(), name.checkjstring(), path.checkjstring())
                    return TRUE
                }
            }
            "relief" -> object : org.luaj.vm2.lib.ThreeArgFunction() {
                override fun call(kind: LuaValue, name: LuaValue, height: LuaValue): LuaValue {
                    ReliefModels.install(this@Textures, kind.checkjstring(), name.checkjstring(), height.checkfunction())
                    return TRUE
                }
            }
            "getFromBlock", "getBlockTexture", "block" -> GetFromBlock()
            "getFromEntity", "getSkin", "entity", "skin" -> GetFromEntity()
            "clear", "clearCache", "cleanup" -> ClearCache()
            else -> super.get(key)
        }
    }

    private fun readPixels(kind: String, target: LuaValue): TexturePixels? {
        val mc = Minecraft.getInstance()
        if (target.type() == TSTRING && kind != "held") {
            val id = Identifier.parse(target.checkjstring())
            val file = Identifier.fromNamespaceAndPath(id.namespace, "textures/$kind/${id.path}.png")
            return resourcePixels(file, kind != "entity")
        }
        val sprite = when (kind) {
            "block" -> {
                val state = (target as? LuaBlockState)?.blockState ?: return null
                mc.modelManager.blockStateModelSet.getParticleMaterial(state).sprite()
            }
            "item" -> {
                val drop = target.toEntity() as? net.minecraft.world.entity.item.ItemEntity
                val stack = drop?.item ?: target.toItemStack() ?: return null
                extractSprite(stack, ItemDisplayContext.GROUND, drop)
            }
            "held" -> {
                val player = mc.player ?: return null
                val main = target.optjstring("main")
                require(main == "main" || main == "off") { "Expected main or off" }
                val right = (player.mainArm == net.minecraft.world.entity.HumanoidArm.RIGHT) == (main == "main")
                val stack = if (main == "main") player.mainHandItem else player.offhandItem
                if (stack.isEmpty) return null
                extractSprite(stack, if (right) ItemDisplayContext.FIRST_PERSON_RIGHT_HAND else ItemDisplayContext.FIRST_PERSON_LEFT_HAND, player)
            }
            "entity" -> {
                val entity = target.toEntity() ?: return null
                val file = if (entity is AbstractClientPlayer) entity.skin.body().texturePath()
                    else resolveEntityTexture(entity) ?: return null
                return resourcePixels(file, false)
            }
            else -> return null
        } ?: return null
        val contents = sprite.contents()
        val image = (contents as SpriteContentsAccessor).originalImage
        return TexturePixels(image, contents.width(), contents.height())
    }

    private fun resourcePixels(file: Identifier, atlas: Boolean): TexturePixels? {
        val mc = Minecraft.getInstance()
        val resource = mc.resourceManager.getResource(file).orElse(null)
        if (resource == null) {
            if (atlas) return null
            // #if MC_26_4
            //| DownloadedSkins.pixels(file)?.let { return it }
            // #endif
            val dynamic = mc.textureManager.getTexture(file) as? net.minecraft.client.renderer.texture.DynamicTexture
            return dynamic?.pixels?.let { TexturePixels(it) }
        }
        return try {
            resource.open().use { stream ->
                NativeImage.read(stream).use { image ->
                    TexturePixels(image, image.width, if (atlas) minOf(image.width, image.height) else image.height)
                }
            }
        } catch (_: java.io.IOException) {
            null
        }
    }

    private inner class GetFromItem : OneArgFunction() {
        override fun call(arg: LuaValue): LuaValue {
            val stack = arg.toItemStack() ?: return NIL
            val key = "item|" + stack.cacheKey()
            cache[key]?.let { return it }
            val handle = ItemTexture(this@Textures, key)
            cache[key] = handle

            try {
                val sprite = extractSprite(stack) ?: return handle
                val image = copyFirstFrame(sprite) ?: return handle
                Pipeline.registerTexture(handle, image)
            } catch (e: Exception) {
                e.printStackTrace()
            }
            return handle
        }
    }

    private inner class GetFromBlock : OneArgFunction() {
        override fun call(arg: LuaValue): LuaValue {
            val stack = arg.toBlockStack() ?: return NIL
            val key = "block|" + stack.cacheKey()
            cache[key]?.let { return it }
            val handle = ItemTexture(this@Textures, key)
            cache[key] = handle
            Pipeline.pendingJobs.add(Pipeline.CaptureJob(this@Textures, stack, handle))
            return handle
        }
    }

    private inner class GetFromEntity : OneArgFunction() {
        override fun call(arg: LuaValue): LuaValue {
            if (arg.type() == TSTRING) {
                val name = arg.tojstring()
                return cache.computeIfAbsent("player|$name") {
                    ItemTexture(this@Textures, it, owns = false, lookup = {
                        Minecraft.getInstance().connection?.getPlayerInfo(name)?.skin?.body()?.texturePath()
                    })
                }
            }
            val entity = arg.toEntity() ?: return NIL
            val texId = resolveEntityTexture(entity) ?: return NIL
            val key = "skin|" + texId.toString()
            cache[key]?.let { return it }

            val handle = ItemTexture(this@Textures, key, owns = false)
            handle.identifier = texId
            cache[key] = handle
            handle.gpuId()
            return handle
        }
    }

    private inner class ClearCache : ZeroArgFunction() {
        override fun call(): LuaValue {
            cleanup()
            return NIL
        }
    }

    class ItemTexture internal constructor(
        private val owner: Textures,
        private val cacheKey: String?,
        private val owns: Boolean = true,
        private val lookup: (() -> Identifier?)? = null
    ) : LuaUserdata(AtomicInteger(0)) {

        internal var identifier: Identifier? = null

        @Volatile
        internal var released = false

        override fun get(key: LuaValue): LuaValue {
            return when (key.tojstring()) {
                "getId", "getGlId", "getTextureId" -> GetId()
                "isReady" -> IsReady()
                "release" -> Release()
                else -> super.get(key)
            }
        }

        private inner class GetId : ZeroArgFunction() {
            override fun call(): LuaValue = valueOf(gpuId())
        }

        private inner class IsReady : ZeroArgFunction() {
            override fun call(): LuaValue = valueOf(gpuId() > 0)
        }

        private inner class Release : ZeroArgFunction() {
            override fun call(): LuaValue {
                releaseTexture()
                return NIL
            }
        }

        fun gpuId(): Int {
            if (lookup != null && !released) {
                val id = lookup.invoke()
                if (identifier != id) {
                    identifier = id
                    (m_instance as AtomicInteger).set(0)
                }
            }
            val current = (m_instance as AtomicInteger).get()
            if (current != 0 || owns || released) return current

            // Non-owning handle: texture may appear later (e.g. skin still downloading).
            val id = identifier ?: return 0
            return try {
                val view = Minecraft.getInstance().textureManager.getTexture(id)
                // #if MC_26_4
                //| val glId = TextureBindings.INSTANCE.textureId(view.textureView(), view.sampler()).toInt()
                // #else
                val glId = TextureBindings.INSTANCE.textureId(view.textureView, view.sampler).toInt()
                // #endif
                if (glId != 0) (m_instance as AtomicInteger).set(glId)
                glId
            } catch (e: Exception) {
                0
            }
        }

        internal fun guiTexture(): Identifier? {
            if (released) return null
            return if (lookup != null) lookup.invoke() else identifier
        }

        fun releaseTexture() {
            try {
                if (owns) {
                    identifier?.let { id ->
                        Minecraft.getInstance().textureManager.release(id)
                    }
                }
            } catch (e: Exception) {
                println("Error releasing item texture: ${e.message}")
            } finally {
                released = true
                identifier = null
                (m_instance as AtomicInteger).set(0)
                cacheKey?.let { owner.cache.remove(it, this) }
            }
        }

        override fun typename(): String = "texture"
    }

    /** Resolves the skin texture identifier of an entity (player skins or living-entity textures). */
    private fun resolveEntityTexture(entity: Entity): Identifier? {
        return try {
            if (entity is AbstractClientPlayer) {
                return entity.skin.body().texturePath()
            }
            val mc = Minecraft.getInstance()
            val state = mc.entityRenderDispatcher.extractEntity(entity, 0f) as? LivingEntityRenderState
                ?: return null
            @Suppress("UNCHECKED_CAST")
            val renderer = mc.entityRenderDispatcher.getRenderer(state)
                as? LivingEntityRenderer<LivingEntity, LivingEntityRenderState, EntityModel<in LivingEntityRenderState>>
            renderer?.getTextureLocation(state)
        } catch (e: Exception) {
            null
        }
    }

    /** Releases every GPU texture owned by this script instance. Called automatically on script unload. */
    fun cleanup() {
        SkinRelief.clear(this)
        ReliefModels.remove(this)
        Pipeline.removeJobsOf(this)
        for (handle in cache.values.toList()) {
            handle.releaseTexture()
        }
        cache.clear()
        instances.remove(this)
    }

    private val cache = ConcurrentHashMap<String, ItemTexture>()

    companion object Pipeline {
        private val instances = CopyOnWriteArrayList<Textures>()
        private val textureCounter = AtomicLong()
        private val pendingJobs = ConcurrentLinkedQueue<CaptureJob>()

        @Volatile
        private var activeBatch: List<CaptureJob>? = null

        @Volatile
        private var captureInFlight = false

        @Volatile
        private var captureSide = 0

        internal class CaptureJob(
            val owner: Textures,
            val stack: ItemStack,
            val handle: ItemTexture
        )

        internal fun removeJobsOf(owner: Textures) {
            pendingJobs.removeIf { it.owner === owner }
        }

        /** Called from the HUD layer each frame before scripts render. */
        @JvmStatic
        fun onGuiExtract(graphics: GuiGraphicsExtractor) {
            if (captureInFlight || pendingJobs.isEmpty()) return
            val mc = Minecraft.getInstance()
            val target = mc.gameRenderer.mainRenderTarget()
            if (target.width < 32 || target.height < 32) return

            val ratio = target.width.toFloat() / graphics.guiWidth().coerceAtLeast(1).toFloat()
            val side = (16 * ratio).toInt().coerceAtMost(target.height)
            if (side < 1) return

            val maxRows = (target.height / side).coerceAtMost(pendingJobs.size)
            val batch = ArrayList<CaptureJob>(maxRows)
            repeat(maxRows) {
                val job = pendingJobs.poll() ?: return@repeat
                batch.add(job)
            }
            if (batch.isEmpty()) return

            for ((index, job) in batch.withIndex()) {
                val y = index * 16
                graphics.fill(0, y, 16, y + 16, -0x1000000)
                graphics.item(job.stack, 0, y)
                graphics.fill(16, y, 32, y + 16, -1)
                graphics.item(job.stack, 16, y)
            }

            activeBatch = batch
            captureSide = side
            captureInFlight = true
        }

        /** Called after a fully rendered frame. */
        @JvmStatic
        fun onFrameRendered() {
            if (!captureInFlight) return
            val batch = activeBatch ?: run {
                captureInFlight = false
                return
            }
            activeBatch = null
            val side = captureSide
            captureSide = 0
            if (side <= 0) {
                captureInFlight = false
                return
            }

            val target = Minecraft.getInstance().gameRenderer.mainRenderTarget()

            try {
                Screenshot.takeScreenshot(target) { full ->
                    try {
                        for ((index, job) in batch.withIndex()) {
                            if (job.handle.released) continue
                            val y = index * side
                            if (y + side > full.height) break
                            val image = reconstructAlpha(full, y, side)
                            if (image != null) {
                                registerTexture(job, image)
                            }
                        }
                    } finally {
                        full.close()
                        captureInFlight = false
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                captureInFlight = false
            }
        }

        /**
         * The same icon is drawn over black at x=[0, side) and white at
         * x=[side, 2*side): observed = C*A + B*(1-A), so
         * A = 1 - (obsWhite - obsBlack)/255 and C = obsBlack / A.
         */
        private fun reconstructAlpha(full: NativeImage, y0: Int, side: Int): NativeImage? {
            return try {
                val out = NativeImage(NativeImage.Format.RGBA, side, side, false)
                for (y in 0 until side) {
                    for (x in 0 until side) {
                        val blackPx = full.getPixel(x, y0 + y)
                        val whitePx = full.getPixel(x + side, y0 + y)

                        val c0b = blackPx and 0xFF
                        val c1b = blackPx shr 8 and 0xFF
                        val c2b = blackPx shr 16 and 0xFF
                        val c0w = whitePx and 0xFF
                        val c1w = whitePx shr 8 and 0xFF
                        val c2w = whitePx shr 16 and 0xFF

                        var diff = ((c0w - c0b) + (c1w - c1b) + (c2w - c2b)) / 3.0
                        if (diff < 0) diff = 0.0
                        if (diff > 255) diff = 255.0
                        val alpha = 1.0 - diff / 255.0

                        val outPx: Int = if (alpha <= 0.004) {
                            0
                        } else {
                            val oc0 = clamp255(Math.round(c0b / alpha).toInt())
                            val oc1 = clamp255(Math.round(c1b / alpha).toInt())
                            val oc2 = clamp255(Math.round(c2b / alpha).toInt())
                            val oa = clamp255(Math.round(alpha * 255.0).toInt())
                            (oa shl 24) or (oc2 shl 16) or (oc1 shl 8) or oc0
                        }
                        out.setPixel(x, y, outPx)
                    }
                }
                out
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        }

        internal fun registerTexture(job: CaptureJob, image: NativeImage) {
            registerTexture(job.handle, image)
        }

        private fun registerTexture(handle: ItemTexture, image: NativeImage) {
            try {
                if (handle.released) {
                    image.close()
                    return
                }
                val name = "item_texture_${textureCounter.incrementAndGet()}"
                val identifier = Identifier.fromNamespaceAndPath("neoscripts", name)
                val manager = Minecraft.getInstance().textureManager
                // #if MC_26_4
                //| DynamicTexture(Supplier { name }, image).register(manager, identifier)
                // #else
                manager.register(identifier, DynamicTexture(Supplier { name }, image))
                // #endif

                val view = manager.getTexture(identifier)
                // #if MC_26_4
                //| val glId = TextureBindings.INSTANCE.textureId(view.textureView(), view.sampler()).toInt()
                // #else
                val glId = TextureBindings.INSTANCE.textureId(view.textureView, view.sampler).toInt()
                // #endif
                handle.identifier = identifier
                (handle.m_instance as AtomicInteger).set(glId)
            } catch (e: Exception) {
                e.printStackTrace()
                image.close()
            }
        }

        internal fun extractSprite(stack: ItemStack, display: ItemDisplayContext = ItemDisplayContext.GUI, owner: Entity? = null): TextureAtlasSprite? {
            val mc = Minecraft.getInstance()
            return try {
                val state = ItemStackRenderState()
                if (owner is LivingEntity) mc.itemModelResolver.updateForLiving(state, stack, display, owner)
                else if (owner != null) mc.itemModelResolver.updateForNonLiving(state, stack, display, owner)
                else mc.itemModelResolver.updateForTopItem(
                    state, stack, display, mc.level, null, 0
                )
                val accessor = state as ItemStackRenderStateAccessor
                var sprite: TextureAtlasSprite? = null
                val layers = accessor.layers
                val count = accessor.activeLayerCount
                for (i in 0 until count) {
                    // #if MC_26_2
                    for (quad in layers[i].prepareQuadList()) {
                    // #else
                    //| for (quad in (layers[i] as com.nekiplay.neoscripts.common.mixins.imgui.ItemQuadsAccessor).quads.all()) {
                    // #endif
                        sprite = quad.materialInfo().sprite()
                        break
                    }
                    if (sprite != null) break
                }
                sprite ?: state.pickParticleMaterial(RandomSource.create())?.sprite()
            } catch (e: Exception) {
                null
            }
        }

        private fun copyFirstFrame(sprite: TextureAtlasSprite): NativeImage? {
            return try {
                val contents = sprite.contents()
                val original = (contents as SpriteContentsAccessor).originalImage
                val w = contents.width().coerceAtLeast(1)
                val h = contents.height().coerceAtLeast(1)
                val out = NativeImage(NativeImage.Format.RGBA, w, h, false)
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        out.setPixel(x, y, original.getPixel(x, y))
                    }
                }
                out
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        }

        private fun clamp255(v: Int): Int = v.coerceIn(0, 255)

        private fun ItemStack.cacheKey(): String {
            val id = BuiltInRegistries.ITEM.getKey(item)
            return id.toString() + "#" + Integer.toHexString(hashCode())
        }
    }

    /**
     * luaj's touserdata() unwraps LuaUserdata to the raw m_instance, so accept
     * both the wrapper class and the wrapped vanilla object.
     */
    private fun LuaValue.toItemStack(): ItemStack? {
        return when {
            isuserdata() -> {
                when (val u = touserdata()) {
                    is LuaItemStack -> u.stack
                    is ItemStack -> u
                    else -> null
                }
            }
            isstring() -> {
                val optional = BuiltInRegistries.ITEM.get(Identifier.parse(tojstring()))
                if (optional.isPresent) ItemStack(optional.get().value()) else null
            }
            isint() -> {
                val optional = BuiltInRegistries.ITEM.get(toint())
                if (optional.isPresent) ItemStack(optional.get().value()) else null
            }
            else -> null
        }
    }

    private fun LuaValue.toBlockStack(): ItemStack? {
        toItemStack()?.let { return it }
        return when {
            isuserdata() -> {
                val block = when (val u = touserdata()) {
                    is LuaBlockState -> u.blockState.block
                    is net.minecraft.world.level.block.state.BlockState -> u.block
                    else -> null
                } ?: return null
                if (block.asItem() != net.minecraft.world.item.Items.AIR) ItemStack(block.asItem()) else null
            }
            isstring() -> {
                val id = Identifier.parse(tojstring())
                val optional = BuiltInRegistries.BLOCK.get(id)
                if (optional.isPresent) {
                    val block: Block = optional.get().value()
                    if (block.asItem() != net.minecraft.world.item.Items.AIR) ItemStack(block.asItem()) else null
                } else null
            }
            else -> null
        }
    }

    private fun LuaValue.toEntity(): Entity? {
        if (!isuserdata()) return null
        return when (val u = touserdata()) {
            is LuaEntity -> u.entity
            is Entity -> u
            else -> null
        }
    }
}
