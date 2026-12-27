package com.nekiplay.neoscripts.client.features.lua

import com.nekiplay.neoscripts.common.features.lua.cancelled

import com.nekiplay.neoscripts.common.features.lua.InventoryEvent
import com.nekiplay.neoscripts.common.features.lua.EntityCallbacks
import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import com.mojang.brigadier.tree.CommandNode
import com.nekiplay.neoscripts.ClientMain
import com.nekiplay.neoscripts.common.features.lua.objects.misc.ArchiveLib
import com.nekiplay.neoscripts.common.features.lua.objects.misc.Blocks
import com.nekiplay.neoscripts.common.features.lua.objects.misc.CatboostLib
import com.nekiplay.neoscripts.common.features.lua.objects.misc.Creator
import com.nekiplay.neoscripts.common.features.lua.objects.misc.DJLLuaTrainer
import com.nekiplay.neoscripts.common.features.lua.objects.misc.EncodingLib
import com.nekiplay.neoscripts.common.features.lua.objects.misc.Entities
import com.nekiplay.neoscripts.common.features.lua.objects.misc.FFILib
import com.nekiplay.neoscripts.client.features.lua.objects.misc.ImGuiLib
import com.nekiplay.neoscripts.common.features.lua.objects.misc.Items
import com.nekiplay.neoscripts.client.features.lua.objects.misc.Textures
import com.nekiplay.neoscripts.common.features.lua.objects.misc.JsonLib
import com.nekiplay.neoscripts.common.features.lua.objects.misc.TCPLib
import com.nekiplay.neoscripts.common.features.lua.objects.misc.ThreadLib
import com.nekiplay.neoscripts.client.features.lua.objects.misc.XaeroMinimap
import com.nekiplay.neoscripts.common.features.lua.objects.misc.http.HttpClientLib
import com.nekiplay.neoscripts.client.features.lua.objects.modules.ModulesObject
import com.nekiplay.neoscripts.client.features.lua.objects.player.GcdObject
import com.nekiplay.neoscripts.client.features.lua.objects.player.PlayerObject
import com.nekiplay.neoscripts.client.features.lua.objects.player.WindowObject
import com.nekiplay.neoscripts.client.features.lua.objects.render.TwoRenderObject
import com.nekiplay.neoscripts.client.features.lua.objects.render.WorldRendererObject
import com.nekiplay.neoscripts.client.features.lua.objects.camera.CameraLib
import com.nekiplay.neoscripts.client.features.lua.objects.misc.Baritone
import com.nekiplay.neoscripts.common.features.lua.objects.misc.UDPLib
import com.nekiplay.neoscripts.client.features.lua.objects.world.BlockScannerObject
import com.nekiplay.neoscripts.client.features.lua.objects.world.WorldObject
import com.nekiplay.neoscripts.client.utils.misc.input.KeyAction
import com.nekiplay.neoscripts.common.features.lua.LuaManager
import com.nekiplay.neoscripts.common.features.lua.MinecraftLuajavaLib
import com.nekiplay.neoscripts.common.features.lua.Script
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaItemStack
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaBlockPos
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaDirection
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaLevelChunk
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaVector3d
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.text.LuaComponentBuilder
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.ClientCommands
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.Holder
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.Entity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.chunk.LevelChunk
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.Vec3
import org.luaj.vm2.Globals
import org.luaj.vm2.LuaClosure
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.OneArgFunction
import org.luaj.vm2.lib.VarArgFunction
import org.luaj.vm2.luajc.LuaJC
import java.util.Collections
import java.util.Stack
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap

class LuaClientScript(
    val name: String,
    val mgr: LuaManager,
    internal val fromServer: Boolean = false
) : Script(name, mgr) {
    internal var sessionLocked = false
    internal var serverAssets: ServerAssets? = null
    private val serverApi = if (fromServer) ServerLuaApi(this) else null

    private companion object {
        val serverModules = setOf("modules", "player", "world", "imgui", "gcd", "gdc", "json", "http", "tcp", "udp")
        val serverGlobals = setOf(
            "_G", "_VERSION", "assert", "error", "ipairs", "next", "pairs", "pcall",
            "rawequal", "rawget", "rawlen", "rawset", "select", "tonumber", "tostring",
            "type", "xpcall", "math", "string", "table", "bit32", "unpack",
            "print", "require", "currentScriptName", "modVersion"
        )
    }

    // Локальный стек загрузки для этого конкретного экземпляра скрипта
    private val loadingStack = Stack<String>()
    private val systemModuleCache = ConcurrentHashMap<String, LuaValue>()
    // Локальный граф зависимостей для этого конкретного экземпляра скрипта
    // Ключ: имя файла, Значение: список имен, которые этот файл запросил через require
    val localDependencyGraph = ConcurrentHashMap<String, MutableSet<String>>()
    val requireCache = ConcurrentHashMap<String, LuaValue>()

    // Events
    private val clientTickCallbacks = ArrayList<LuaValue>()
    private val clientPreTickCallbacks = ArrayList<LuaValue>()
    private val blockUpdateCallbacks = ArrayList<LuaValue>()
    private val renderWorldCallbacks = ArrayList<LuaValue>()
    @Volatile
    private var renderWorldCallbacksArr: Array<LuaValue> = emptyArray()
    val guiButtons = GuiButtons(this, serverApi)
    private val render2DCallbacks = ArrayList<LuaValue>()
    private val keyEventCallbacks = ArrayList<LuaValue>()
    private val charTypedCallbacks = ArrayList<LuaValue>()
    fun hasCharTypedCallbacks(): Boolean = synchronized(callbacksLock) { charTypedCallbacks.isNotEmpty() }
    private val messageEventCallbacks = ArrayList<LuaValue>()
    private val onSendMessageEventCallbacks = ArrayList<LuaValue>()
    private val onSendCommandEventCallbacks = ArrayList<LuaValue>()
    private val useBlockCallbacks = ArrayList<LuaValue>()
    private val attackBlockCallbacks = ArrayList<LuaValue>()
    private val useEntityCallbacks = ArrayList<LuaValue>()
    internal val entityCallbacks = EntityCallbacks(this, serverSide = false)
    private val attackEntityCallbacks = ArrayList<LuaValue>()
    private val imguiRenderCallbacks = ArrayList<LuaValue>()
    private val imguiInitCallbacks = ArrayList<LuaValue>()
    private val inventoryItemChangeCallbacks = ArrayList<LuaValue>()
    private val particleCallbacks = ArrayList<LuaValue>()
    private val soundCallbacks = ArrayList<LuaValue>()
    internal val tools = com.nekiplay.neoscripts.common.features.lua.ScriptTools {
        ClientMain.LOGGER?.error("Lua callback failed in $scriptName", it)
    }
    private val signCallbacks = ArrayList<LuaValue>()
    private val menuCallbacks = InventoryEvent.entries.associateWith { ArrayList<LuaValue>() }
    private val slotClicksCallbacks get() = menuCallbacks.getValue(InventoryEvent.CLICK)
    private val titleCallbacks = ArrayList<LuaValue>()
    private val actionBarCallbacks = ArrayList<LuaValue>()
    private val chunkLoadCallbacks = ArrayList<LuaValue>()
    private val chunkUnLoadCallbacks = ArrayList<LuaValue>()
    private val levelChangeCallbacks = ArrayList<LuaValue>()

    // Packet events
    private val serverSideRotationCallbacks = ArrayList<LuaValue>()
    private val serverSideTeleportCallbacks = ArrayList<LuaValue>()
    private val serverSideSetTimeCallbacks = ArrayList<LuaValue>()

    private val clientSidePlayerSetPositionCallbacks = ArrayList<LuaValue>()

    // Custom packets (server -> client) dispatched by client LuaEvents via NeoLuaPacketPayload
    private val customPacketCallbacks = ConcurrentHashMap<String, MutableList<LuaValue>>()

    // Command events
    val commandCallbacks = ConcurrentHashMap<String, LuaValue>()
    val commandSuggestionsCallbacks = ConcurrentHashMap<String, LuaValue>()
    val commandDispatchers = ConcurrentHashMap<String, CommandDispatcher<FabricClientCommandSource>>()

    // Script events
    private val scriptUnloadCallbacks = ArrayList<LuaValue>()

    // Скрипт запущен через команду /lua
    private val luaInvokeCallbacks = ArrayList<LuaValue>()

    // Synchronize only when needed
    private val callbacksLock = Any()

    // Script-specific libraries
    private var tcpLib: TCPLib? = null
    private var udpLib: UDPLib? = null
    private var threadLib: ThreadLib? = null
    var imguiLib: ImGuiLib? = null
    var texturesLib: Textures? = null
    private var djlLibrary: DJLLuaTrainer? = null
    private var ffi: FFILib? = null
    private var http: HttpClientLib? = null

    // Dependency tracking for nested requires
    private val dependencies = ConcurrentHashMap<String, MutableList<String>>()

    init {
        if (!fromServer) {
            scriptGlobals.load(MinecraftLuajavaLib())
            scriptGlobals.loader = Globals.Loader { proto, name, env ->
                try {
                    LuaJC.instance.load(proto, name, env)
                } catch (t: Throwable) {
                    LuaClosure(proto, env)
                }
            }
        }
        if (serverApi != null) {
            for (key in scriptGlobals.keys()) {
                if (key.tojstring() !in serverGlobals) scriptGlobals.set(key, LuaValue.NIL)
            }
        }
        registerCustomFunctions()
    }

    fun runSource(source: String, chunkName: String): Varargs {
        val chunk = if (fromServer) {
            scriptGlobals.load(java.io.StringReader(source), chunkName)
        } else {
            scriptGlobals.load(source, chunkName)
        }
        return chunk.invoke()
    }

    private fun registerCustomFunctions() {
        // Install all event aliases from the same registry used by local scripts.
        registerEventRegistrationFunctions()
        registerEventUnregistrationFunctions()
        if (serverApi != null) {
            for (key in scriptGlobals.keys()) {
                if (key.tojstring() !in serverGlobals) {
                    scriptGlobals.set(key, serverApi.eventBinding(scriptGlobals.get(key)))
                }
            }
        } else {
            registerCommandFunctions()
        }
        registerRequireFunction()
        registerOtherCustomFunctions()
    }

    private fun registerEventRegistrationFunctions() {
        entityCallbacks.install()
        fun registerBindings(name: String, callbacks: ArrayList<LuaValue>) {
            fun binding(add: Boolean) = object : OneArgFunction() {
                override fun call(callback: LuaValue): LuaValue {
                    if (!callback.isfunction()) return FALSE
                    return valueOf(synchronized(callbacksLock) {
                        if (add) callbacks.add(callback) else callbacks.remove(callback)
                    })
                }
            }
            scriptGlobals.set("on$name", binding(true))
            for (suffix in listOf("", "Callback")) {
                scriptGlobals.set("register$name$suffix", binding(true))
                scriptGlobals.set("unregister$name$suffix", binding(false))
            }
        }
        for ((event, callbacks) in menuCallbacks) registerBindings(event.apiName, callbacks)
        tools.install(scriptGlobals, listOf("PlayerChat", "PlayerCommand", "SystemMessage", "EntityDamage", "PlayerDamage"))
        registerBindings("SignUpdate", signCallbacks)
        registerBindings("SignSubmit", signCallbacks)
        scriptGlobals.set("registerUnloadCallback", object : OneArgFunction() {
            override fun call(callback: LuaValue): LuaValue {
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(scriptUnloadCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerLuaInvokeCallback", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(luaInvokeCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerSoundPlay", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(soundCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerSpawnParticle", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(particleCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerInventoryItemChange", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(inventoryItemChangeCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerUseBlock", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(useBlockCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerAttackBlock", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(attackBlockCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerAttackEntity", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(attackEntityCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerUseEntity", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(useEntityCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerClientTick", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(clientPreTickCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerClientTickPost", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(clientTickCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerClientTickPre", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(clientPreTickCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerBlockUpdate", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(blockUpdateCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerWorldRenderer", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    renderWorldCallbacks.add(callback)
                    renderWorldCallbacksArr = renderWorldCallbacks.toTypedArray()
                    return TRUE
                }
            }
        })

        guiButtons.install(scriptGlobals)
        scriptGlobals.set("register2DRenderer", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(render2DCallbacks.add(callback))
                }
            }
        })

        fun charHandler(register: Boolean) = object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg1()
                if (!callback.isfunction()) return FALSE
                return valueOf(synchronized(callbacksLock) {
                    if (register) charTypedCallbacks.add(callback) else charTypedCallbacks.remove(callback)
                })
            }
        }
        scriptGlobals.set("registerCharTypedEvent", charHandler(true))
        scriptGlobals.set("unregisterCharTypedEvent", charHandler(false))

        scriptGlobals.set("registerKeyEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(keyEventCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerMessageEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(messageEventCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerSendMessageEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(onSendMessageEventCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerSendCommandEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(onSendCommandEventCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerImGuiInitEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(imguiInitCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerImGuiRenderEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(imguiRenderCallbacks.add(callback))
                }
            }
        })


        // Packet events
        scriptGlobals.set("registerServerSideRotationEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(serverSideRotationCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerServerSideTeleportEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(serverSideTeleportCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerServerSetTimeEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(serverSideSetTimeCallbacks.add(callback))
                }
            }
        })
        scriptGlobals.set("registerPlayerSendMovementEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(clientSidePlayerSetPositionCallbacks.add(callback))
                }
            }
        })
        scriptGlobals.set("registerTitleEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(titleCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerActionBarEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(actionBarCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerChunkLoadEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(chunkLoadCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerChunkUnLoadEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(chunkLoadCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerLevelChangeEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(levelChangeCallbacks.add(callback))
                }
            }
        })

        // Custom packets (server -> client): registerPacket("channel", callback) - dedup
        val packetReg = object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                if (args.narg() < 2) return FALSE
                val channel = args.arg(1).checkjstring()
                val cb = args.arg(2)
                if (!cb.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    val list = customPacketCallbacks.getOrPut(channel) { mutableListOf() }
                    if (list.any { it === cb }) return TRUE
                    list.add(cb)
                }
                return TRUE
            }
        }
        scriptGlobals.set("registerPacket", packetReg)
        scriptGlobals.set("registerCustomPacket", packetReg)
        scriptGlobals.set("onPacket", packetReg)
        scriptGlobals.set("registerClientPacket", packetReg)
        scriptGlobals.set("registerServerPacket", packetReg)
    }

    private fun registerEventUnregistrationFunctions() {
        scriptGlobals.set("unregisterUnloadCallback", object : OneArgFunction() {
            override fun call(callback: LuaValue): LuaValue {
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(scriptUnloadCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterLuaInvokeCallback", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(luaInvokeCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterActionBarEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(actionBarCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterTitleEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(titleCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterPlayerSendMovementEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(clientSidePlayerSetPositionCallbacks.remove(callback))
                }
            }
        })


        scriptGlobals.set("unregisterSoundPlay", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(soundCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterSpawnParticle", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                synchronized(callbacksLock) {
                    return valueOf(particleCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterInventoryItemChange", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                synchronized(callbacksLock) {
                    return valueOf(inventoryItemChangeCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterUseBlock", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                synchronized(callbacksLock) {
                    return valueOf(useBlockCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterAttackBlock", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                synchronized(callbacksLock) {
                    return valueOf(attackBlockCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterAttackEntity", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(attackEntityCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterUseEntity", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(useEntityCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterClientTick", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                synchronized(callbacksLock) {
                    return valueOf(clientPreTickCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterClientTickPost", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                synchronized(callbacksLock) {
                    return valueOf(clientTickCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterClientTickPre", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                synchronized(callbacksLock) {
                    return valueOf(clientPreTickCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterBlockUpdate", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                synchronized(callbacksLock) {
                    return valueOf(blockUpdateCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterWorldRenderer", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                synchronized(callbacksLock) {
                    val removed = renderWorldCallbacks.remove(callback)
                    renderWorldCallbacksArr = renderWorldCallbacks.toTypedArray()
                    return valueOf(removed)
                }
            }
        })

        scriptGlobals.set("unregister2DRenderer", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                synchronized(callbacksLock) {
                    return valueOf(render2DCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterKeyEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                synchronized(callbacksLock) {
                    return valueOf(keyEventCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterMessageEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                synchronized(callbacksLock) {
                    return valueOf(messageEventCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterSendMessageEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                synchronized(callbacksLock) {
                    return valueOf(onSendMessageEventCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterSendCommandEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                synchronized(callbacksLock) {
                    return valueOf(onSendCommandEventCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterImGuiRenderEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                synchronized(callbacksLock) {
                    return valueOf(imguiRenderCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterImGuiInitEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                synchronized(callbacksLock) {
                    return valueOf(imguiInitCallbacks.remove(callback))
                }
            }
        })

        // Packet events
        scriptGlobals.set("unregisterServerSideRotationEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                synchronized(callbacksLock) {
                    return valueOf(serverSideRotationCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterServerSideTeleportEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                synchronized(callbacksLock) {
                    return valueOf(serverSideTeleportCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterServerSetTimeEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(serverSideSetTimeCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterChunkLoadEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(chunkLoadCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterChunkUnLoadEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(chunkLoadCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterLevelChangeEvent", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(levelChangeCallbacks.remove(callback))
                }
            }
        })

        val packetUnreg = object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                if (args.narg() < 2) return FALSE
                val channel = args.arg(1).checkjstring()
                val cb = args.arg(2)
                if (!cb.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    val list = customPacketCallbacks[channel] ?: return FALSE
                    return valueOf(list.remove(cb))
                }
            }
        }
        scriptGlobals.set("unregisterPacket", packetUnreg)
        scriptGlobals.set("unregisterCustomPacket", packetUnreg)
        scriptGlobals.set("unregisterClientPacket", packetUnreg)
        scriptGlobals.set("unregisterServerPacket", packetUnreg)
    }

    private fun normalizeRequireKey(raw: String): String {
        var n = raw.replace('\\', '/').lowercase()
        if (n.endsWith(".lua")) n = n.removeSuffix(".lua")
        else if (n.endsWith(".luac")) n = n.removeSuffix(".luac")
        n = n.replace('.', '/')
        n = n.replace("//", "/").trim('/')
        return n
    }

    private fun registerRequireFunction() {
        scriptGlobals.set("require", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val moduleName = args.arg(1).checkjstring()
                val cache = args.arg(2).optboolean(false)

                // 1. Определяем "родителя" (кто вызвал require)
                val caller = if (loadingStack.isEmpty()) scriptName else loadingStack.peek()

                // 2. Записываем связь в локальное дерево этого объекта LuaScript
                localDependencyGraph.getOrPut(caller) {
                    Collections.synchronizedSet(LinkedHashSet<String>())
                }.add(moduleName)

                val cacheKey = normalizeRequireKey(moduleName)
                if (cache && requireCache.containsKey(cacheKey)) {
                    return requireCache.getOrDefault(cacheKey, NIL)
                }

                val value = requireModule(moduleName)
                if (cache) {
                    requireCache[cacheKey] = value
                    requireCache[moduleName] = value
                }
                return value
            }
        })
    }

    private fun registerOtherCustomFunctions() {
        scriptGlobals.set("currentScriptName", LuaValue.valueOf(scriptName))

        // Текущая версия мода из метаданных Fabric
        scriptGlobals.set("modVersion", LuaValue.valueOf(
            FabricLoader.getInstance().getModContainer("neoscripts")
                .map { it.metadata.version.friendlyString }
                .orElse("unknown")
        ))

        // Register print function
        scriptGlobals.set("print", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val message = StringBuilder()

                // Обрабатываем все переданные аргументы
                for (i in 1..args.narg()) {
                    if (i > 1) message.append(" ")
                    message.append(args.arg(i).tojstring())
                }
                val messageStr = message.toString()
                ClientMain.LOGGER?.info(ClientMain.LOG_PREFIX + messageStr)
                return NIL
            }
        })
    }

    /**
     * Вызывается, когда скрипт запущен через команду /lua (load или toggle).
     * info: { command = "load"|"toggle", was_loaded = boolean, executor = string }
     */
    fun onLuaInvoke(info: LuaValue) {
        val callbacks = synchronized(callbacksLock) {
            luaInvokeCallbacks.toTypedArray()
        }

        for (callback in callbacks) {
            try {
                callback.call(info)
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in lua invoke callback in ${scriptName}", e)
            }
        }
    }

    fun addCommandCallback(commandName: String, callback: LuaValue, suggestionsCallback: LuaValue? = null): Boolean {        if (!callback.isfunction()) return false
        if (commandName.isBlank()) return false
        if (suggestionsCallback != null && !suggestionsCallback.isfunction()) return false

        synchronized(callbacksLock) {
            // Проверяем, не зарегистрирована ли уже команда с таким именем
            if (commandCallbacks.containsKey(commandName)) {
                return false
            }
            commandCallbacks[commandName] = callback
            if (suggestionsCallback != null) {
                commandSuggestionsCallbacks[commandName] = suggestionsCallback
            }
            registerMinecraftCommand(commandName)

            return true
        }
    }

    private fun registerCommandFunctions() {
        scriptGlobals.set("registerCommand", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val commandName = args.arg(1).checkjstring()
                val callback = args.arg(2)
                val suggestionsCallback = if (args.narg() >= 3) args.arg(3) else null
                return valueOf(addCommandCallback(commandName, callback, suggestionsCallback))
            }
        })

        scriptGlobals.set("unregisterCommand", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val commandName = args.arg(1).checkjstring()
                return valueOf(removeCommandCallback(commandName))
            }
        })
    }

    private fun registerMinecraftCommand(commandName: String) {
        try {
            // 1. Регистрируем коллбэк для будущих обновлений диспетчера (например, при смене сервера)
            ClientCommandRegistrationCallback.EVENT.register { dispatcher, registryAccess ->
                commandDispatchers[commandName] = dispatcher
                actualRegister(dispatcher, commandName)
            }

            // 2. Попытка немедленной регистрации, если диспетчер уже доступен
            val client = ClientMain.mc
            val networkHandler = client.connection
            if (networkHandler != null) {
                // #if MC_26_4
                //| val currentDispatcher = net.fabricmc.fabric.api.client.command.v2.ClientCommands.getActiveDispatcher() ?: return
                // #else
                val currentDispatcher = networkHandler.commands
                // #endif

                client.execute {
                    @Suppress("UNCHECKED_CAST")
                    // #if MC_26_4
                    //| val fabricDispatcher = currentDispatcher
                    // #else
                    val fabricDispatcher = currentDispatcher as CommandDispatcher<FabricClientCommandSource>
                    // #endif

                    commandDispatchers[commandName] = fabricDispatcher
                    actualRegister(fabricDispatcher, commandName)
                    ClientMain.LOGGER?.info("${ClientMain.LOG_PREFIX}Registered Minecraft command: /$commandName")
                }
            }
        } catch (e: Exception) {
            ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Failed to register Minecraft command: /$commandName", e)
        }
    }

    private fun actualRegister(dispatcher: CommandDispatcher<FabricClientCommandSource>, commandName: String) {
        // Удаляем старую команду, если она была
        val root = dispatcher.root
        if (root.getChild(commandName) != null) {
            try {
                val childrenField = root.javaClass.getDeclaredField("children")
                childrenField.isAccessible = true
                @Suppress("UNCHECKED_CAST")
                (childrenField.get(root) as MutableMap<String, *>).remove(commandName)

                val literalsField = root.javaClass.getDeclaredField("literals")
                literalsField.isAccessible = true
                @Suppress("UNCHECKED_CAST")
                (literalsField.get(root) as MutableMap<String, *>).remove(commandName)
            } catch (e: Exception) {
                // Ignore
            }
        }

        val commandBuilder = ClientCommands.literal(commandName)
            .executes { context ->
                executeLuaCommand(commandName, emptyArray(), context.source)
                1
            }

        // Проверяем, есть ли callback для автодополнения
        val suggestionsCallback = commandSuggestionsCallbacks[commandName]

        if (suggestionsCallback != null) {
            // С автодополнением: один greedy-узел ловит подсказки на ЛЮБОЙ позиции аргумента,
            // а смещение (createOffset) заставляет фильтр Бриджира сравнивать только текущее слово,
            // а не весь ввод (иначе X не начинается с «render » и отбрасывается)
            commandBuilder.then(
                ClientCommands.argument("args", StringArgumentType.greedyString())
                    .suggests { context, builder ->
                        getSuggestionsFromLua(commandName, context, builder, suggestionsCallback)
                    }
                    .executes { context ->
                        val args = StringArgumentType.getString(context, "args").split(" ").toTypedArray()
                        executeLuaCommand(commandName, args, context.source)
                        1
                    }
            )
        } else {
            // Без автодополнения
            commandBuilder.then(
                ClientCommands.argument("args", StringArgumentType.greedyString())
                    .executes { context ->
                        val args = StringArgumentType.getString(context, "args").split(" ").toTypedArray()
                        executeLuaCommand(commandName, args, context.source)
                        1
                    }
            )
        }

        dispatcher.register(commandBuilder)

        if (dispatcher.root.getChild(commandName) == null) {
            ClientMain.LOGGER?.error("Failed to inject node into dispatcher root!")
        } else {
            ClientMain.LOGGER?.info("Successfully injected command: $commandName with suggestions: ${suggestionsCallback != null}")
        }
    }

    private fun getSuggestionsFromLua(
        commandName: String,
        context: CommandContext<FabricClientCommandSource>,
        builder: SuggestionsBuilder,
        suggestionsCallback: LuaValue
    ): CompletableFuture<Suggestions> {
        return try {
            val fullInput = builder.input

            val baseStart = builder.start
            val rem = builder.remaining

            val sliceStart = if (rem.isBlank()) 0
            else {
                val lastSpace = rem.lastIndexOf(' ')
                if (lastSpace == -1) 0 else lastSpace + 1
            }
            val offset = baseStart + sliceStart

			val prior = if (rem.isBlank()) "" else rem.substring(0, sliceStart)
            val completedArgs = prior.split(' ').filter { it.isNotBlank() }
            val argIndex = completedArgs.size + 1
            val currentArg = if (rem.isBlank() || rem.endsWith(" ")) "" else rem.substring(sliceStart)
            val sugBuilder = builder.createOffset(offset)

            // Создаем таблицу с информацией для Lua
            val infoTable = LuaValue.tableOf()
            infoTable.set("input", LuaValue.valueOf(currentArg))
            infoTable.set("fullInput", LuaValue.valueOf(fullInput))
            infoTable.set("argIndex", LuaValue.valueOf(argIndex))
            infoTable.set("currentArg", LuaValue.valueOf(currentArg))
            infoTable.set("args", LuaValue.listOf(completedArgs.map { LuaValue.valueOf(it) }.toTypedArray()))

            // Вызываем Lua callback
            val result = suggestionsCallback.call(infoTable)

            // Обрабатываем результат
            if (result.istable()) {
                val suggestions = result.checktable()
                var i = 1
                while (true) {
                    val suggestion = suggestions.get(i)
                    if (suggestion.isnil()) break

                    // Поддержка как строк, так и таблиц с tooltip
                    if (suggestion.isstring()) {
                        sugBuilder.suggest(suggestion.tojstring())
                    } else if (suggestion.istable()) {
                        val suggestionTable = suggestion.checktable()
                        val text = suggestionTable.get("text").tojstring()
                        val tooltip = suggestionTable.get("tooltip")

                        if (!tooltip.isnil()) {
                            sugBuilder.suggest(text, Component.literal(tooltip.tojstring()))
                        } else {
                            sugBuilder.suggest(text)
                        }
                    }
                    i++
                }
            } else if (result.isstring()) {
                // Если вернули строку, добавляем как единственное предложение
                sugBuilder.suggest(result.tojstring())
            }

            CompletableFuture.completedFuture(sugBuilder.build())
        } catch (e: Exception) {
            ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error getting suggestions for command /$commandName", e)
            CompletableFuture.completedFuture(builder.build())
        }
    }

    private fun unregisterCommandInternal(dispatcher: CommandDispatcher<FabricClientCommandSource>, commandName: String) {
        try {
            val root = dispatcher.root // В Kotlin это вызывает getRoot()

            // В Brigadier у узла (CommandNode) есть три карты, в которых хранятся команды.
            // Названия полей в самой библиотеке Brigadier (она не обфусцирована так, как MC):
            // "children", "literals", "arguments"
            val nodeClass = root.javaClass.superclass // CommandNode — родитель для RootCommandNode

            val fieldsToClear = arrayOf("children", "literals", "arguments")

            for (fieldName in fieldsToClear) {
                try {
                    // Ищем поле в классе CommandNode
                    val field = CommandNode::class.java.getDeclaredField(fieldName)
                    field.isAccessible = true

                    @Suppress("UNCHECKED_CAST")
                    val map = field.get(root) as MutableMap<String, *>
                    map.remove(commandName)
                } catch (e: NoSuchFieldException) {
                    // Если вдруг библиотека Brigadier в вашей среде имеет другие названия полей
                    ClientMain.LOGGER?.warn("Field $fieldName not found in CommandNode")
                }
            }

            // Удаляем из наших внутренних списков
            commandDispatchers.remove(commandName)
            commandCallbacks.remove(commandName)

            ClientMain.LOGGER?.info("${ClientMain.LOG_PREFIX}Successfully unregistered Lua command: /$commandName")
        } catch (e: Exception) {
            ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Failed to unregister command /$commandName", e)
        }
    }

    private fun executeLuaCommand(commandName: String, args: Array<String>, source: FabricClientCommandSource?) {
        val callback = commandCallbacks[commandName]
        if (callback != null && callback.isfunction()) {
            try {
                // Преобразуем аргументы в Lua таблицу
                val argsTable = LuaValue.listOf(args.map { LuaValue.valueOf(it) }.toTypedArray())
                callback.call(LuaValue.valueOf(commandName), argsTable, LuaValue.valueOf(source?.player?.name?.string ?: ""))
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error executing Lua command: /$commandName", e)
                source?.sendError(Component.literal("Error executing command: ${e.message}"))
            }
        }
    }

    fun removeCommandCallback(commandName: String): Boolean {
        synchronized(callbacksLock) {
            val dispatcher = commandDispatchers[commandName]
            if (dispatcher != null) {
                unregisterCommandInternal(dispatcher, commandName)
            }
            commandSuggestionsCallbacks.remove(commandName)
            return commandCallbacks.remove(commandName) != null
        }
    }

    val hasLuaInvokeCallbacks: Boolean get() = synchronized(callbacksLock) { luaInvokeCallbacks.isNotEmpty() }

    // Event handlers
    internal fun signUpdate(player: net.minecraft.client.player.LocalPlayer, id: Int, tag: LuaValue, lines: Array<String>) {
        val callbacks = synchronized(callbacksLock) { signCallbacks.toList() }
        for (callback in callbacks) {
            val data = LuaValue.tableOf()
            data.set("player", LuaEntity(player))
            data.set("world", WorldObject())
            data.set("id", LuaValue.valueOf(id))
            data.set("tag", tag)
            data.set("lines", LuaValue.listOf(lines.map { LuaValue.valueOf(it) }.toTypedArray()))
            try {
                callback.call(data)
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("Error in sign update callback in $scriptName", e)
            }
        }
    }

    internal fun menuEvent(event: InventoryEvent, menu: ClientMenu, fill: (LuaValue) -> Unit): Boolean {
        val callbacks = synchronized(callbacksLock) { menuCallbacks.getValue(event).toList() }
        var allow = true
        for (callback in callbacks) {
            if (!menu.isActive()) return false
            val data = LuaValue.tableOf()
            data.set("player", LuaEntity(menu.viewer))
            data.set("world", WorldObject())
            data.set("containerId", LuaValue.valueOf(menu.nativeMenu.containerId))
            data.set("container", menu.handle)
            fill(data)
            try {
                if (callback.call(data).cancelled()) allow = false
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("Error in ${event.apiName} callback in $scriptName", e)
            }
        }
        return allow
    }

    fun onSlotClick(slot: Int, button: Int, clickType: Int) {
        val callbacks = synchronized(callbacksLock) {
            slotClicksCallbacks.toTypedArray()
        }

        for (callback in callbacks) {
            try {
                val t = LuaValue.tableOf()
                t.set("slot", LuaValue.valueOf(slot))
                t.set("button", LuaValue.valueOf(button))
                t.set("clickType", LuaValue.valueOf(clickType))

                callback.call(t)
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in slot click callback in ${scriptName}", e)
            }
        }
    }

    fun onInventoryItemAChange(slot: Int, stack: ItemStack): Boolean {
        var allow = true
        val callbacks = synchronized(callbacksLock) {
            inventoryItemChangeCallbacks.toTypedArray()
        }

        for (callback in callbacks) {
            try {
                val res = callback.call(LuaValue.valueOf(slot),
                    LuaItemStack(stack)
                )
                if (res.cancelled()) {
                    allow = false
                }
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in inventory add item callback in ${scriptName}", e)
            }
        }
        return allow
    }

    fun onActionBar(text: String): Boolean {
        var allow = true
        val callbacks = synchronized(callbacksLock) {
            actionBarCallbacks.toTypedArray()
        }

        for (callback in callbacks) {
            try {
                val res = callback.call(LuaValue.valueOf(text))
                if (res.cancelled()) {
                    allow = false
                }
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in action bar callback in ${scriptName}", e)
            }
        }
        return allow
    }

    fun onTitle(text: String, isSubTitle: Boolean): Boolean {
        var allow = true
        val callbacks = synchronized(callbacksLock) {
            titleCallbacks.toTypedArray()
        }

        for (callback in callbacks) {
            try {
                val res = callback.call(LuaValue.valueOf(text), LuaValue.valueOf(isSubTitle))
                if (res.cancelled()) {
                    allow = false
                }
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in title callback in ${scriptName}", e)
            }
        }
        return allow
    }

    fun onPlayerSendMovement(hasPosition: Boolean, x: Double, y: Double, z: Double, hasRotation: Boolean, yaw: Float, pitch: Float, isOnGround: Boolean): Boolean {
        val callbacks = synchronized(callbacksLock) {
            clientSidePlayerSetPositionCallbacks.toTypedArray()
        }
        var allow = true
        for (callback in callbacks) {
            try {
                val t = LuaValue.tableOf()
                t.set("has_position", LuaValue.valueOf(hasPosition))
                t.set("x", LuaValue.valueOf(x))
                t.set("y", LuaValue.valueOf(y))
                t.set("z", LuaValue.valueOf(z))
                t.set("has_rotation", LuaValue.valueOf(hasRotation))
                t.set("yaw", LuaValue.valueOf(yaw.toDouble()))
                t.set("pitch", LuaValue.valueOf(pitch.toDouble()))
                t.set("on_ground", LuaValue.valueOf(isOnGround))

                val res = callback.call(t)
                if (res.cancelled()) {
                    allow = false
                }
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in on send player movement callback in ${scriptName}", e)
            }
        }
        return allow
    }

    fun onSoundPlay(sound: Holder<SoundEvent>, x: Double, y: Double, z: Double, pitch: Double, volume: Double): Boolean {
        var allow = true
        val callbacks = synchronized(callbacksLock) {
            soundCallbacks.toTypedArray()
        }

        val t = LuaValue.tableOf()
        t.set("name", LuaValue.valueOf(sound.value().location.toString()))
        t.set("position",
            LuaVector3d(
                Vec3(
                    x,
                    y,
                    z
                )
            )
        )
        t.set("pitch", LuaValue.valueOf(pitch))
        t.set("volume", LuaValue.valueOf(volume))


        for (callback in callbacks) {
            try {
                val res = callback.call(t)
                if (res.cancelled()) {
                    allow = false
                }
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in sound play callback in ${scriptName}", e)
            }
        }
        return allow
    }


    fun onAttackBlock(pos: BlockPos, direction: Direction, hand: InteractionHand): Boolean {
        var allow = true
        val callbacks = synchronized(callbacksLock) {
            attackBlockCallbacks.toTypedArray()
        }

        val t = LuaValue.tableOf()
        t.set("blockpos",
            LuaBlockPos(pos)
        )
        t.set("direction",
            LuaDirection(direction)
        )
        t.set("hand", LuaValue.valueOf(hand.name))

        for (callback in callbacks) {
            try {
                val res = callback.call(t)
                if (res.cancelled()) {
                    allow = false
                }
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in attack block callback in ${scriptName}", e)
            }
        }
        return allow
    }

    fun onUseBlock(pos: BlockPos, hand: InteractionHand): Boolean {
        var allow = true
        val callbacks = synchronized(callbacksLock) {
            useBlockCallbacks.toTypedArray()
        }

        val t = LuaValue.tableOf()
        t.set("blockpos",
            LuaBlockPos(pos)
        )
        t.set("hand", LuaValue.valueOf(hand.name))
        for (callback in callbacks) {
            try {
                val res = callback.call(t)
                if (res.cancelled()) {
                    allow = false
                }
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in use block callback in ${scriptName}", e)
            }
        }
        return allow
    }

    fun onAttackEntity(hand: InteractionHand, target: Entity, hit: EntityHitResult?): Boolean {
        var allow = true
        val callbacks = synchronized(callbacksLock) {
            attackEntityCallbacks.toTypedArray()
        }

        val t = LuaValue.tableOf()
        t.set("entity", LuaEntity(target))
        t.set("hand", LuaValue.valueOf(hand.name))
        if (hit != null) t.set("hit_pos", LuaVector3d(hit.location))

        for (callback in callbacks) {
            try {
                val res = callback.call(t)
                if (res.cancelled()) {
                    allow = false
                }
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in attack entity callback in ${scriptName}", e)
            }
        }
        return allow
    }

    fun onUseEntity(hand: InteractionHand, target: Entity, hit: EntityHitResult?): Boolean {
        var allow = true
        val callbacks = synchronized(callbacksLock) {
            useEntityCallbacks.toTypedArray()
        }

        val t = LuaValue.tableOf()
        t.set("entity", LuaEntity(target))
        t.set("hand", LuaValue.valueOf(hand.name))
        if (hit != null) t.set("hit_pos", LuaVector3d(hit.location))

        for (callback in callbacks) {
            try {
                val res = callback.call(t)
                if (res.cancelled()) {
                    allow = false
                }
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in use entity callback in ${scriptName}", e)
            }
        }
        return allow
    }

    fun onClientTick() {
        tools.advance()
        val callbacks = synchronized(callbacksLock) {
            clientTickCallbacks.toTypedArray()
        }

        for (callback in callbacks) {
            try {
                callback.call()
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in client tick callback in ${scriptName}", e)
            }
        }
    }

    fun onClientTickPre() {
        val callbacks = synchronized(callbacksLock) {
            clientPreTickCallbacks.toTypedArray()
        }

        for (callback in callbacks) {
            try {
                callback.call()
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in client pre tick callback in ${scriptName}", e)
            }
        }
    }

    fun onRenderTick(context: WorldRendererObject) {
        val callbacks = renderWorldCallbacksArr
        if (callbacks.isEmpty()) return
        val renderContext = if (fromServer) context.forRequest(serverAssets ?: return) else context

        for (callback in callbacks) {
            try {
                callback.call(renderContext)
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in world render callback in ${scriptName}: ${e.message}")
            }
        }
    }

    fun hasWorldRenderCallbacks(): Boolean = renderWorldCallbacksArr.isNotEmpty()

    fun on2DRenderTick(context: GuiGraphicsExtractor) {
        val callbacks = synchronized(callbacksLock) {
            render2DCallbacks.toTypedArray()
        }

        val renderContext = TwoRenderObject(context, this)
        for (callback in callbacks) {
            try {
                callback.call(renderContext)
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in 2D render callback in ${scriptName}: ${e.message}")
            }
        }
    }

    fun onCharTyped(text: String): Boolean {
        val callbacks = synchronized(callbacksLock) { charTypedCallbacks.toTypedArray() }
        var allow = true
        for (callback in callbacks) {
            try {
                val result = callback.call(LuaValue.valueOf(text))
                if ((result.isboolean() || result.istable()) && result.cancelled()) allow = false
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("Error in character callback in $scriptName: ${e.message}")
            }
        }
        return allow
    }

    fun onKeyEvent(key: Int, type: KeyAction): Boolean {
        val callbacks = synchronized(callbacksLock) {
            keyEventCallbacks.toTypedArray()
        }
        var allow = true
        for (callback in callbacks) {
            try {
                val res = callback.call(LuaValue.valueOf(key), LuaValue.valueOf(type.name))
                if (res.isboolean() || res.istable()) {
                    if (res.cancelled()) {
                        allow = false
                    }
                }
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in key callback in ${scriptName}: ${e.message}")
            }
        }
        return allow
    }

    fun onChatMessageEvent(text: String, overlay: Boolean, json: String): Boolean {
        val callbacks = synchronized(callbacksLock) {
            messageEventCallbacks.toTypedArray()
        }
        var allow = true
        for (callback in callbacks) {
            try {
                val res = callback.call(LuaValue.valueOf(text), LuaValue.valueOf(overlay), LuaValue.valueOf(json))
                if (res.isboolean() || res.istable()) {
                    if (res.cancelled()) {
                        allow = false
                    }
                }
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in message callback in ${scriptName}: ${e.message}")
            }
        }
        return allow
    }

    fun onSendChatMessageEvent(text: String): Boolean {
        val callbacks = synchronized(callbacksLock) {
            onSendMessageEventCallbacks.toTypedArray()
        }
        var allow = true
        for (callback in callbacks) {
            try {
                val res = callback.call(LuaValue.valueOf(text))
                if (res.isboolean() || res.istable()) {
                    if (res.cancelled()) {
                        allow = false
                    }
                }
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in send message callback in ${scriptName}: ${e.message}")
            }
        }
        return allow
    }

    fun onSendChatCommandEvent(text: String): Boolean {
        val callbacks = synchronized(callbacksLock) {
            onSendCommandEventCallbacks.toTypedArray()
        }
        var allow = true
        for (callback in callbacks) {
            try {
                val res = callback.call(LuaValue.valueOf(text))
                if (res.isboolean() || res.istable()) {
                    if (res.cancelled()) {
                        allow = false
                    }
                }
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in send command callback in ${scriptName}: ${e.message}")
            }
        }
        return allow
    }

    fun onBlockUpdateEvent(table: LuaValue): Boolean {
        val callbacks = synchronized(callbacksLock) {
            blockUpdateCallbacks.toTypedArray()
        }
        var allow = true
        for (callback in callbacks) {
            try {
                val res = callback.call(table)
                if (res.isboolean() || res.istable()) {
                    if (res.cancelled()) {
                        allow = false
                    }
                }
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in block update callback in ${scriptName}: ${e.message}")
            }
        }
        return allow
    }

    fun onImGuiRenderEvent(): Boolean {
        val callbacks = synchronized(callbacksLock) {
            imguiRenderCallbacks.toTypedArray()
        }

        val guard = imguiLib?.guard ?: return false
        for (callback in callbacks) {
            try {
                guard.callback(init = false) { callback.call() }
            } catch (e: Exception) {
                synchronized(callbacksLock) { imguiRenderCallbacks.remove(callback) }
                val message = "$scriptName: disabled ImGui callback: ${e.message}"
                ClientMain.LOGGER?.error(message, e)
                ClientMain.mc.player?.sendSystemMessage(Component.literal(ClientMain.PREFIX + "§c" + message.take(500)))
            }
        }
        return true
    }

    // Packet events
    fun onSpawnParticleEvent(id: Int, x: Double, y: Double, z: Double, xDist: Float, yDist: Float, zDist: Float, maxSpeed: Float, count: Int) {
        val callbacks = synchronized(callbacksLock) {
            particleCallbacks.toTypedArray()
        }

        val t = LuaValue.tableOf()
        t.set("id", id)

        t.set("position",
            LuaVector3d(
                Vec3(
                    x,
                    y,
                    z
                )
            )
        )

        t.set("x_dist", xDist.toDouble())
        t.set("y_dist", yDist.toDouble())
        t.set("z_dist", zDist.toDouble())

        t.set("max_speed", maxSpeed.toDouble())
        t.set("count", count)
        for (callback in callbacks) {
            try {
                callback.call(t)
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in particle callback in ${scriptName}: ${e.message}")
            }
        }
    }

    fun onServerSideRotationEvent(yaw: Float, pitch: Float): Boolean {
        var allow = true
        val callbacks = synchronized(callbacksLock) {
            serverSideRotationCallbacks.toTypedArray()
        }

        for (callback in callbacks) {
            try {
                val res = callback.call(LuaValue.valueOf(yaw.toDouble()), LuaValue.valueOf(pitch.toDouble()))
                if (res.isboolean() || res.istable()) {
                    if (res.cancelled()) {
                        allow = false
                    }
                }
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in server side rotation callback in ${scriptName}: ${e.message}")
            }
        }
        return allow
    }

    fun onServerSideSetTimeEvent(dayTime: Long, gameTime: Long) {
        val callbacks = synchronized(callbacksLock) {
            serverSideSetTimeCallbacks.toTypedArray()
        }

        for (callback in callbacks) {
            try {
                callback.call(LuaValue.valueOf(dayTime), LuaValue.valueOf(gameTime))
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in server side time callback in ${scriptName}: ${e.message}")
            }
        }
    }

    val hasCustomPacketCallbacks: Boolean get() = synchronized(callbacksLock) { customPacketCallbacks.isNotEmpty() }

    fun onCustomPacket(channel: String, json: String) {
        val list = synchronized(callbacksLock) {
            val exact = customPacketCallbacks[channel]?.toTypedArray()
            val wildcard = customPacketCallbacks["*"]?.toTypedArray()
            Pair(exact, wildcard)
        }
        val luaData = try { com.nekiplay.neoscripts.common.features.lua.objects.misc.PacketsLib.jsonToLua(json) } catch (_: Exception) { LuaValue.valueOf(json) }
        list.first?.forEach { cb ->
            try { cb.call(luaData) } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in packet callback [$channel] in $scriptName", e)
            }
        }
        list.second?.forEach { cb ->
            try { cb.call(LuaValue.valueOf(channel), luaData) } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in wildcard packet callback in $scriptName", e)
            }
        }
    }

    private fun getSystemModule(name: String): LuaValue? {
        systemModuleCache[name.lowercase()]?.let { return it }

        val module: LuaValue = when (name.lowercase()) {
            "player" -> PlayerObject(this)
            "gcd", "gdc" -> GcdObject()
            "world" -> WorldObject()
            "modules" -> ModulesObject(this)

            "imgui" -> {
                if (imguiLib == null) imguiLib = ImGuiLib(this)
                imguiLib!!
            }
            "tcp" -> {
                if (tcpLib == null) tcpLib = TCPLib()
                tcpLib!!
            }
            "udp" -> {
                if (udpLib == null) udpLib = UDPLib()
                udpLib!!
            }
            "threads" -> {
                if (threadLib == null) threadLib = ThreadLib()
                threadLib!!
            }
            "ffi" -> {
                if (ffi == null) ffi = FFILib()
                ffi!!
            }
            "djl", -> {
                if (djlLibrary == null)
                    djlLibrary = DJLLuaTrainer(manager)
                // DJL требует вызова call для регистрации функций в таблице
                djlLibrary!!
                //scriptGlobals.get("djl")
            }
            "storage" -> com.nekiplay.neoscripts.common.features.lua.ScriptStorage.open(
                net.minecraft.client.Minecraft.getInstance().gameDirectory.toPath().resolve("config/neoscripts/data"), scriptName)
            "json" -> {
                JsonLib()
            }
            "http" -> {
                if (http == null)
                    http = HttpClientLib(fromServer)
                http!!
            }
            "encoding" -> {
                EncodingLib()
            }
            "archive" -> {
                ArchiveLib()
            }
            "creator" -> {
                Creator()
            }
            "catboost" -> {
                CatboostLib()
            }
            "window" -> {
                WindowObject()
            }
            "block_iterator", "blockiterator" -> {
                BlockScannerObject()
            }
            "items" -> {
                Items()
            }
            "textures", "item_textures", "itemtextures" -> {
                if (texturesLib == null) texturesLib = Textures(this)
                texturesLib!!
            }
            "blocks" -> {
                Blocks()
            }
            "entities" -> {
                Entities()
            }
            "text_builder", "textbuilder", "component_builder", "componentbuilder" -> {
                LuaComponentBuilder.createLibrary()
            }
            "camera" -> {
                CameraLib()
            }
            "xaero", "xaero-minimap", "xaerominimap", "xaeros-minimap", "xaerosminimap", "xaero's-minimap", "xaero'sminimap" -> {
                if (FabricLoader.getInstance().isModLoaded("xaerominimap")) {
                    XaeroMinimap()
                }
                else {
                    error("Xaero's minimap not found")
                }
            }
            "baritone", "baritone-api" -> {
                if (FabricLoader.getInstance().isModLoaded("baritone-meteor") || FabricLoader.getInstance().isModLoaded("baritone")) {
                    Baritone()
                }
                else {
                    error("Baritone not found")
                }
            }
            "packets", "packet", "net", "network" -> {
                com.nekiplay.neoscripts.common.features.lua.objects.misc.PacketsLib()
            }
            else -> return null
        }

        val exposed = if (module is ModulesObject) module else serverApi?.expose(module) ?: module
        systemModuleCache[name.lowercase()] = exposed
        return exposed
    }

    fun requireModule(moduleName: String): LuaValue {
        if (fromServer && moduleName.lowercase() !in serverModules) {
            throw LuaError("Server scripts cannot require '$moduleName'")
        }
        val systemModule = getSystemModule(moduleName)
        if (systemModule != null) {
            return systemModule
        }

        if (fromServer) throw LuaError("Server scripts cannot load local modules")
        if (loadingStack.contains(moduleName)) {
            throw LuaError("Circular require: " + (loadingStack.toList() + moduleName).joinToString(" -> "))
        }
        val moduleFile = manager.findModuleFile(moduleName)
            ?: throw LuaError("module '$moduleName' not found")

        try {
            // Добавляем в стек перед выполнением
            loadingStack.push(moduleName)

            // Загружаем код из файла
            val chunk = LuaManager.loadChunk(moduleFile, moduleName, scriptGlobals)

            // Выполняем. Результат не сохраняем в кэш, просто возвращаем
            val result = chunk.call()
            return result

        } catch (e: Exception) {
            throw LuaError("error loading module '$moduleName': ${e.message}")
        } finally {
            // Обязательно убираем из стека после завершения
            if (!loadingStack.isEmpty() && loadingStack.peek() == moduleName) {
                loadingStack.pop()
            }
        }
    }

    fun onServerSideTeleportEvent(x: Double, y: Double, z: Double): Boolean {
        var allow = true
        val callbacks = synchronized(callbacksLock) {
            serverSideTeleportCallbacks.toTypedArray()
        }

        for (callback in callbacks) {
            try {
                val res = callback.call(LuaValue.valueOf(x), LuaValue.valueOf(y), LuaValue.valueOf(z))
                if (res.isboolean() || res.istable()) {
                    if (res.cancelled()) {
                        allow = false
                    }
                }
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in server side rotation callback in ${scriptName}: ${e.message}")
            }
        }
        return allow
    }

    fun onChunkLoadEvent(chunk: LevelChunk): Boolean {
        var allow = true
        val callbacks = synchronized(callbacksLock) {
           chunkLoadCallbacks.toTypedArray()
        }

        for (callback in callbacks) {
            try {
                val res = callback.call(
                    LuaLevelChunk(
                        chunk
                    )
                )
                if (res.isboolean() || res.istable()) {
                    if (res.cancelled()) {
                        allow = false
                    }
                }
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in chunk load callback in ${scriptName}: ${e.message}")
            }
        }
        return allow
    }

    fun onChunkUnLoadEvent(chunk: LevelChunk): Boolean {
        var allow = true
        val callbacks = synchronized(callbacksLock) {
            chunkUnLoadCallbacks.toTypedArray()
        }

        for (callback in callbacks) {
            try {
                val res = callback.call(
                    LuaLevelChunk(
                        chunk
                    )
                )
                if (res.isboolean() || res.istable()) {
                    if (res.cancelled()) {
                        allow = false
                    }
                }
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in chunk unload callback in ${scriptName}: ${e.message}")
            }
        }
        return allow
    }

    fun onLevelChangeEvent(): Boolean {
        var allow = true
        val callbacks = synchronized(callbacksLock) {
            levelChangeCallbacks.toTypedArray()
        }

        for (callback in callbacks) {
            try {
                val res = callback.call()
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in level change callback in ${scriptName}: ${e.message}")
            }
        }
        return allow
    }

    fun onImGuiInitEvent() {
        val callbacks = synchronized(callbacksLock) {
            imguiInitCallbacks.toTypedArray()
        }

        val guard = imguiLib?.guard ?: return
        for (callback in callbacks) {
            guard.callback(init = true) { callback.call() }
        }
    }

    // Cleanup method
    override fun cleanup() {
        // Вызываем все callback'и выгрузки скрипта
        scriptUnloadCallbacks.forEach { callback ->
            try {
                callback.call()
            } catch (e: Exception) {
                ClientMain.LOGGER?.error("${ClientMain.LOG_PREFIX}Error in script unload callback in ${scriptName}", e)
            }
        }

        // Очищаем библиотеки
        threadLib?.stopAllThreads()
        net.minecraft.client.Minecraft.getInstance().execute {
            val screen = net.minecraft.client.Minecraft.getInstance().gui.screen()
            if (screen is ClientSign && screen.owner === this) screen.cancel()
            ClientMenu.current()?.takeIf { it.owner === this }?.close()
        }
        if (fromServer) http?.closeClient()
        tcpLib?.cleanup()
        udpLib?.cleanup()
        for (command in commandCallbacks.keys) {
            val dispatcher = commandDispatchers[command]
            if (dispatcher != null) {
                unregisterCommandInternal(dispatcher, command)
            }
        }

        // Очищаем все коллбэки
        synchronized(callbacksLock) {
            scriptUnloadCallbacks.clear()
            luaInvokeCallbacks.clear()
            inventoryItemChangeCallbacks.clear()
            useBlockCallbacks.clear()
            attackBlockCallbacks.clear()
            useEntityCallbacks.clear()
            entityCallbacks.clear()
            attackEntityCallbacks.clear()
            clientTickCallbacks.clear()
            clientPreTickCallbacks.clear()
            blockUpdateCallbacks.clear()
            renderWorldCallbacks.clear()
            guiButtons.clear()
            render2DCallbacks.clear()
            keyEventCallbacks.clear()
            charTypedCallbacks.clear()
            messageEventCallbacks.clear()
            onSendMessageEventCallbacks.clear()
            onSendCommandEventCallbacks.clear()
            imguiRenderCallbacks.clear()
            serverSideRotationCallbacks.clear()
            serverSideTeleportCallbacks.clear()
            commandCallbacks.clear()
            commandSuggestionsCallbacks.clear()
            soundCallbacks.clear()
            imguiInitCallbacks.clear()
            tools.clear()
            signCallbacks.clear()
            menuCallbacks.values.forEach { it.clear() }
            clientSidePlayerSetPositionCallbacks.clear()
            titleCallbacks.clear()
            actionBarCallbacks.clear()
            chunkLoadCallbacks.clear()
            chunkUnLoadCallbacks.clear()
            levelChangeCallbacks.clear()
            customPacketCallbacks.clear()
        }
        imguiLib?.queue?.clear()
        imguiLib?.cleanup()
        texturesLib?.cleanup()
        djlLibrary?.models?.clear()
        djlLibrary?.predictors?.clear()
        djlLibrary?.inputShapes?.clear()
        djlLibrary?.modelModes?.clear()
        ffi?.disposeLoadedLibraries()

        http?.servers?.forEach { server ->
            server.stop(0)
        }

        commandDispatchers.clear()

        localDependencyGraph.remove(scriptName)
        // Очищаем зависимости
        dependencies.clear()
        scriptGlobals = null
    }
}
