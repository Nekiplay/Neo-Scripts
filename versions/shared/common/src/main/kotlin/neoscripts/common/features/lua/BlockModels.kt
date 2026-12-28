package com.nekiplay.neoscripts.common.features.lua

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.item.ItemStack
import net.minecraft.resources.Identifier
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.Property
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue

/** Installed by the client pack provider. Dedicated servers never link Minecraft client classes. */
internal object BlockModels {
    @Volatile var read: ((Identifier) -> String?)? = null

    @Volatile var selectItem: ((ItemStack, JsonElement) -> List<Identifier>)? = null

    fun lookupItem(stack: ItemStack, all: Boolean = false): LuaValue {
        val load = read ?: return LuaValue.NIL
        val select = selectItem ?: return LuaValue.NIL
        if (stack.isEmpty) return LuaValue.NIL
        val id = stack.get(DataComponents.ITEM_MODEL) ?: return LuaValue.NIL
        return try {
            val file = cachedReader(load)
            val text = file(id.withPath("items/${id.path}.json")) ?: return LuaValue.NIL
            val root = JsonParser.parseString(text).asJsonObject.get("model") ?: return LuaValue.NIL
            val result = LuaTable()
            var count = 0
            for ((index, modelId) in select(stack, root).withIndex()) {
                val json = resolveJson(modelId, file) ?: continue
                val model = ScriptStorage.decode(json).checktable()
                model.set("group", LuaValue.valueOf(index + 1))
                if (!all) return model
                result.set(++count, model)
            }
            if (count == 0) LuaValue.NIL else result
        } catch (_: Exception) {
            LuaValue.NIL
        }
    }

    private fun cachedReader(load: (Identifier) -> String?): (Identifier) -> String? {
        val files = mutableMapOf<Identifier, String?>()
        return { path ->
            if (path.path.split('/').any { it == ".." || it == "." }) null
            else files.getOrPut(path) { load(path) }
        }
    }

    private fun <T : Comparable<T>> value(state: BlockState, p: Property<T>) = p.getName(state.getValue(p))

    fun lookup(state: BlockState, all: Boolean = false): LuaValue {
        val load = read ?: return LuaValue.NIL
        return try {
            val id = BuiltInRegistries.BLOCK.getKey(state.block)
            val properties = state.properties.associate { it.name to value(state, it) }
            val file = cachedReader(load)
            val text = file(id.withPath("blockstates/${id.path}.json")) ?: return LuaValue.NIL
            val root = JsonParser.parseString(text).asJsonObject
            val result = LuaTable()
            var count = 0
            for ((group, entry) in select(root, properties).withIndex()) {
                val choices = if (entry.isJsonArray) entry.asJsonArray.toList() else listOf(entry)
                for (choice in choices) {
                    val model = resolve(choice.asJsonObject, file) ?: continue
                    model.set("group", LuaValue.valueOf(group + 1))
                    if (!all) return model
                    result.set(++count, model)
                }
            }
            if (count == 0) LuaValue.NIL else result
        } catch (_: Exception) {
            LuaValue.NIL
        }
    }

    private fun select(root: JsonObject, props: Map<String, String>): List<JsonElement> {
        fun match(key: String, pattern: String): Boolean {
            val actual = props[key] ?: return false
            return (actual in pattern.removePrefix("!").split('|')) != pattern.startsWith("!")
        }
        fun matches(condition: JsonObject): Boolean = condition.entrySet().all { (key, term) ->
            when (key) {
                "OR" -> term.asJsonArray.any { matches(it.asJsonObject) }
                "AND" -> term.asJsonArray.all { matches(it.asJsonObject) }
                else -> match(key, term.asString)
            }
        }
        val parts = mutableListOf<JsonElement>()
        root.getAsJsonObject("variants")?.entrySet()?.firstOrNull { (key, _) ->
            key.isBlank() || key.split(',').all { field ->
                match(field.substringBefore('=').trim(), field.substringAfter('=').trim())
            }
        }?.let { parts.add(it.value) }
        root.getAsJsonArray("multipart")?.forEach {
            val part = it.asJsonObject
            if (!part.has("when") || matches(part.getAsJsonObject("when"))) parts.add(part.get("apply"))
        }
        return parts
    }

    private fun resolve(choice: JsonObject, file: (Identifier) -> String?): LuaTable? {
        val id = Identifier.parse(choice.get("model").asString)
        val merged = resolveJson(id, file) ?: return null
        for (key in listOf("x", "y", "z", "weight"))
            merged.addProperty(key, choice.get(key)?.asInt ?: if (key == "weight") 1 else 0)
        merged.addProperty("uvlock", choice.get("uvlock")?.asBoolean ?: false)
        return ScriptStorage.decode(merged).checktable()
    }

    fun resolveJson(id: Identifier, file: (Identifier) -> String?, overrides: Map<String, String> = emptyMap()): JsonObject? {
        val seen = mutableSetOf<Identifier>()
        val merged = JsonObject()
        val textures = JsonObject()
        overrides.forEach { (key, value) -> textures.addProperty(key, value) }
        var current = id
        var raw: String? = null
        while (seen.size < 32 && seen.add(current)) {
            val json = file(current.withPath("models/${current.path}.json")) ?: break
            if (raw == null) raw = json
            val data = JsonParser.parseString(json).asJsonObject
            for ((key, field) in data.entrySet()) {
                if (key == "textures") {
                    for ((name, texture) in field.asJsonObject.entrySet())
                        if (!textures.has(name)) textures.add(name, texture)
                } else if (!merged.has(key)) merged.add(key, field)
            }
            current = Identifier.parse(data.get("parent")?.asString ?: break)
        }
        if (raw == null) return null
        for (name in textures.keySet().toList()) {
            var texture = textures.get(name)
            val visited = mutableSetOf<String>()
            while (texture.isJsonPrimitive && texture.asString.startsWith("#") && visited.add(texture.asString)) {
                texture = textures.get(texture.asString.drop(1)) ?: break
            }
            textures.add(name, texture)
        }
        merged.add("textures", textures)
        merged.addProperty("id", id.toString())
        merged.addProperty("json", raw)
        return merged
    }
}
