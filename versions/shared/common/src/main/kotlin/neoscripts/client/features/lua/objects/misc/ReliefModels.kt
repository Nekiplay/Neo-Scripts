package com.nekiplay.neoscripts.client.features.lua.objects.misc

import com.mojang.blaze3d.platform.NativeImage
import com.nekiplay.neoscripts.common.features.lua.TextureResources
import com.nekiplay.neoscripts.common.features.lua.BlockModels
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite
import net.minecraft.client.renderer.texture.TextureAtlasSprite
import com.nekiplay.neoscripts.client.features.lua.ServerAssets
import com.nekiplay.neoscripts.common.features.lua.RuntimeItems
import com.nekiplay.neoscripts.common.features.lua.RuntimeBlocks
import com.google.gson.JsonParser
import com.nekiplay.neoscripts.common.features.lua.RuntimeBlocks.Kind
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.packs.*
import net.minecraft.server.packs.repository.Pack
import net.minecraft.server.packs.repository.PackCompatibility
import net.minecraft.server.packs.repository.PackSource
import net.minecraft.server.packs.resources.IoSupplier
import net.minecraft.world.flag.FeatureFlagSet
import org.luaj.vm2.LuaValue
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.Optional

/** Bake Lua height maps once. Resource loader threads only see immutable model snapshots. */
internal object ReliefModels {
    private val info = PackLocationInfo("neoscripts_relief", Component.literal("NeoScripts Relief"), PackSource.BUILT_IN, Optional.empty())
    private val models = linkedMapOf<Textures, MutableMap<Identifier, String>>()
    private val replacements = linkedMapOf<Textures, MutableMap<Identifier, ByteArray>>()
    private var queued = false
    private val sessionModels = linkedMapOf<ServerAssets, Map<Identifier, ByteArray>>()

    private fun blockFiles(files: MutableMap<Identifier, ByteArray>, path: String, model: String) {
        files[Identifier.parse("neoscripts:blockstates/$path.json")] =
            """{"variants":{"":{"model":"$model"}}}""".toByteArray()
        files[Identifier.parse("neoscripts:items/$path.json")] =
            """{"model":{"type":"minecraft:model","model":"$model"}}""".toByteArray()
    }

    private fun vanilla(path: String): String {
        val id = Identifier.fromNamespaceAndPath("minecraft", "$path.json")
        // #if MC_26_2
        val pack = Minecraft.getInstance().vanillaPackResources
        // #else
        //| val pack = Minecraft.getInstance().vanillaPackResources.fullResources()
        // #endif
        return requireNotNull(pack.getResource(PackType.CLIENT_RESOURCES, id)) { "Missing vanilla template $id" }
            .get().bufferedReader().use { it.readText() }
    }

    // Reuse Minecraft's multipart connections, rotations, hinges and open/closed variants.
    private fun specialBlock(files: MutableMap<Identifier, ByteArray>, def: RuntimeItems.Definition) {
        val block = requireNotNull(def.block)
        val template = if (def.texture == null) block.model.path.removePrefix("block/") else block.kind.vanilla
        require(template.matches(Regex("[a-z0-9_-]+"))) { "Expected vanilla block name" }
        val state = vanilla("blockstates/$template")
        val item = vanilla("items/$template")
        val models = mutableMapOf<String, String>()
        fun convert(json: String): ByteArray {
            if (def.texture == null) return json.toByteArray()
            val pattern = Regex(""""minecraft:((?:block|item)/[a-z0-9_]+)"""")
            return pattern.replace(json) { match ->
                val source = match.groupValues[1]
                models.getOrPut(source) {
                    val model = JsonParser.parseString(vanilla("models/$source")).asJsonObject
                    val textures = model.getAsJsonObject("textures")
                    for (key in textures.keySet().toList()) textures.addProperty(key, "neoscripts:block/${def.model.path}")
                    val target = "block/${def.model.path}/$source"
                    files[Identifier.parse("neoscripts:models/$target.json")] = model.toString().toByteArray()
                    "\"neoscripts:$target\""
                }
            }.toByteArray()
        }
        files[Identifier.parse("neoscripts:blockstates/${def.base.path}.json")] = convert(state)
        val itemBytes = convert(item)
        files[Identifier.parse("neoscripts:items/${def.base.path}.json")] = itemBytes
        files[Identifier.parse("neoscripts:items/${def.model.path}.json")] = itemBytes
    }

    private val fallback by lazy {
        mutableMapOf<Identifier, ByteArray>().apply {
            for (kind in Kind.entries) {
                val state = vanilla("blockstates/${kind.vanilla}").toByteArray()
                val item = vanilla("items/${kind.vanilla}").toByteArray()
                for (index in 0 until RuntimeBlocks.COUNT) {
                    val path = RuntimeBlocks.carrier(index, kind).path
                    put(Identifier.parse("neoscripts:blockstates/$path.json"), state)
                    put(Identifier.parse("neoscripts:items/$path.json"), item)
                }
            }
        }
    }

    @Synchronized fun installSession(owner: ServerAssets, definitions: List<RuntimeItems.Definition>): Boolean {
        val files = mutableMapOf<Identifier, ByteArray>()
        for (def in definitions) {
            val path = def.model.path
            fun id(key: String) = Identifier.fromNamespaceAndPath("neoscripts", key)
            if (def.block != null) {
                val model = if (def.texture == null) def.block.model.toString() else {
                    val sprite = "neoscripts:block/$path"
                    files[id("textures/block/$path.png")] =
                        java.nio.file.Files.readAllBytes(java.nio.file.Path.of(owner.shaderImage(def.texture)))
                    files[id("models/block/$path.json")] =
                        """{"parent":"minecraft:block/cube_all","textures":{"all":"$sprite"}}""".toByteArray()
                    sprite
                }
                if (def.block.kind != Kind.BLOCK && def.block.kind != Kind.STAIRS) {
                    specialBlock(files, def)
                    continue
                }
                val stairs = def.block.kind == Kind.STAIRS
                val placed = if (stairs && def.texture != null) {
                    for (suffix in listOf("", "_inner", "_outer")) {
                        val parent = if (suffix.isEmpty()) "stairs" else suffix.drop(1) + "_stairs"
                        files[id("models/block/$path$suffix.json")] =
                            """{"parent":"minecraft:block/$parent","textures":{"bottom":"$model","top":"$model","side":"$model"}}""".toByteArray()
                    }
                    model
                } else if (stairs && !model.endsWith("_stairs")) "${model}_stairs" else model
                blockFiles(files, def.base.path, placed)
                val state = id("blockstates/${def.base.path}.json")
                if (stairs) files[state] = BlockVariants.stairs(placed).toByteArray()
                else if (def.block.facing != com.nekiplay.neoscripts.common.features.lua.Placement.FIXED)
                    files[state] = BlockVariants.oriented(placed).toByteArray()
                files[id("items/$path.json")] = files.getValue(id("items/${def.base.path}.json"))
                continue
            }
            val texture = def.texture ?: continue
            files[id("textures/item/$path.png")] = java.nio.file.Files.readAllBytes(java.nio.file.Path.of(owner.shaderImage(texture)))
            files[id("models/item/$path.json")] =
                """{"parent":"minecraft:item/generated","textures":{"layer0":"neoscripts:item/$path"}}""".toByteArray()
            files[id("items/$path.json")] =
                """{"model":{"type":"minecraft:model","model":"neoscripts:item/$path"}}""".toByteArray()
        }
        if (files.isEmpty()) return false
        sessionModels[owner] = files
        return true
    }

    @Synchronized fun removeSession(owner: ServerAssets) {
        if (sessionModels.remove(owner) != null) reload()
    }

    private fun textureSource(sprite: TextureAtlasSprite): TextureResources.Source? {
        val id = sprite.contents().name()
        if (id == MissingTextureAtlasSprite.getLocation()) return null
        val file = id.withPath("textures/${id.path}.png")
        val resource = Minecraft.getInstance().resourceManager.getResource(file).orElse(null) ?: return null
        return TextureResources.Source(file, resource.sourcePackId())
    }

    fun createPack(): Pack {
        TextureResources.item = { stack -> Textures.extractSprite(stack)?.let(::textureSource) }
        TextureResources.block = { state ->
            if (state.isAir) null else textureSource(
                Minecraft.getInstance().modelManager.blockStateModelSet.getParticleMaterial(state).sprite()
            )
        }
        BlockModels.selectItem = { stack, json ->
            selectItemModels(stack, json, Minecraft.getInstance().level)
        }
        BlockModels.read = { path ->
            Minecraft.getInstance().resourceManager.getResource(path).orElse(null)
                ?.openAsReader()?.use { it.readText() }
        }
        val supplier = object : Pack.ResourcesSupplier {
            // #if MC_26_2
            override fun openPrimary(info: PackLocationInfo): PackResources = Snapshot(emptyMap())
            override fun openFull(info: PackLocationInfo, metadata: Pack.Metadata): PackResources =
            // #else
            //| override fun openMetadata(info: PackLocationInfo): PackResources = Snapshot(emptyMap())
            //| override fun openResources(info: PackLocationInfo, metadata: Pack.Metadata): java.util.stream.Stream<PackResources> =
            // #endif
                synchronized(this@ReliefModels) {
                    val files = fallback.toMutableMap()
                    for (group in models.values) for ((key, json) in group) files[key] = json.toByteArray()
                    for (group in replacements.values) files.putAll(group)
                    for (group in sessionModels.values) files.putAll(group)
                    // #if MC_26_2
                    Snapshot(files)
                    // #else
                    //| java.util.stream.Stream.of<PackResources>(Snapshot(files))
                    // #endif
                }
        }
        @Suppress("DEPRECATION")
        val metadata = Pack.Metadata(info.title(), PackCompatibility.COMPATIBLE, FeatureFlagSet.of(), emptyList())
        return Pack(info, supplier, metadata, PackSelectionConfig(true, Pack.Position.TOP, true))
    }

    private class Snapshot(val files: Map<Identifier, ByteArray>) : PackResources by DynamicContentResourcePack {
        override fun location() = info
        override fun getNamespaces(type: PackType): Set<String> =
            if (type == PackType.CLIENT_RESOURCES) files.keys.map { it.namespace }.toSet() else emptySet()

        override fun getResource(type: PackType, id: Identifier): IoSupplier<InputStream>? =
            if (type == PackType.CLIENT_RESOURCES) files[id]?.let { IoSupplier { ByteArrayInputStream(it) } } else null

        override fun listResources(type: PackType, namespace: String, prefix: String, output: PackResources.ResourceOutput) {
            if (type != PackType.CLIENT_RESOURCES) return
            for ((id, bytes) in files) {
                if (id.namespace == namespace && id.path.startsWith(prefix)) output.accept(id, IoSupplier { ByteArrayInputStream(bytes) })
            }
        }
    }

    @Synchronized fun remove(owner: Textures) {
        val removed = replacements.remove(owner)
        if (models.remove(owner) != null || removed != null) reload()
    }

    // Atlas sprites must be square. Minecraft animates successive rows using .mcmeta tick durations.
    fun replace(owner: Textures, kind: String, name: String, path: String) {
        require(kind in setOf("block", "item", "entity")) { "Expected block, item or entity" }
        val id = Identifier.parse(name)
        val file = Identifier.fromNamespaceAndPath(id.namespace, "textures/$kind/${id.path}.png")
        val meta = Identifier.fromNamespaceAndPath(id.namespace, file.path + ".mcmeta")
        val image = com.nekiplay.neoscripts.client.utils.render.ShaderImage.read(java.io.File(path))
        val frames = image.frames()
        val atlas = kind != "entity"
        require(atlas || frames.size == 1) { "Use renderShader for animated entity textures" }
        val width = if (atlas) minOf(512, Integer.highestOneBit(maxOf(16, image.width(), image.height()))) else image.width()
        val height = if (atlas) width else image.height()
        require(height.toLong() * frames.size <= 16384 && width.toLong() * height * frames.size <= 67108864) {
            "Texture strip too large. Reduce frame count or resolution."
        }
        val strip = java.awt.image.BufferedImage(width, height * frames.size, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        val frame = java.awt.image.BufferedImage(image.width(), image.height(), java.awt.image.BufferedImage.TYPE_INT_ARGB)
        val graphics = strip.createGraphics()
        try {
            for ((i, pixels) in frames.withIndex()) {
                frame.setRGB(0, 0, image.width(), image.height(), pixels, 0, image.width())
                graphics.drawImage(frame, 0, i * height, width, height, null)
            }
        } finally {
            graphics.dispose()
        }
        val png = java.io.ByteArrayOutputStream().use {
            javax.imageio.ImageIO.write(strip, "png", it)
            it.toByteArray()
        }
        val animation = if (frames.size == 1) "{}" else {
            val times = image.ends()
            val entries = frames.indices.joinToString { i ->
                val ticks = maxOf(1L, (times[i] - (times.getOrNull(i - 1) ?: 0L) + 25) / 50)
                """{"index":$i,"time":$ticks}"""
            }
            """{"animation":{"frames":[$entries]}}"""
        }
        synchronized(this) {
            val group = replacements.getOrPut(owner) { mutableMapOf() }
            val metadata = animation.toByteArray()
            if (png.contentEquals(group[file]) && metadata.contentEquals(group[meta])) return
            group[file] = png
            group[meta] = metadata
            reload()
        }
    }

    private fun reload() {
        if (queued) return
        queued = true
        val client = Minecraft.getInstance()
        client.schedule {
            synchronized(this) { queued = false }
            client.reloadResourcePacks()
        }
    }

    fun edit(owner: Textures, kind: String, name: String, callback: LuaValue) {
        require(kind in setOf("block", "item", "entity")) { "Expected block, item or entity" }
        val id = Identifier.parse(name)
        val file = Identifier.fromNamespaceAndPath(id.namespace, "textures/$kind/${id.path}.png")
        val source = Minecraft.getInstance().resourceManager.open(file).use { stream ->
            NativeImage.read(stream).use { TexturePixels(it) }
        }
        val output = java.awt.image.BufferedImage(source.width, source.height, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        source.each(callback, false) { x, y, original, result ->
            fun channel(index: Int): Int {
                val n = result.checkdouble(index)
                require(n in 0.0..255.0 && n == n.toInt().toDouble()) { "Expected integer channel 0..255 at ($x,$y)" }
                return n.toInt()
            }
            val color = if (result.arg1().isnil()) original else {
                val alpha = if (result.arg(4).isnil()) original ushr 24 else channel(4)
                (alpha shl 24) or (channel(1) shl 16) or (channel(2) shl 8) or channel(3)
            }
            output.setRGB(x, y, color)
        }
        val png = java.io.ByteArrayOutputStream().use {
            javax.imageio.ImageIO.write(output, "png", it)
            it.toByteArray()
        }
        synchronized(this) {
            val group = replacements.getOrPut(owner) { mutableMapOf() }
            if (png.contentEquals(group[file])) return
            group[file] = png
            reload()
        }
    }

    fun install(owner: Textures, kind: String, name: String, height: LuaValue) {
        require(kind == "block" || kind == "item") { "Expected 'block' or 'item'" }
        val id = Identifier.parse(name)
        fun file(path: String) = Identifier.fromNamespaceAndPath(id.namespace, path)
        val sprite = "$kind/${id.path}"
        val heights = Array(16) { DoubleArray(16) }
        val resources = Minecraft.getInstance().resourceManager
        resources.open(file("textures/$sprite.png")).use { stream ->
            NativeImage.read(stream).use { image ->
                require(image.height >= image.width) { "Expected a square sprite or vertical frames" }
                val grid = TexturePixels(16, 16) { x, y ->
                    image.getPixel((2*x+1)*image.width/32, (2*y+1)*image.width/32)
                }
                grid.each(height, true) { x, y, _, result ->
                    val value = result.arg1()
                    if (value.isnil() || value == LuaValue.FALSE) return@each
                    val depth = value.checkdouble()
                    require(depth.isFinite() && depth in 0.0..8.0) { "Invalid relief at ($x,$y), expected 0..8" }
                    heights[y][x] = depth
                }
            }
        }
        val block = kind == "block"
        val geometry = buildElements(block, heights)
        require(geometry.isNotEmpty()) { "Empty relief for $id" }
        val model = if (block) sprite else "item/neoscripts_relief/${id.path}"
        val properties = if (block) """"parent":"minecraft:block/block"""" else display
        val texture = "${id.namespace}:$sprite"
        val json = """{$properties,"textures":{"tex":"$texture","particle":"$texture"},"elements":[$geometry]}"""
        val files = mutableMapOf(file("models/$model.json") to json)
        if (!block) {
            files[file("items/${id.path}.json")] = """{"model":{"type":"minecraft:select","property":"minecraft:display_context",
                "cases":[{"when":["ground","firstperson_righthand","firstperson_lefthand","thirdperson_righthand","thirdperson_lefthand"],
                "model":{"type":"minecraft:model","model":"${id.namespace}:$model"}}],
                "fallback":{"type":"minecraft:model","model":"$texture"}}}"""
        }
        synchronized(this) {
            val group = models.getOrPut(owner) { mutableMapOf() }
            if (files.any { group[it.key] != it.value }) {
                group.putAll(files)
                reload()
            }
        }
    }

    private const val display = """"display":{
        "ground":{"translation":[0,2,0],"scale":[0.5,0.5,0.5]},
        "thirdperson_righthand":{"translation":[0,3,1],"scale":[0.55,0.55,0.55]},
        "firstperson_righthand":{"rotation":[0,-90,25],"translation":[1.13,3.2,1.13],"scale":[0.68,0.68,0.68]}}"""

    // Outward direction and the four local sprite edges in Minecraft's default UV orientation.
    private enum class Face(val front: String, val left: String, val right: String, val top: String, val bottom: String) {
        SOUTH("south","west","east","up","down"),
        NORTH("north","east","west","up","down"),
        WEST("west","north","south","up","down"),
        EAST("east","south","north","up","down"),
        UP("up","west","east","north","south"),
        DOWN("down","west","east","south","north");

        fun bounds(x: Int, y: Int, h: Double) = when (this) {
            SOUTH -> """[$x,${15-y},16],"to":[${x+1},${16-y},${16+h}]"""
            NORTH -> """[${15-x},${15-y},${-h}],"to":[${16-x},${16-y},0]"""
            WEST -> """[${-h},${15-y},$x],"to":[0,${16-y},${x+1}]"""
            EAST -> """[16,${15-y},${15-x}],"to":[${16+h},${16-y},${16-x}]"""
            UP -> """[$x,16,$y],"to":[${x+1},${16+h},${y+1}]"""
            DOWN -> """[$x,${-h},${15-y}],"to":[${x+1},0,${16-y}]"""
        }
    }

    private fun buildElements(block: Boolean, heights: Array<DoubleArray>): String {
        val elements = mutableListOf<String>()
        if (block) {
            val faces = Face.entries.joinToString { """"${it.front}":{"texture":"#tex","cullface":"${it.front}"}""" }
            elements.add("""{"from":[0,0,0],"to":[16,16,16],"faces":{$faces}}""")
        }
        fun depth(x: Int, y: Int) = heights.getOrNull(y)?.getOrNull(x) ?: 0.0
        for (y in 0..15) for (x in 0..15) {
            val h = heights[y][x]
            if (h == 0.0) continue
            for (face in Face.entries) {
                if (!block && face != Face.SOUTH) continue
                val bounds = if (block) face.bounds(x,y,h) else """[$x,${15-y},${8-h}],"to":[${x+1},${16-y},${8+h}]"""
                val cull = if (block) ""","cullface":"${face.front}"""" else ""
                val faces = mutableListOf<String>()
                fun add(side: String, u: Int = x, end: Int = x+1) {
                    faces.add(""""$side":{"texture":"#tex","uv":[$u,$y,$end,${y+1}]$cull}""")
                }
                add(face.front)
                if (!block) add("north", x+1, x)
                if (depth(x-1,y) < h) add(face.left)
                if (depth(x+1,y) < h) add(face.right)
                if (depth(x,y-1) < h) add(face.top)
                if (depth(x,y+1) < h) add(face.bottom)
                elements.add("""{"from":$bounds,"faces":{${faces.joinToString()}}}""")
            }
        }
        return elements.joinToString()
    }
}
