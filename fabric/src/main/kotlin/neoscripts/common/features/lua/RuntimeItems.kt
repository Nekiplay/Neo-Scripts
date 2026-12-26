package com.nekiplay.neoscripts.common.features.lua

import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.CustomData
import org.luaj.vm2.*
import org.luaj.vm2.compiler.LuaC
import org.luaj.vm2.lib.BaseLib
import org.luaj.vm2.lib.DebugLib
import org.luaj.vm2.lib.PackageLib
import java.io.StringReader

/** Runtime items travel as vanilla stacks. No registry mutation or numeric ID allocation. */
object RuntimeItems {
    private const val MARKER = "neoscripts:runtime_item"
    private val groups = linkedMapOf<Any, MutableMap<String, Definition>>()
    @Volatile private var active = emptyMap<String, Definition>()

    data class Definition(val id: String, val name: String, val base: Identifier, val size: Int,
                          val model: Identifier, val texture: String?) {
        fun stack(): ItemStack {
            val stack = BuiltInRegistries.ITEM.get(base).orElseThrow().value().defaultInstance
            stack.set(DataComponents.ITEM_NAME, Component.literal(name))
            stack.set(DataComponents.MAX_STACK_SIZE, size)
            stack.set(DataComponents.ITEM_MODEL, model)
            val tag = stack.get(DataComponents.CUSTOM_DATA)?.copyTag() ?: CompoundTag()
            tag.putString(MARKER, id)
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag))
            return stack
        }
    }

    @Synchronized fun install(owner: Any, items: List<Definition>) {
        if (items.isEmpty()) return
        val group = groups.getOrPut(owner) { mutableMapOf() }
        for (item in items) group[item.id] = item
        active = groups.values.flatMap { it.values }.associateBy { it.id }
    }

    @Synchronized fun clear(owner: Any) {
        if (groups.remove(owner) != null) active = groups.values.flatMap { it.values }.associateBy { it.id }
    }

    @JvmStatic fun stack(id: String): ItemStack? = active[id]?.stack()
    @JvmStatic fun ids(): Set<String> = active.keys

    fun identifier(stack: ItemStack): String? {
        val tag = stack.get(DataComponents.CUSTOM_DATA) ?: return null
        return tag.copyTag().getString(MARKER).orElse(null)
    }

    private fun definition(raw: String, settings: LuaTable): Definition {
        val id = Identifier.parse(raw)
        require(raw == id.toString() && id.namespace != "minecraft" && id.namespace.matches(Regex("[a-z0-9_-]+")) && raw.length <= 120 &&
            id.path.matches(Regex("[a-z0-9_-]+(/[a-z0-9_-]+)*")) && !BuiltInRegistries.ITEM.containsKey(id)) {
            "Expected an unused custom item ID: $raw"
        }
        val fields = setOf("name", "base", "maxStackSize", "texture", "model")
        for (key in settings.keys()) require(key.tojstring() in fields) { "Unsupported runtime item field: $key" }
        val base = Identifier.parse(settings.get("base").optjstring("minecraft:paper"))
        val item = BuiltInRegistries.ITEM.get(base).orElseThrow { LuaError("Unknown base item: $base") }.value()
        val size = settings.get("maxStackSize").optint(item.defaultInstance.maxStackSize)
        require(base.namespace == "minecraft" && !item.defaultInstance.isEmpty && size in 1..item.defaultInstance.maxStackSize)
        val name = settings.get("name").optjstring(raw)
        require(name.length in 1..256)
        val texture = settings.get("texture").optjstring(null)
        val model = if (texture != null) {
            require(ScriptAssetFiles.valid(texture) && texture.substringAfterLast('.').lowercase() in setOf("png", "jpg", "jpeg"))
            require(settings.get("model").isnil()) { "Use texture or model" }
            Identifier.fromNamespaceAndPath("neoscripts", "runtime/${id.namespace}/${id.path}")
        } else Identifier.parse(settings.get("model").optjstring(base.toString()))
        return Definition(raw, name, base, size, model, texture)
    }

    /** Only item declarations and bundled Lua dependencies are available on both peers. */
    fun evaluate(entries: List<String>, source: (String) -> String?): List<Definition> {
        val definitions = linkedMapOf<String, Definition>()
        val content = LuaTable()
        val settings = luaFn { if (it.arg1().isnil()) LuaTable() else it.checktable(1) }
        for (alias in listOf("createSettings", "itemSettings", "contentSettings")) content.set(alias, settings)
        content.set("registerItem", luaFn { args ->
            val id = args.checkjstring(1)
            require(id !in definitions && definitions.size < 256) { "Duplicate item or too many runtime items: $id" }
            definitions[id] = definition(id, args.opttable(2, LuaTable()))
            LuaValue.valueOf(id)
        })
        var budget = 200000
        for (entry in entries) {
            val globals = Globals()
            LuaC.install(globals)
            globals.load(BaseLib())
            globals.load(PackageLib())
            globals.load(object : DebugLib() {
                override fun onInstruction(pc: Int, v: Varargs, top: Int) {
                    if (--budget < 0) throw LuaError("Common item script exceeded its instruction limit")
                }
            })
            val allowed = setOf("assert", "error", "ipairs", "pairs", "next", "type", "tonumber", "tostring", "select")
            for (key in globals.keys()) if (key.tojstring() !in allowed) globals.set(key, LuaValue.NIL)
            globals.set("require", luaFn {
                when (it.checkjstring(1)) {
                    "content", "registrar", "dynamic_content", "content_lib" -> content
                    else -> throw LuaError("Only content and bundled modules are available in common item scripts")
                }
            })
            PackageModules(globals, source).install(entry)
            globals.load(StringReader(requireNotNull(source(entry))), "@$entry").call()
        }
        return definitions.values.toList()
    }
}
