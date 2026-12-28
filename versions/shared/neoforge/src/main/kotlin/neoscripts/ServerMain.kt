package com.nekiplay.neoscripts

import com.nekiplay.neoscripts.server.features.lua.ServerScriptCommands
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.nekiplay.neoscripts.client.events.main.Callback
import com.nekiplay.neoscripts.client.events.main.EventBus
import com.nekiplay.neoscripts.common.features.lua.LuaManager
import com.nekiplay.neoscripts.server.features.modules.ModuleManager.registerInbuilt
import com.nekiplay.neoscripts.common.features.creative.DynamicCreativeTab
import com.nekiplay.neoscripts.common.features.lua.objects.misc.DynamicContent
import com.nekiplay.neoscripts.server.features.modules.misc.LuaEvents
import com.nekiplay.neoscripts.common.util.NeoPlatform
import io.github.classgraph.ClassGraph
import net.minecraft.ChatFormatting
import net.minecraft.resources.Identifier
import net.minecraft.server.MinecraftServer
import net.minecraft.world.level.storage.LevelResource
import net.neoforged.bus.api.SubscribeEvent
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.event.RegisterCommandsEvent
import net.neoforged.neoforge.event.server.ServerStartedEvent
import net.neoforged.neoforge.event.server.ServerStoppedEvent
import net.neoforged.neoforge.event.server.ServerStoppingEvent
import net.neoforged.neoforge.event.tick.ServerTickEvent
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.io.File
import java.nio.file.Files
import java.nio.file.Path


object ServerMain {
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
    val CONFIG_DIR: Path = NeoPlatform.configDir.resolve(MOD_ID)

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

    fun saveConfig() {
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

    fun onInitialize() {
        Runtime.getRuntime().addShutdownHook(Thread(Runnable { saveConfig() }))

        // Регистрация команд происходит через NeoForge bus (см. onRegisterCommands).
        NeoForge.EVENT_BUS.register(this)

        registerInbuilt()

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
    }

    fun registerStartupContent() {
        val client = NeoPlatform.isClient
        com.nekiplay.neoscripts.common.features.lua.RuntimeBlocks.register()
        val autostartDir = NeoPlatform.gameDir.resolve(MOD_ID).resolve("autostart")
        Files.createDirectories(autostartDir)
        Files.createDirectories(CONFIG_DIR.resolve("server-modules"))
        LUA_MANAGER_COMMON = LuaManager(autostartDir.toFile())

        // Динамическая регистрация блоков/предметов разрешена ТОЛЬКО здесь —
        // на старте игры при загрузке autoload-скриптов. В рантайме (/slua) — запрещена.
        DynamicContent.withStartupRegistration {
            LUA_MANAGER_COMMON?.runAutostartScripts(autostartDir.toFile())

            // Креативная вкладка "Neo Scripts" — создается ПОСЛЕ всех Autoload-скриптов,
            // чтобы иконка и displayItems сразу видели все зарегистрированные предметы.
            if (client) DynamicCreativeTab.register()
        }
    }

    @SubscribeEvent
    fun onRegisterCommands(event: RegisterCommandsEvent) {
        com.nekiplay.neoscripts.server.features.commands.impl.LuaCommand.register(event.dispatcher, event.buildContext)
    }

    @SubscribeEvent
    fun onServerStarted(event: ServerStartedEvent) {
        val server = event.server
        SERVER = server
        val worldRoot = server.getWorldPath(LevelResource.ROOT)

        val neuDir = worldRoot.resolve("neoscripts")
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
    }

    @SubscribeEvent
    fun onServerTick(event: ServerTickEvent.Post) {
        ServerScriptCommands.tick(event.server)
        if (autoloadPending && LUA_MANAGER != null) {
            autoloadPending = false
            runAutoloadScripts(event.server)
        }
    }

    @SubscribeEvent
    fun onServerStopping(event: ServerStoppingEvent) {
        LUA_MANAGER?.getLoadedScripts()?.forEach { script ->
            LUA_MANAGER?.unloadScript(script.scriptName)
        }
        autoloadPending = true
        LUA_MANAGER = null
    }

    @SubscribeEvent
    fun onServerStopped(event: ServerStoppedEvent) {
        ServerScriptCommands.stop()
        SERVER = null
    }
}