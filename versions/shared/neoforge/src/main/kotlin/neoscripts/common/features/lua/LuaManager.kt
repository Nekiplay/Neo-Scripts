package com.nekiplay.neoscripts.common.features.lua

import com.nekiplay.neoscripts.ServerMain
import com.nekiplay.neoscripts.client.features.lua.LuaClientScript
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
        if (!file.exists() || !file.isFile) {
            throw FileNotFoundException("Script file not found: ${file.path}")
        }

        val scriptName = file.nameWithoutExtension

        try {
            scripts[scriptName] = script

            val scriptGlobals = script.scriptGlobals
            val chunk = loadChunk(file, scriptName, scriptGlobals)
            val result = chunk.call()
            if (script is LuaClientScript) {
                script.imguiLib?.onGlfwInit()
            }
            return result
        } finally {

        }
    }


    fun unloadScript(scriptName: String): Boolean {
        val script = scripts[scriptName] ?: return false
        if (script is LuaClientScript && script.sessionLocked) return false
        script.cleanup()
        // Очищаем кэш текстур для этого скрипта
        TwoRenderObject.clearScriptCache(scriptName)
        // Удаляем сам скрипт из списка
        scripts.remove(scriptName)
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
                ServerMain.LOGGER?.info("Executed autostart script $file")
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("Failed to execute autostart script $file", e)
            }
        }
        return executed
    }

}
