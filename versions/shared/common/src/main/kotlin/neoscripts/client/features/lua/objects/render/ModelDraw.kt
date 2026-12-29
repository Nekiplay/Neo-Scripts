package com.nekiplay.neoscripts.client.features.lua.objects.render

import com.google.gson.JsonObject
import com.mojang.blaze3d.platform.NativeImage
import net.minecraft.client.renderer.texture.DynamicTexture
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.model.geom.EntityModelSet
import net.minecraft.client.model.geom.ModelLayerLocation
import net.minecraft.client.model.geom.ModelLayers
import com.nekiplay.neoscripts.client.utils.render.LuaPostEffects
import com.nekiplay.neoscripts.client.utils.render.primitive.PrimitiveRenderer
import com.nekiplay.neoscripts.client.utils.render.primitive.TexturedQuadRenderer
import com.nekiplay.neoscripts.common.features.lua.BlockModels
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.state.level.CameraRenderState
import net.minecraft.resources.Identifier
import net.minecraft.world.phys.Vec3
import org.joml.Matrix3x2f
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import java.io.File
import java.lang.ref.WeakReference
import kotlin.math.cos

internal class ModelFace(val texture: Identifier, val points: List<Vector3f>, val uv: FloatArray)

internal class ModelDraw(val faces: List<ModelFace>, val pos: Vec3, val scale: Float,
                         val rotation: Quaternionf, val throughWalls: Boolean) {
    companion object : PrimitiveRenderer<ModelDraw> {
        override fun submitPrimitives(state: ModelDraw, camera: CameraRenderState) {
            val p = state.pos.subtract(camera.pos)
            val matrix = Matrix4f().translate(p.x.toFloat(), p.y.toFloat(), p.z.toFloat())
                .rotate(state.rotation).scale(state.scale)
            for (face in state.faces) {
                val buffer = TexturedQuadRenderer.buffer(face.texture, state.throughWalls)
                for ((i, v) in face.points.withIndex()) {
                    buffer.addVertex(matrix, v.x, v.y, v.z)
                        .setUv(face.uv[if (i < 2) 0 else 2], face.uv[if (i == 0 || i == 3) 1 else 3])
                        .setColor(255, 255, 255, 255)
                }
            }
        }
    }
}

private data class ModelKey(val id: Identifier, val file: File?, val modified: Long, val textures: Map<String, String>)

private object Models {
    private val cache = LinkedHashMap<ModelKey, List<ModelFace>>(16, .75f, true)
    private var modelSet = WeakReference<Any>(null)

    @Synchronized fun load(name: String, overrides: Map<String, String>, local: Boolean): List<ModelFace> {
        val client = Minecraft.getInstance()
        val manager = client.resourceManager
        // The resource manager survives pack reloads, the baked model set does not.
        val current = client.modelManager.blockStateModelSet
        if (modelSet.get() !== current) {
            cache.clear()
            modelSet = WeakReference<Any>(current)
        }
        val file = if (local && name.endsWith(".json")) File(name).takeIf { it.isFile } else null
        val id = if (file != null) Identifier.parse("neoscripts:local_model") else {
            val resource = Identifier.parse(name.removeSuffix(".json"))
            resource.withPath(resource.path.removePrefix("models/"))
        }
        val key = ModelKey(id, file, file?.lastModified() ?: 0L, overrides)
        cache[key]?.let { return it }
        fun read(path: Identifier): String? {
            require(path.path.split('/').none { it == ".." || it == "." })
            if (file != null && path == id.withPath("models/${id.path}.json")) return file.readText()
            return manager.getResource(path).orElse(null)?.openAsReader()?.use { it.readText() }
        }
        val faces = when (id.toString()) {
            "minecraft:player_armor", "minecraft:player_slim_armor" ->
                armorFaces(client.entityModels, id.path == "player_slim_armor", overrides)
            else -> {
                val json = BlockModels.resolveJson(id, ::read, overrides) ?: error("Model not found: $name")
                if (!json.has("elements") && json.getAsJsonObject("textures").has("layer0"))
                    generatedFaces(client, json.getAsJsonObject("textures"))
                else modelFaces(json)
            }
        }
        require(faces.isNotEmpty()) { "Expected a model with elements and faces" }
        if (cache.size >= 128) cache.remove(cache.keys.first())
        cache[key] = faces
        return faces
    }
}

private fun modelTexture(texture: String): Identifier {
    val resource = Identifier.parse(texture)
    require(resource.path.split('/').none { it == ".." || it == "." })
    // Local PNGs are already registered with the texture manager.
    if (resource.namespace == "neoscripts" && resource.path.startsWith("texture_")) return resource
    val relative = resource.path.removePrefix("textures/").removeSuffix(".png")
    return resource.withPath("textures/$relative.png")
}

private fun generatedFaces(client: Minecraft, textures: JsonObject): List<ModelFace> = buildList {
    var layer = 0
    while (textures.has("layer$layer")) {
        val texture = modelTexture(textures.get("layer$layer").asString)
        val resource = client.resourceManager.getResource(texture).orElse(null)
        fun append(image: NativeImage) {
            // Animated item sheets use the first square frame.
            val h = minOf(image.width, image.height)
            addAll(spriteFaces(texture, image.width, h, image.height, layer) { x, y ->
                image.getPixel(x, y) ushr 24 != 0
            })
        }
        if (resource != null) {
            resource.open().use { stream -> NativeImage.read(stream).use(::append) }
        } else {
            val dynamic = client.textureManager.getTexture(texture) as? DynamicTexture
            append(dynamic?.pixels ?: error("Missing item texture $texture"))
        }
        layer++
    }
}

// Extrude the sprite by one model pixel. Merge adjacent boundary pixels into strips.
internal fun spriteFaces(texture: Identifier, width: Int, height: Int, sheetHeight: Int,
                         layer: Int, opaque: (Int, Int) -> Boolean): List<ModelFace> = buildList {
    val z = 1f / 32 + layer * 0.0001f
    fun u(x: Int) = x.toFloat() / width
    fun v(y: Int) = y.toFloat() / sheetHeight
    fun point(x: Int, y: Int, depth: Float) = Vector3f(u(x) - .5f, .5f - y.toFloat() / height, depth)
    fun quad(a: Vector3f, b: Vector3f, c: Vector3f, d: Vector3f, uv: FloatArray) {
        add(ModelFace(texture, listOf(a, b, c, d), uv))
    }
    quad(point(0,0,z), point(0,height,z), point(width,height,z), point(width,0,z),
        floatArrayOf(0f,0f,1f,v(height)))
    quad(point(width,0,-z), point(width,height,-z), point(0,height,-z), point(0,0,-z),
        floatArrayOf(1f,0f,0f,v(height)))
    fun filled(x: Int, y: Int) = x in 0 until width && y in 0 until height && opaque(x, y)
    for (side in listOf(-1, 1)) {
        for (y in 0 until height) {
            var start = -1
            for (x in 0..width) {
                if (filled(x,y) && !filled(x,y + side)) {
                    if (start < 0) start = x
                } else if (start >= 0) {
                    val edge = if (side < 0) y else y + 1
                    val depth = side * z
                    quad(point(start,edge,depth), point(start,edge,-depth),
                        point(x,edge,-depth), point(x,edge,depth),
                        floatArrayOf(u(start),v(y),u(x),v(y+1)))
                    start = -1
                }
            }
        }
        for (x in 0 until width) {
            var start = -1
            for (y in 0..height) {
                if (filled(x,y) && !filled(x + side,y)) {
                    if (start < 0) start = y
                } else if (start >= 0) {
                    val edge = if (side < 0) x else x + 1
                    val depth = side * z
                    quad(point(edge,start,depth), point(edge,y,depth),
                        point(edge,y,-depth), point(edge,start,-depth),
                        floatArrayOf(u(x),v(start),u(x+1),v(y)))
                    start = -1
                }
            }
        }
    }
}

internal fun armorFaces(models: EntityModelSet, slim: Boolean, textures: Map<String, String>): List<ModelFace> = buildList {
    val layers = if (slim) ModelLayers.PLAYER_SLIM_ARMOR else ModelLayers.PLAYER_ARMOR
    val armor = modelTexture(textures["armor"] ?: "minecraft:entity/equipment/humanoid/diamond")
    val leggings = modelTexture(textures["leggings"] ?: "minecraft:entity/equipment/humanoid_leggings/diamond")
    val stack = PoseStack()
    // Humanoid coordinates point down from the shoulders and face negative Z.
    stack.translate(0f, .5f, 0f)
    stack.scale(1f, -1f, -1f)
    fun layer(key: ModelLayerLocation, texture: Identifier, vararg parts: String) {
        val root = models.bakeLayer(key)
        for (part in parts) {
            if (!root.hasChild(part)) continue
            root.getChild(part).visit(stack) { pose, _, _, cube ->
                for (polygon in cube.polygons) {
                    val vertices = polygon.vertices()
                    // Vanilla polygons start at the upper right. Keep mirrored UVs intact.
                    val points = List(4) { i ->
                        val v = vertices[(i + 1) % 4]
                        pose.pose().transformPosition(Vector3f(v.worldX(), v.worldY(), v.worldZ()))
                    }
                    val uv = floatArrayOf(vertices[1].u(), vertices[1].v(), vertices[3].u(), vertices[3].v())
                    add(ModelFace(texture, points, uv))
                }
            }
        }
    }
    layer(layers.head(), armor, "head")
    layer(layers.chest(), armor, "body", "left_arm", "right_arm")
    layer(layers.legs(), leggings, "body", "left_leg", "right_leg")
    layer(layers.feet(), armor, "left_leg", "right_leg")
}

private fun JsonObject.vector(key: String): Vector3f {
    val a = getAsJsonArray(key)
    return Vector3f(a[0].asFloat, a[1].asFloat, a[2].asFloat)
}

internal fun modelFaces(json: JsonObject): List<ModelFace> = buildList {
    val textures = json.getAsJsonObject("textures")
    for (entry in json.getAsJsonArray("elements") ?: error("Model has no elements")) {
        val element = entry.asJsonObject
        val a = element.vector("from")
        val b = element.vector("to")
        val transform = Matrix4f().scale(1f / 16).translate(-8f, -8f, -8f)
        element.getAsJsonObject("rotation")?.let { r ->
            val origin = r.vector("origin")
            transform.translate(origin)
            if (!r.has("axis")) {
                fun angle(key: String) = Math.toRadians(r.get(key)?.asDouble ?: 0.0).toFloat()
                transform.rotateZYX(angle("z"), angle("y"), angle("x"))
            } else {
                val angle = Math.toRadians(r.get("angle").asDouble).toFloat()
                val axis = when (r.get("axis").asString) {
                    "x" -> Vector3f(1f, 0f, 0f)
                    "y" -> Vector3f(0f, 1f, 0f)
                    "z" -> Vector3f(0f, 0f, 1f)
                    else -> error("Invalid rotation axis")
                }
                transform.rotate(angle, axis)
                if (r.get("rescale")?.asBoolean == true) {
                    val k = 1f / cos(angle)
                    transform.scale(k + axis.x*(1-k), k + axis.y*(1-k), k + axis.z*(1-k))
                }
            }
            transform.translate(origin.negate())
        }
        // Corner bits select the upper X, Y, Z bounds. Order is TL, BL, BR, TR.
        for ((side, value) in element.getAsJsonObject("faces").entrySet()) {
            val face = value.asJsonObject
            val slot = face.get("texture").asString
            val texture = if (slot.startsWith("#")) textures.get(slot.drop(1))?.asString
                ?: error("Missing texture $slot") else slot
            val path = modelTexture(texture)
            val (corners, defaults) = when (side) {
                "south" -> "6457" to floatArrayOf(a.x,16-b.y,b.x,16-a.y)
                "north" -> "3102" to floatArrayOf(16-b.x,16-b.y,16-a.x,16-a.y)
                "east" -> "7513" to floatArrayOf(16-b.z,16-b.y,16-a.z,16-a.y)
                "west" -> "2046" to floatArrayOf(a.z,16-b.y,b.z,16-a.y)
                "up" -> "2673" to floatArrayOf(a.x,a.z,b.x,b.z)
                "down" -> "4015" to floatArrayOf(a.x,16-b.z,b.x,16-a.z)
                else -> error("Invalid model face $side")
            }
            val turns = (face.get("rotation")?.asInt ?: 0) / 90
            val points = List(4) { i ->
                val bits = corners[(i - turns) and 3].digitToInt()
                transform.transformPosition(Vector3f(if (bits and 1 == 0) a.x else b.x,
                    if (bits and 2 == 0) a.y else b.y, if (bits and 4 == 0) a.z else b.z))
            }
            val uv = face.getAsJsonArray("uv")
            add(ModelFace(path, points, FloatArray(4) { (uv?.get(it)?.asFloat ?: defaults[it]) / 16f }))
        }
    }
}

internal fun renderModel(args: Varargs, i: Int, defaultSize: Double, local: Boolean, loadTexture: (String) -> Identifier?,
                         draw: (List<ModelFace>, Float, Quaternionf) -> Unit): Varargs = try {
    val model = args.arg(i)
    val name = if (model.istable()) model.rawget("id").checkjstring() else model.checkjstring()
    val textures = args.arg(i + 1)
    val overrides = mutableMapOf<String, String>()
    if (!textures.isnil()) {
        val table = textures.checktable()
        for (key in table.keys()) {
            val value = table.rawget(key).checkjstring()
            overrides[key.checkjstring().removePrefix("#")] =
                if (local && value.endsWith(".png") && File(value).isFile)
                    (loadTexture(value) ?: error("Cannot load texture $value")).toString()
                else value
        }
    }
    val scale = args.optdouble(i + 2, defaultSize).toFloat()
    require(scale.isFinite() && scale > 0) { "Invalid model size" }
    fun radians(degrees: Double) = Math.toRadians(degrees).toFloat().also { require(it.isFinite()) }
    val rotation = Quaternionf().rotationYXZ(-radians(args.optdouble(i + 3, 0.0)),
        radians(args.optdouble(i + 4, 0.0)), radians(args.optdouble(i + 5, 0.0)))
    if (model.istable()) {
        fun angle(axis: String) = -radians(model.rawget(axis).optdouble(0.0))
        rotation.rotateYXZ(angle("y"), angle("x"), angle("z"))
    }
    draw(Models.load(name, overrides, local), scale, rotation)
    LuaValue.TRUE
} catch (e: Exception) {
    LuaValue.varargsOf(LuaValue.FALSE, LuaValue.valueOf(e.message ?: "Model rendering failed"))
}

// Orthographic projection maps each rectangular face to a parallelogram.
// Use the same affine transform for the GUI texture and its shader mask.
internal fun drawHudModel(gui: GuiGraphicsExtractor, x: Float, y: Float, faces: List<ModelFace>,
                          size: Float, rotation: Quaternionf, effect: LuaPostEffects.MaskEffect?) {
    val projected = faces.map { face ->
        face to face.points.map { rotation.transform(Vector3f(it)) }
    }.sortedBy { (_, p) -> p[0].z + p[2].z }
    val pose = gui.pose()
    for ((face, points) in projected) {
        val a = points[0]
        val right = points[3].sub(a)
        val down = points[1].sub(a)
        if (down.x * right.y - down.y * right.x <= 1e-7f) continue
        val (u, v, endU, endV) = face.uv
        pose.pushMatrix()
        try {
            pose.mul(Matrix3x2f(right.x * size, -right.y * size,
                down.x * size, -down.y * size, x + a.x * size, y - a.y * size))
            effect?.quad(pose, 0, 0, 1, 1, -1, face.texture, u, v, endU, endV)
            gui.blit(face.texture, 0, 0, 1, 1, u, endU, v, endV)
        } finally {
            pose.popMatrix()
        }
    }
}
