package com.nekiplay.neoscripts.common.features.lua

import com.nekiplay.neoscripts.client.features.lua.LuaClientScript
import com.nekiplay.neoscripts.client.features.lua.objects.misc.imgui.ImGuiGuard
import com.nekiplay.neoscripts.client.features.lua.objects.render.TwoRenderObject
import com.nekiplay.neoscripts.server.features.lua.LuaServerScript
import java.io.FileNotFoundException
import net.minecraft.server.MinecraftServer
import org.luaj.vm2.Globals
import org.luaj.vm2.LuaValue
import java.io.File
import java.io.StringReader
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

class LuaManager(val configDir: File?) {
    // Script management
    val scripts = ConcurrentHashMap<String, Script>()
    private val starting = ConcurrentHashMap.newKeySet<String>()

    private val baseModuleSearchPaths = arrayOf(
        "/",
        "libs/",
        "lib/",
        "/libs/",
        "/lib/",
        configDir?.toString() + "/",
        configDir?.resolve("libs/").toString() + "/",
        configDir?.resolve("lib/").toString() + "/",
        configDir?.resolve("scripts/libs/").toString() + "/",
        configDir?.resolve("scripts/lib/").toString() + "/",
        configDir?.resolve("scripts/").toString() + "/",
        configDir?.resolve("neoscripts/scripts/libs/").toString() + "/",
        configDir?.resolve("neoscripts/scripts/lib/").toString() + "/",
        configDir?.resolve("neoscripts/scripts/").toString() + "/"
    )

    private val moduleSearchPaths = CopyOnWriteArrayList<String>().apply {
        addAll(baseModuleSearchPaths)
    }

    fun addSearchPath(path: String) {
        val normalized = path.replace('\\', '/').let { if (it.endsWith("/")) it else "$it/" }
        if (!moduleSearchPaths.contains(normalized)) {
            moduleSearchPaths.add(normalized)
        }
    }

    fun findModuleFile(moduleName: String): File? {
        val normalizedName = moduleName.replace('\\', '/')
        val baseName = if (normalizedName.endsWith(".lua") || normalizedName.endsWith(".luac")) {
            normalizedName.substringBeforeLast('.').replace(".", "/")
        } else {
            normalizedName.replace(".", "/")
        }

        for (path in moduleSearchPaths) {
            // Check direct files
            for (ext in luaExtensions) {
                val file = File("$path$baseName$ext")
                if (file.exists() && file.isFile) {
                    return file
                }
            }
        }
        return null
    }

    companion object {
        // Cache module file extensions
        private val luaExtensions = arrayOf(".lua", ".luac")
        // Precompute config paths

        fun loadChunk(file: File, name: String, scriptGlobals: Globals): LuaValue {
            if (!file.isFile || !file.canRead()) {
                throw FileNotFoundException("Cannot read script: ${file.path}")
            }
            return if (file.extension.equals("luac", ignoreCase = true)) {
                file.inputStream().use { stream ->
                    scriptGlobals.load(stream, name, "b", scriptGlobals)
                }
            } else {
                scriptGlobals.load(StringReader(file.readText()), name)
            }
        }
    }

    fun getScript(file: File, serverSide: Boolean, server: MinecraftServer? = null): Script {
        val scriptName = file.nameWithoutExtension
        if (serverSide && server != null) {
            return LuaServerScript(scriptName, this, server)
        }
        else {
            return LuaClientScript(scriptName, this)
        }
    }

    fun executeScript(file: File, script: Script): Any {
        check((scripts[file.nameWithoutExtension] as? LuaClientScript)?.sessionLocked != true) {
            "Cannot replace a server script during this session"
        }
        val name = script.scriptName
        if (script is LuaClientScript) check(!ImGuiGuard.inCallback) { "Cannot load scripts during ImGui callbacks" }
        check(starting.add(name)) { "Recursive script load: $name" }
        try {
            // Parse the exact chunk that will run before touching the previous instance.
            val chunk = loadChunk(file, name, script.scriptGlobals)
            unloadScript(name)
            try {
                val result = chunk.call()
                if (script is LuaClientScript) script.imguiLib?.onGlfwInit()
                scripts[name] = script
                return result
            } catch (failure: Throwable) {
                try {
                    dispose(script)
                } catch (cleanup: Throwable) {
                    failure.addSuppressed(cleanup)
                }
                throw failure
            }
        } finally {
            starting.remove(name)
        }
    }

    private fun dispose(script: Script) {
        try {
            script.cleanup()
        } finally {
            if (script is LuaClientScript) TwoRenderObject.clearScriptCache(script.scriptName)
        }
    }

    fun unloadScript(scriptName: String): Boolean {
        val script = scripts[scriptName] ?: return false
        if (script is LuaClientScript && script.sessionLocked) return false
        if (script is LuaClientScript && ImGuiGuard.inCallback) {
            throw IllegalStateException("Cannot unload $scriptName during an ImGui callback")
        }
        if (!scripts.remove(scriptName, script)) return false
        dispose(script)
        return true
    }

    fun getLoadedScripts(): List<Script> {
        return scripts.values.toList()
    }

    /**
     * Выполняет все скрипты (*.lua, *.luac) в указанной папке автозапуска,
     * отсортированные по имени файла. Используется для neoscripts/autostart.
     *
     * Скрипты создаются как CommonLuaScript: они содержат только общие для
     * клиента и сервера библиотеки и выполняются один раз из
     * ServerMain.onInitialize (на обеих сторонах), до заморозки реестров —
     * поэтому могут регистрировать предметы/блоки как обычный Fabric-мод.
     * Возвращает количество успешно выполненных скриптов.
     */
    fun runAutostartScripts(dir: File): Int {
        if (!dir.exists()) return 0
        dir.mkdirs()

        val scriptFiles = dir.listFiles { file ->
            file.isFile && (file.name.endsWith(".lua") || file.name.endsWith(".luac"))
        }?.sortedBy { it.name.lowercase() } ?: return 0

        var executed = 0
        for (file in scriptFiles) {
            try {
                val scriptName = file.nameWithoutExtension
                val script = CommonLuaScript(scriptName, this)
                executeScript(file, script)
                executed++
                println("Autostart script \"${file.name}\" executed successfully")
            } catch (e: Exception) {
                println("Error executing autostart script \"${file.name}\": " + e.message)
                e.printStackTrace()
            }
        }
        return executed
    }

}
