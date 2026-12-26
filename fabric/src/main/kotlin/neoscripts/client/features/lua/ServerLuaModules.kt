package com.nekiplay.neoscripts.client.features.lua

import com.nekiplay.neoscripts.common.features.lua.ScriptAssetFiles
import org.luaj.vm2.Globals
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction
import java.io.StringReader

/** One resolver per entry. A module keeps its own relative require even in later callbacks. */
internal class ServerLuaModules(private val globals: Globals, private val assets: ServerAssets) {
    private val fallback = globals.get("require")
    private val cache = mutableMapOf<String, LuaValue>()
    private val loading = linkedSetOf<String>()

    fun install(entry: String) {
        globals.set("require", relativeRequire(entry))
    }

    private fun relativeRequire(caller: String) = object : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val name = args.checkjstring(1)
            val path = name.lowercase().removeSuffix(".lua").replace('.', '/') + ".lua"
            if (ScriptAssetFiles.isLua(path)) {
                val folder = caller.substringBeforeLast('/', "")
                val local = if (folder.isEmpty()) path else "$folder/$path"
                val key = if (assets.lua(local) != null) local else path
                val source = assets.lua(key)
                if (source != null) return loadModule(key, source, args.optboolean(2, false))
            }
            // The original server require enforces the built-in allowlist.
            return fallback.invoke(args)
        }
    }

    private fun loadModule(path: String, source: String, cached: Boolean): LuaValue {
        if (cached) cache[path]?.let { return it }
        if (!loading.add(path)) throw LuaError("Circular require: " + (loading.toList() + path).joinToString(" -> "))
        try {
            val env = LuaTable()
            env.set("require", relativeRequire(path))
            env.setmetatable(LuaTable().apply {
                set("__index", globals)
                set("__newindex", globals)
            })
            val result = globals.load(StringReader(source), "@$path", env).call()
            if (cached) cache[path] = result
            return result
        } finally {
            loading.remove(path)
        }
    }
}
