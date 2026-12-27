package com.nekiplay.neoscripts.client.features.lua.objects.modules

import com.nekiplay.neoscripts.ClientMain
import com.nekiplay.neoscripts.ClientMain.LUA_MANAGER
import com.nekiplay.neoscripts.client.features.lua.ClientScriptRequests
import com.nekiplay.neoscripts.client.features.lua.LuaClientScript
import com.nekiplay.neoscripts.client.utils.Utils
import net.neoforged.fml.ModList
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction
import org.luaj.vm2.lib.OneArgFunction
import org.luaj.vm2.lib.ZeroArgFunction
import java.io.File

class ModulesObject(private val owner: LuaClientScript) : LuaValue() {
    override fun call(): LuaValue {
        return this
    }

    override fun get(key: LuaValue): LuaValue {
        val name = key.tojstring()
        if (owner.fromServer && name != "loadScript" && name != "loadScriptFromCode") return NIL
        return when (name) {
            "getLoadedScripts" -> GetLoadedScriptsFunction()
            "getScriptRequirements" -> GetScriptRequirements()
            "loadScript" -> LoadScript()
            "loadScriptFromCode" -> object : VarArgFunction() {
                override fun invoke(args: Varargs): Varargs {
                    // Reuse the caller's globals so nested code inherits its restrictions.
                    return owner.runSource(args.checkjstring(1), "=loadScriptFromCode")
                }
            }
            "unloadScript" -> UnLoadScript()
            "getModLoader" -> GetModLoader()
            "isModLoaded" -> IsModLoaded()
            "getLoadedMods" -> GetLoadedMods()
            "getHWID" -> GetHWID()
            else -> NIL
        } as LuaValue
    }


    private class GetHWID : ZeroArgFunction() {
        override fun call(): LuaValue {
            return valueOf(Utils.getHWID8())
        }
    }

    private class GetLoadedMods : ZeroArgFunction() {
        override fun call(): LuaValue {
            val table = tableOf()
            ModList.get().mods.forEachIndexed { index, meta ->
                val modTable = tableOf()

                // Базовые строки
                modTable.set("name", meta.displayName)
                modTable.set("id", meta.modId)
                modTable.set("description", meta.description)
                modTable.set("version", meta.version.toString())

                // Авторы (NeoForge IModInfo не хранит их отдельно — читаем из mods.toml)
                val authorsTable = tableOf()
                val authors = meta.config.getConfigElement<List<String>>("authors").orElse(emptyList())
                authors.forEachIndexed { i, author ->
                    authorsTable.set(i + 1, author)
                }
                modTable.set("authors", authorsTable)

                table.set(index + 1, modTable)
            }
            return table
        }
    }

    private class GetModLoader : ZeroArgFunction() {
        override fun call(): LuaValue {
            return valueOf("NeoForge")
        }
    }

    private class IsModLoaded : OneArgFunction() {
        override fun call(arg: LuaValue): LuaValue {
            return valueOf(ModList.get().isLoaded(arg.tojstring())) ?: FALSE
        }
    }

    private class UnLoadScript : OneArgFunction() {
        override fun call(arg: LuaValue): LuaValue {
            return valueOf(ClientMain.LUA_MANAGER?.unloadScript(arg.tojstring()) ?: false)
        }
    }

    private inner class LoadScript : OneArgFunction() {
        override fun call(arg: LuaValue): LuaValue {
            if (owner.fromServer) return valueOf(ClientScriptRequests.startModule(arg.checkjstring(), owner.serverAssets))
            val file = File(arg.tojstring())
            if (!file.isFile) return FALSE
            val manager = ClientMain.LUA_MANAGER ?: return FALSE
            manager.unloadScript(file.nameWithoutExtension)
            val script = LuaClientScript(file.nameWithoutExtension, manager)
            manager.executeScript(file, script)
            return TRUE
        }
    }

    private class GetScriptRequirements : OneArgFunction() {
        override fun call(stringName: LuaValue): LuaValue {
            val name = stringName.checkjstring()

            // Используем Set для отслеживания посещенных скриптов (защита от бесконечной рекурсии)
            return buildDependencyTree(name, mutableSetOf())
        }

        private fun buildDependencyTree(scriptName: String, visited: MutableSet<String>): LuaValue {
            val result = tableOf()
            result.set("name", valueOf(scriptName))

            // Если мы уже обрабатывали этот скрипт в этой ветке, выходим (циклическая ссылка)
            if (visited.contains(scriptName)) {
                result.set("circular", TRUE)
                return result
            }
            visited.add(scriptName)

            val dependenciesTable = tableOf()
            var index = 1

            // 1. Находим объект скрипта в менеджере
            val scriptObject = LUA_MANAGER?.getLoadedScripts()?.find { it.scriptName == scriptName }

            if (scriptObject is LuaClientScript) {
                // 2. Если нашли, берем его граф зависимостей
                // Предполагаем, что localDependencyGraph: Map<String, Set<String>>
                scriptObject.localDependencyGraph.get(scriptName)?.forEach { depName ->
                    // РЕКУРСИЯ: вызываем эту же функцию для каждой зависимости
                    // Передаем копию visited, чтобы не блокировать зависимости на разных ветках
                    val subTree = buildDependencyTree(depName, visited.toMutableSet())
                    dependenciesTable.set(index++, subTree)
                }
            }

            result.set("dependencies", dependenciesTable)
            return result
        }
    }

    private class GetLoadedScriptsFunction : ZeroArgFunction() {
        override fun call(): LuaValue {
            val table = tableOf()
            var index = 1
            for (script in LUA_MANAGER?.getLoadedScripts() ?: emptyList()) {
                table.set(index, script.scriptName)
                index++
            }
            return table
        }
    }

    override fun typename(): String = "modules"
    override fun tojstring(): String = "ModulesObject"
    override fun isnil(): Boolean = false
    override fun type(): Int {
        return TUSERDATA
    }
}