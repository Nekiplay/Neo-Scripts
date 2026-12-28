package com.nekiplay.neoscripts

import com.nekiplay.neoscripts.common.network.RegistryView

import com.nekiplay.neoscripts.server.features.lua.ServerScriptCommands
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.nekiplay.neoscripts.client.events.main.Callback
import com.nekiplay.neoscripts.client.events.main.EventBus
import com.nekiplay.neoscripts.common.features.lua.LuaManager
import com.nekiplay.neoscripts.server.features.modules.ModuleManager.registerInbuilt
import com.nekiplay.neoscripts.common.features.creative.DynamicCreativeTab
import com.nekiplay.neoscripts.server.features.modules.misc.LuaEvents
import io.github.classgraph.ClassGraph
import net.fabricmc.api.ModInitializer
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.ServerStarted
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.ServerStopped
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.ChatFormatting
import net.minecraft.resources.Identifier
import net.minecraft.server.MinecraftServer
import net.minecraft.world.level.storage.LevelResource
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.io.File
import java.nio.file.Files
import java.nio.file.Path


object ServerMain : ModInitializer {
    const val NAMESPACE: String = "neoscripts"

    @JvmStatic
    fun id(path: String): Identifier {
        return Identifier.fromNamespaceAndPath(NAMESPACE, path)
    }

    const val MOD_ID: String = "neoscripts"
    @JvmField
    val LOGGER: Logger? = LoggerFactory.getLogger(MOD_ID)
    @JvmField
    var LUA_MANAGER: LuaManager? = null /* For server side scripts*/
    @JvmField
    var LUA_MANAGER_COMMON: LuaManager? = null /* For server and client side scripts*/
    @JvmField
    val CONFIG_DIR: Path = FabricLoader.getInstance().configDir.resolve(MOD_ID)

    val PREFIX: String =
        ChatFormatting.GRAY.toString() + "[" + ChatFormatting.GOLD + "Neo Scripts" + ChatFormatting.GRAY + "] " + ChatFormatting.RESET
    const val LOG_PREFIX: String = "[Neo Scripts] "
    @JvmField
    val GSON: Gson = GsonBuilder().setPrettyPrinting().create()
    @JvmField
    val GSON_COMPACT: Gson = GsonBuilder().create()
    @JvmField
    var SERVER: MinecraftServer? = null
    @JvmField
    var scriptsDir: File? = null

    fun saveConfig(){
        LUA_MANAGER?.getLoadedScripts()?.forEach { script ->
            LUA_MANAGER?.unloadScript(script.scriptName)
        }
        LUA_MANAGER_COMMON?.getLoadedScripts()?.forEach { script ->
            LUA_MANAGER?.unloadScript(script.scriptName)
        }
    }

    private val startUpScriptNames = arrayOf("autoload.lua", "startup.lua", ("init.lua"))

    // Автозагрузка откладывается до первого тика сервера: во время SERVER_STARTED
    // миры уже созданы, но командный диспетчер (/summon и т.п.) ещё не готов.
    private var autoloadPending = false

    private fun runAutoloadScripts(server: MinecraftServer) {
        val manager = LUA_MANAGER ?: return
        val dir = scriptsDir ?: return
        for (name in startUpScriptNames) {
            val autoLoadScript: File = File(dir, name)
            if (autoLoadScript.exists()) {
                try {
                    val script = manager.getScript(autoLoadScript, true, server)
                    manager.executeScript(autoLoadScript, script)
                    println("Autoload script \"$name\" executed successfully")
                } catch (e: Exception) {
                    println("Error executing autoload script \"$name\": " + e.message)
                    e.printStackTrace()
                }
            }
        }

        // Сервер и все миры полностью загружены, скрипты выполнены —
        // диспатчим события полной загрузки зарегистрированным колбэкам
        LuaEvents.dispatchServerStarted(server)
    }

    override fun onInitialize() {
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundConfiguration()
            .register(RegistryView.TYPE, net.minecraft.network.codec.StreamCodec.unit(RegistryView.INSTANCE))
        val client = FabricLoader.getInstance().environmentType == net.fabricmc.api.EnvType.CLIENT
        com.nekiplay.neoscripts.common.features.lua.RuntimeBlocks.register()

        Runtime.getRuntime().addShutdownHook(Thread(Runnable { saveConfig() }))

        CommandRegistrationCallback.EVENT.register { dispatcher, registryAccess, _ ->
            com.nekiplay.neoscripts.server.features.commands.impl.LuaCommand.register(dispatcher, registryAccess)
        }
        registerInbuilt()

        // Общие скрипты автозапуска сервера и клиента:
        // <папка игры>/neoscripts/autostart/*.lua — выполняются как
        // CommonLuaScript (только общие библиотеки), до заморозки реестров,
        // поэтому могут регистрировать предметы/блоки как обычный Fabric-мод.
        val autostartDir = FabricLoader.getInstance().gameDir.resolve(MOD_ID).resolve("autostart")
        Files.createDirectories(autostartDir)
        Files.createDirectories(CONFIG_DIR.resolve("server-modules"))
        LUA_MANAGER_COMMON = LuaManager(autostartDir.toFile())
        LUA_MANAGER_COMMON?.runAutostartScripts(autostartDir.toFile())

        // Креативная вкладка "Neo Scripts" — создается ПОСЛЕ всех Autoload-скриптов,
        // чтобы иконка и displayItems сразу видели все зарегистрированные предметы.
        if (client) DynamicCreativeTab.register()

        val classes = HashSet<Class<*>>()

        ClassGraph()
            .enableClassInfo()
            .enableMethodInfo()
            .enableAnnotationInfo()
            .ignoreClassVisibility()
            .ignoreMethodVisibility()
            .ignoreFieldVisibility()
            .acceptPackages("com.nekiplay.neoscripts.server")
            .rejectPackages("com.nekiplay.neoscripts.common.mixins")
            .scan()
            .use { result ->

                for (classInfo in result.getClassesWithMethodAnnotation(Callback::class.java.name)) {
                    if (!classInfo.isStandardClass) continue
                    classes.add(classInfo.loadClass())
                }

            }

        EventBus.init(classes)

        ServerLifecycleEvents.SERVER_STARTED.register(ServerStarted { server: MinecraftServer? ->
            SERVER = server
            val worldRoot = server?.getWorldPath(LevelResource.ROOT)

            val neuDir = worldRoot!!.resolve("neoscripts")
            Files.createDirectories(neuDir)

            val scriptsDir2 = neuDir.resolve("scripts")
            Files.createDirectories(scriptsDir2)
            scriptsDir = scriptsDir2.toFile()
            LUA_MANAGER = LuaManager(scriptsDir)

            val libsDir = scriptsDir2.resolve("libs")
            Files.createDirectories(libsDir)


            LUA_MANAGER?.addSearchPath(worldRoot.toString())
            LUA_MANAGER?.addSearchPath(neuDir.toString())
            LUA_MANAGER?.addSearchPath(scriptsDir.toString())

            autoloadPending = true
        })

        ServerTickEvents.START_SERVER_TICK.register(ServerTickEvents.StartTick { server ->
            ServerScriptCommands.tick(server)
            if (autoloadPending && LUA_MANAGER != null) {
                autoloadPending = false
                runAutoloadScripts(server)
            }
        })

        ServerLifecycleEvents.SERVER_STOPPED.register(ServerStopped { server: MinecraftServer? ->
            LUA_MANAGER?.getLoadedScripts()?.forEach { script ->
                LUA_MANAGER?.unloadScript(script.scriptName)
            }
            autoloadPending = true
            ServerScriptCommands.stop()
            SERVER = null
            LUA_MANAGER = null
        })
    }
}