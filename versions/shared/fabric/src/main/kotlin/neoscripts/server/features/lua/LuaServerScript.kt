package com.nekiplay.neoscripts.server.features.lua

import com.nekiplay.neoscripts.common.features.lua.cancelled

import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaScoreboard
import com.nekiplay.neoscripts.common.features.lua.InventoryEvent
import com.nekiplay.neoscripts.common.features.lua.EntityCallbacks
import com.nekiplay.neoscripts.ServerMain
import com.nekiplay.neoscripts.client.sugar.isItem
import com.nekiplay.neoscripts.client.sugar.toItem
import com.nekiplay.neoscripts.common.features.lua.objects.misc.ArchiveLib
import com.nekiplay.neoscripts.common.features.lua.objects.misc.ThreadLib
import com.nekiplay.neoscripts.common.features.lua.LuaManager
import com.nekiplay.neoscripts.common.features.lua.MinecraftLuajavaLib
import com.nekiplay.neoscripts.common.features.lua.Script
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaBlockEntity
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaBlockState
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaItemStack
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaBlockPos
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaDirection
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaVector3d
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.text.LuaComponent
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.text.LuaComponentBuilder
import com.nekiplay.neoscripts.common.features.lua.objects.misc.Blocks
import com.nekiplay.neoscripts.common.features.lua.objects.misc.CatboostLib
import com.nekiplay.neoscripts.common.features.lua.objects.misc.Creator
import com.nekiplay.neoscripts.common.features.lua.objects.misc.DJLLuaTrainer
import com.nekiplay.neoscripts.common.features.lua.objects.misc.EncodingLib
import com.nekiplay.neoscripts.common.features.lua.objects.misc.Entities
import com.nekiplay.neoscripts.common.features.lua.objects.misc.FFILib
import com.nekiplay.neoscripts.common.features.lua.objects.misc.Items
import com.nekiplay.neoscripts.common.features.lua.objects.misc.JsonLib
import com.nekiplay.neoscripts.common.features.lua.objects.misc.TCPLib
import com.nekiplay.neoscripts.common.features.lua.objects.misc.UDPLib
import com.nekiplay.neoscripts.common.features.lua.objects.misc.http.HttpClientLib
import com.nekiplay.neoscripts.server.features.lua.objects.LuaServer
import com.nekiplay.neoscripts.server.features.lua.objects.ServerWorldObject
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.commands.CommandSourceStack
import net.minecraft.network.chat.ChatType
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.PlayerChatMessage
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.EntityHitResult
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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CompletableFuture

class LuaServerScript(val name: String, mgr: LuaManager, val server: MinecraftServer?): Script(name, mgr) {
    private val loadingStack = Stack<String>()
    private val systemModuleCache = ConcurrentHashMap<String, LuaValue>()
    val localDependencyGraph = ConcurrentHashMap<String, MutableSet<String>>()
    val requireCache = ConcurrentHashMap<String, LuaValue>()

    // Synchronize only when needed
    private val callbacksLock = Any()

    // Script events
    private val scriptUnloadCallbacks = ArrayList<LuaValue>()

    // Events
    private val serverTickCallbacks = ArrayList<LuaValue>()
    private val serverPreTickCallbacks = ArrayList<LuaValue>()
    private val serverWorldTickCallbacks = ArrayList<LuaValue>()
    private val serverWorldPreTickCallbacks = ArrayList<LuaValue>()
    private val serverStoppingCallbacks = ArrayList<LuaValue>()

    // Полная загрузка сервера / мира (после автозагрузки скриптов)
    private val serverStartedCallbacks = ArrayList<LuaValue>()
    private val worldLoadedCallbacks = ArrayList<LuaValue>()

    // Скрипт вызван через команду /slua
    private val sluaInvokeCallbacks = ArrayList<LuaValue>()

    // Interaction events
    private val attackBlockCallbacks = ArrayList<LuaValue>()
    private val useBlockCallbacks = ArrayList<LuaValue>()
    private val useItemOnBlockCallbacks = ArrayList<LuaValue>()
    private val useWithoutItemCallbacks = ArrayList<LuaValue>()
    private val breakBlockBeforeCallbacks = ArrayList<LuaValue>()
    private val breakBlockAfterCallbacks = ArrayList<LuaValue>()
    private val breakBlockCancelCallbacks = ArrayList<LuaValue>()
    internal val entityCallbacks = EntityCallbacks(this, serverSide = true)
    private val playerJoinCallbacks = ArrayList<LuaValue>()
    private val playerLeaveCallbacks = ArrayList<LuaValue>()
    private val clientScriptCallbacks = ArrayList<LuaValue>()
    private val resourcePackCallbacks = ArrayList<LuaValue>()
    internal val tools = com.nekiplay.neoscripts.common.features.lua.ScriptTools {
        ServerMain.LOGGER?.error("Lua callback failed in $scriptName", it)
    }
    private val signUpdates = ArrayList<LuaValue>()
    private val inventoryCallbacks = InventoryEvent.entries.associateWith { ArrayList<LuaValue>() }
    private val attackEntityCallbacks = ArrayList<LuaValue>()
    private val useEntityCallbacks = ArrayList<LuaValue>()
    private val useItemCallbacks = ArrayList<LuaValue>()
    private val useItemOnCallbacks = ArrayList<LuaValue>()
    private val pickItemFromBlockCallbacks = ArrayList<LuaValue>()
    private val pickItemFromEntityCallbacks = ArrayList<LuaValue>()

    // Message events
    private val messageDecoratorContentCallbacks = ArrayList<LuaValue>()
    private val messageDecoratorStylingCallbacks = ArrayList<LuaValue>()
    private val allowChatMessageCallbacks = ArrayList<LuaValue>()
    private val allowGameMessageCallbacks = ArrayList<LuaValue>()
    private val allowCommandMessageCallbacks = ArrayList<LuaValue>()
    private val chatMessageCallbacks = ArrayList<LuaValue>()
    private val gameMessageCallbacks = ArrayList<LuaValue>()
    private val commandMessageCallbacks = ArrayList<LuaValue>()

    // Custom packets (client -> server) dispatched by server LuaEvents via NeoLuaPacketPayload
    private val customPacketCallbacks = ConcurrentHashMap<String, MutableList<LuaValue>>()

    // Script-specific libraries
    private var tcpLib: TCPLib? = null
    private var udpLib: UDPLib? = null
    private var threadLib: ThreadLib? = null
    private var djlLibrary: DJLLuaTrainer? = null
    private var ffi: FFILib? = null
    private var http: HttpClientLib? = null

    init {
        // Register standard libraries
        scriptGlobals.load(MinecraftLuajavaLib())

        // Compile scripts to Java bytecode (LuaJC), fall back to interpreter on failure
        scriptGlobals.loader = Globals.Loader { proto, name, env ->
            try {
                LuaJC.instance.load(proto, name, env)
            } catch (t: Throwable) {
                LuaClosure(proto, env)
            }
        }

        registerCustomFunctions()
    }

    private fun registerCustomFunctions() {
        scriptGlobals.set("server", checkNotNull(getSystemModule("server")))

        // Register event registration functions
        registerEventRegistrationFunctions()

        // Register event unregistration functions
        registerEventUnregistrationFunctions()

        // Register require function with module loading prevention
        registerRequireFunction()

        // Register other custom functions
        registerOtherCustomFunctions()
    }

    private fun registerEventRegistrationFunctions() {
        ServerScriptCommands.install(this)
        entityCallbacks.install()
        for ((name, callbacks) in listOf(
            "PlayerJoin" to playerJoinCallbacks,
            "PlayerLeave" to playerLeaveCallbacks,
            "PlayerQuit" to playerLeaveCallbacks,
            "ClientScriptStatus" to clientScriptCallbacks,
            "ResourcePackStatus" to resourcePackCallbacks
        )) {
            registerInteractionEventFunction("on$name", callbacks)
            for (suffix in listOf("", "Callback")) {
                registerInteractionEventFunction("register$name$suffix", callbacks)
                unregisterInteractionEventFunction("unregister$name$suffix", callbacks)
            }
        }
        tools.install(scriptGlobals, ServerHooks.events)
        registerInteractionEventFunction("onSignUpdate", signUpdates)
        for (name in listOf("SignUpdate", "SignUpdateCallback", "SignSubmit")) {
            registerInteractionEventFunction("register$name", signUpdates)
            unregisterInteractionEventFunction("unregister$name", signUpdates)
        }
        for ((event, callbacks) in inventoryCallbacks) {
            val name = event.apiName
            registerInteractionEventFunction("on$name", callbacks)
            for (suffix in listOf("", "Callback")) {
                registerInteractionEventFunction("register$name$suffix", callbacks)
                unregisterInteractionEventFunction("unregister$name$suffix", callbacks)
            }
        }
        scriptGlobals.set("registerUnloadCallback", object : OneArgFunction() {
            override fun call(callback: LuaValue): LuaValue {
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(scriptUnloadCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerServerTick", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(serverPreTickCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerServerTickPost", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(serverTickCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerServerTickPre", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(serverPreTickCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerServerWorldTick", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(serverWorldPreTickCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerServerWorldTickPost", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(serverWorldTickCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerServerWorldTickPre", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(serverWorldPreTickCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerServerStoppingCallback", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(serverStoppingCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerServerStartedCallback", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(serverStartedCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerWorldLoadedCallback", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(worldLoadedCallbacks.add(callback))
                }
            }
        })

        scriptGlobals.set("registerSluaInvokeCallback", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(sluaInvokeCallbacks.add(callback))
                }
            }
        })

        registerInteractionEventFunction("registerAttackBlockCallback", attackBlockCallbacks)
        registerInteractionEventFunction("registerUseBlockCallback", useBlockCallbacks)
        registerInteractionEventFunction("registerUseItemOnBlockCallback", useItemOnBlockCallbacks)
        registerInteractionEventFunction("registerUseWithoutItemCallback", useWithoutItemCallbacks)
        registerInteractionEventFunction("registerBreakBlockBeforeCallback", breakBlockBeforeCallbacks)
        registerInteractionEventFunction("registerBreakBlockAfterCallback", breakBlockAfterCallbacks)
        registerInteractionEventFunction("registerBreakBlockCancelCallback", breakBlockCancelCallbacks)
        registerInteractionEventFunction("registerAttackEntityCallback", attackEntityCallbacks)
        registerInteractionEventFunction("registerUseEntityCallback", useEntityCallbacks)
        registerInteractionEventFunction("registerUseItemCallback", useItemCallbacks)
        registerInteractionEventFunction("registerUseItemOnCallback", useItemOnCallbacks)
        registerInteractionEventFunction("registerPickItemFromBlockCallback", pickItemFromBlockCallbacks)
        registerInteractionEventFunction("registerPickItemFromEntityCallback", pickItemFromEntityCallbacks)

        registerMessageEventFunction("registerMessageDecoratorContentCallback", messageDecoratorContentCallbacks)
        registerMessageEventFunction("registerMessageDecoratorStylingCallback", messageDecoratorStylingCallbacks)
        registerMessageEventFunction("registerAllowChatMessageCallback", allowChatMessageCallbacks)
        registerMessageEventFunction("registerAllowGameMessageCallback", allowGameMessageCallbacks)
        registerMessageEventFunction("registerAllowCommandMessageCallback", allowCommandMessageCallbacks)
        registerMessageEventFunction("registerChatMessageCallback", chatMessageCallbacks)
        registerMessageEventFunction("registerGameMessageCallback", gameMessageCallbacks)
        registerMessageEventFunction("registerCommandMessageCallback", commandMessageCallbacks)

        // Custom packets (dedup: same function ref not added twice -> fixes double fire when module required via "assets/atm" vs "assets.atm")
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

    private fun registerMessageEventFunction(name: String, list: ArrayList<LuaValue>) {
        scriptGlobals.set(name, object : OneArgFunction() {
            override fun call(callback: LuaValue): LuaValue {
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(list.add(callback))
                }
            }
        })
    }

    private fun registerInteractionEventFunction(name: String, list: ArrayList<LuaValue>) {
        scriptGlobals.set(name, object : OneArgFunction() {
            override fun call(callback: LuaValue): LuaValue {
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(list.add(callback))
                }
            }
        })
    }

    private fun unregisterInteractionEventFunction(name: String, list: ArrayList<LuaValue>) {
        scriptGlobals.set(name, object : OneArgFunction() {
            override fun call(callback: LuaValue): LuaValue {
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(list.remove(callback))
                }
            }
        })
    }

    val hasAttackBlockCallbacks: Boolean get() = synchronized(callbacksLock) { attackBlockCallbacks.isNotEmpty() }
    val hasUseBlockCallbacks: Boolean get() = synchronized(callbacksLock) { useBlockCallbacks.isNotEmpty() }
    val hasUseItemOnBlockCallbacks: Boolean get() = synchronized(callbacksLock) { useItemOnBlockCallbacks.isNotEmpty() }
    val hasUseWithoutItemCallbacks: Boolean get() = synchronized(callbacksLock) { useWithoutItemCallbacks.isNotEmpty() }
    val hasBreakBlockBeforeCallbacks: Boolean get() = synchronized(callbacksLock) { breakBlockBeforeCallbacks.isNotEmpty() }
    val hasBreakBlockAfterCallbacks: Boolean get() = synchronized(callbacksLock) { breakBlockAfterCallbacks.isNotEmpty() }
    val hasBreakBlockCancelCallbacks: Boolean get() = synchronized(callbacksLock) { breakBlockCancelCallbacks.isNotEmpty() }
    val hasAttackEntityCallbacks: Boolean get() = synchronized(callbacksLock) { attackEntityCallbacks.isNotEmpty() }
    val hasUseEntityCallbacks: Boolean get() = synchronized(callbacksLock) { useEntityCallbacks.isNotEmpty() }
    val hasUseItemCallbacks: Boolean get() = synchronized(callbacksLock) { useItemCallbacks.isNotEmpty() }
    val hasUseItemOnCallbacks: Boolean get() = synchronized(callbacksLock) { useItemOnCallbacks.isNotEmpty() }
    val hasPickItemFromBlockCallbacks: Boolean get() = synchronized(callbacksLock) { pickItemFromBlockCallbacks.isNotEmpty() }
    val hasPickItemFromEntityCallbacks: Boolean get() = synchronized(callbacksLock) { pickItemFromEntityCallbacks.isNotEmpty() }

    val hasMessageDecoratorContentCallbacks: Boolean get() = synchronized(callbacksLock) { messageDecoratorContentCallbacks.isNotEmpty() }
    val hasMessageDecoratorStylingCallbacks: Boolean get() = synchronized(callbacksLock) { messageDecoratorStylingCallbacks.isNotEmpty() }
    val hasAllowChatMessageCallbacks: Boolean get() = synchronized(callbacksLock) { allowChatMessageCallbacks.isNotEmpty() }
    val hasAllowGameMessageCallbacks: Boolean get() = synchronized(callbacksLock) { allowGameMessageCallbacks.isNotEmpty() }
    val hasAllowCommandMessageCallbacks: Boolean get() = synchronized(callbacksLock) { allowCommandMessageCallbacks.isNotEmpty() }
    val hasChatMessageCallbacks: Boolean get() = synchronized(callbacksLock) { chatMessageCallbacks.isNotEmpty() }
    val hasGameMessageCallbacks: Boolean get() = synchronized(callbacksLock) { gameMessageCallbacks.isNotEmpty() }
    val hasCommandMessageCallbacks: Boolean get() = synchronized(callbacksLock) { commandMessageCallbacks.isNotEmpty() }

    val hasCustomPacketCallbacks: Boolean get() = synchronized(callbacksLock) { customPacketCallbacks.isNotEmpty() }

    fun onCustomPacket(channel: String, json: String, player: ServerPlayer) {
        val list = synchronized(callbacksLock) {
            val exact = customPacketCallbacks[channel]?.toTypedArray()
            val wildcard = customPacketCallbacks["*"]?.toTypedArray()
            Pair(exact, wildcard)
        }
        val luaData = try { com.nekiplay.neoscripts.common.features.lua.objects.misc.PacketsLib.jsonToLua(json) } catch (_: Exception) { LuaValue.valueOf(json) }
        val luaPlayer = LuaEntity(player)
        list.first?.forEach { cb ->
            try { cb.call(luaPlayer, luaData) } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in packet callback [$channel] in $scriptName", e)
            }
        }
        list.second?.forEach { cb ->
            try { cb.call(luaPlayer, LuaValue.valueOf(channel), luaData) } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in wildcard packet callback in $scriptName", e)
            }
        }
    }

    val hasServerStoppingCallbacks: Boolean get() = synchronized(callbacksLock) { serverStoppingCallbacks.isNotEmpty() }
    val hasServerStartedCallbacks: Boolean get() = synchronized(callbacksLock) { serverStartedCallbacks.isNotEmpty() }
    val hasWorldLoadedCallbacks: Boolean get() = synchronized(callbacksLock) { worldLoadedCallbacks.isNotEmpty() }
    val hasSluaInvokeCallbacks: Boolean get() = synchronized(callbacksLock) { sluaInvokeCallbacks.isNotEmpty() }

    private fun registerEventUnregistrationFunctions() {
        scriptGlobals.set("unregisterUnloadCallback", object : OneArgFunction() {
            override fun call(callback: LuaValue): LuaValue {
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(scriptUnloadCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterServerTick", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(serverPreTickCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterServerTickPost", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(serverTickCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterServerTickPre", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(serverPreTickCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterServerWorldTick", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(serverWorldPreTickCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterServerWorldTickPost", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(serverWorldTickCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterServerWorldTickPre", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(serverWorldPreTickCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterServerStoppingCallback", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(serverStoppingCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterServerStartedCallback", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(serverStartedCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterWorldLoadedCallback", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(worldLoadedCallbacks.remove(callback))
                }
            }
        })

        scriptGlobals.set("unregisterSluaInvokeCallback", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val callback = args.arg(1)
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(sluaInvokeCallbacks.remove(callback))
                }
            }
        })

        unregisterInteractionEventFunction("unregisterAttackBlockCallback", attackBlockCallbacks)
        unregisterInteractionEventFunction("unregisterUseBlockCallback", useBlockCallbacks)
        unregisterInteractionEventFunction("unregisterUseItemOnBlockCallback", useItemOnBlockCallbacks)
        unregisterInteractionEventFunction("unregisterUseWithoutItemCallback", useWithoutItemCallbacks)
        unregisterInteractionEventFunction("unregisterBreakBlockBeforeCallback", breakBlockBeforeCallbacks)
        unregisterInteractionEventFunction("unregisterBreakBlockAfterCallback", breakBlockAfterCallbacks)
        unregisterInteractionEventFunction("unregisterBreakBlockCancelCallback", breakBlockCancelCallbacks)
        unregisterInteractionEventFunction("unregisterAttackEntityCallback", attackEntityCallbacks)
        unregisterInteractionEventFunction("unregisterUseEntityCallback", useEntityCallbacks)
        unregisterInteractionEventFunction("unregisterUseItemCallback", useItemCallbacks)
        unregisterInteractionEventFunction("unregisterUseItemOnCallback", useItemOnCallbacks)
        unregisterInteractionEventFunction("unregisterPickItemFromBlockCallback", pickItemFromBlockCallbacks)
        unregisterInteractionEventFunction("unregisterPickItemFromEntityCallback", pickItemFromEntityCallbacks)

        unregisterMessageEventFunction("unregisterMessageDecoratorContentCallback", messageDecoratorContentCallbacks)
        unregisterMessageEventFunction("unregisterMessageDecoratorStylingCallback", messageDecoratorStylingCallbacks)
        unregisterMessageEventFunction("unregisterAllowChatMessageCallback", allowChatMessageCallbacks)
        unregisterMessageEventFunction("unregisterAllowGameMessageCallback", allowGameMessageCallbacks)
        unregisterMessageEventFunction("unregisterAllowCommandMessageCallback", allowCommandMessageCallbacks)
        unregisterMessageEventFunction("unregisterChatMessageCallback", chatMessageCallbacks)
        unregisterMessageEventFunction("unregisterGameMessageCallback", gameMessageCallbacks)
        unregisterMessageEventFunction("unregisterCommandMessageCallback", commandMessageCallbacks)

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

    private fun unregisterMessageEventFunction(name: String, list: ArrayList<LuaValue>) {
        scriptGlobals.set(name, object : OneArgFunction() {
            override fun call(callback: LuaValue): LuaValue {
                if (!callback.isfunction()) return FALSE
                synchronized(callbacksLock) {
                    return valueOf(list.remove(callback))
                }
            }
        })
    }

    private fun normalizeRequireKey(raw: String): String {
        var n = raw.replace('\\', '/').lowercase()
        if (n.endsWith(".lua")) n = n.removeSuffix(".lua")
        else if (n.endsWith(".luac")) n = n.removeSuffix(".luac")
        // unify '.' and '/' separators
        n = n.replace('.', '/')
        // collapse duplicate slashes and trim
        n = n.replace("//", "/").trim('/')
        return n
    }

    private fun registerRequireFunction() {
        scriptGlobals.set("require", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val moduleName = args.arg(1).checkjstring()
                val cache = args.arg(2).optboolean(false)

                val caller = if (loadingStack.isEmpty()) scriptName else loadingStack.peek()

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
                    // keep raw key as well for backward compat / debug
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

                for (i in 1..args.narg()) {
                    if (i > 1) message.append(" ")
                    message.append(args.arg(i).tojstring())
                }
                val messageStr = message.toString()
                ServerMain.LOGGER?.info(ServerMain.LOG_PREFIX + messageStr)
                return NIL
            }
        })
    }

    private fun getSystemModule(name: String): LuaValue? {
        systemModuleCache[name.lowercase()]?.let { return it }

        val module: LuaValue = when (name.lowercase()) {
            "scoreboard" -> server?.let { LuaScoreboard(it.scoreboard) } ?: return null
            "luckperms" -> LuaServer(server, this@LuaServerScript).get("luckPerms")
            "server" -> {
                LuaServer(server, this@LuaServerScript)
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
                djlLibrary!!
                //scriptGlobals.get("djl")
            }
            "storage" -> com.nekiplay.neoscripts.common.features.lua.ScriptStorage.open(
                (server ?: return null).getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("neoscripts/data"), scriptName)
            "json" -> {
                JsonLib()
            }
            "http" -> {
                if (http == null)
                    http = HttpClientLib()
                http!!
            }
            "creator" -> {
                Creator()
            }
            "blocks" -> {
                Blocks()
            }
            "entities" -> {
                Entities()
            }
            "items" -> {
                Items()
            }
            "encoding" -> {
                EncodingLib()
            }
            "archive" -> {
                ArchiveLib()
            }
            "catboost" -> {
                CatboostLib()
            }
            "text_builder", "textbuilder", "text-builder",
            "component_builder", "componentbuilder", "component-builder" -> {
                LuaComponentBuilder.createLibrary()
            }
            "packets", "packet", "net", "network" -> {
                com.nekiplay.neoscripts.common.features.lua.objects.misc.PacketsLib()
            }
            else -> return null
        }

        systemModuleCache[name.lowercase()] = module
        return module
    }

    fun requireModule(moduleName: String): LuaValue {
        val systemModule = getSystemModule(moduleName)
        if (systemModule != null) {
            return systemModule
        }

        val moduleFile = manager.findModuleFile(moduleName)
            ?: throw LuaError("module '$moduleName' not found")

        try {
            loadingStack.push(moduleName)

            val chunk = LuaManager.loadChunk(moduleFile, moduleName, scriptGlobals)

            val result = chunk.call()
            return result

        } catch (e: Exception) {
            throw LuaError("error loading module '$moduleName': ${e.message}")
        } finally {
            if (!loadingStack.isEmpty() && loadingStack.peek() == moduleName) {
                loadingStack.pop()
            }
        }
    }

    fun onServerTick() {
        tools.advance()
        val callbacks = synchronized(callbacksLock) {
            serverTickCallbacks.toTypedArray()
        }

        for (callback in callbacks) {
            try {
                callback.call()
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in client tick callback in ${scriptName}", e)
            }
        }
    }

    fun onServerTickPre() {
        val callbacks = synchronized(callbacksLock) {
            serverPreTickCallbacks.toTypedArray()
        }

        for (callback in callbacks) {
            try {
                callback.call()
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in client pre tick callback in ${scriptName}", e)
            }
        }
    }

    fun onServerWorldTick(world: ServerWorldObject) {
        val callbacks = synchronized(callbacksLock) {
            serverTickCallbacks.toTypedArray()
        }

        for (callback in callbacks) {
            try {
                callback.call(world)
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in client tick callback in ${scriptName}", e)
            }
        }
    }

    fun onServerWorldTickPre(world: ServerWorldObject) {
        val callbacks = synchronized(callbacksLock) {
            serverPreTickCallbacks.toTypedArray()
        }

        for (callback in callbacks) {
            try {
                callback.call(world)
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in client pre tick callback in ${scriptName}", e)
            }
        }
    }

    /**
     * Вызывается, когда скрипт запущен через команду /slua (load или toggle).
     * info: { command = "load"|"toggle", was_loaded = boolean, executor = string }
     */
    fun onSluaInvoke(info: LuaValue) {
        val callbacks = synchronized(callbacksLock) {
            sluaInvokeCallbacks.toTypedArray()
        }

        for (callback in callbacks) {
            try {
                callback.call(info)
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in slua invoke callback in ${scriptName}", e)
            }
        }
    }

    /**
     * Вызывается после полной загрузки сервера и всех миров
     * (на первом тике, после автозагрузки скриптов).
     */
    fun onServerStarted() {
        val callbacks = synchronized(callbacksLock) {
            serverStartedCallbacks.toTypedArray()
        }

        for (callback in callbacks) {
            try {
                callback.call()
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in server started callback in ${scriptName}", e)
            }
        }
    }

    /**
     * Вызывается, когда мир (измерение) полностью загружен.
     * На старте сервера — для каждого измерения после onServerStarted.
     */
    fun onWorldLoaded(world: ServerWorldObject) {
        val callbacks = synchronized(callbacksLock) {
            worldLoadedCallbacks.toTypedArray()
        }

        for (callback in callbacks) {
            try {
                callback.call(world)
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in world loaded callback in ${scriptName}", e)
            }
        }
    }

    /**
     * Вызывается при остановке сервера/мира, пока уровни ещё загружены.
     */
    fun onServerStopping(world: ServerWorldObject) {
        val callbacks = synchronized(callbacksLock) {
            serverStoppingCallbacks.toTypedArray()
        }

        for (callback in callbacks) {
            try {
                callback.call(world)
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in server stopping callback in ${scriptName}", e)
            }
        }
    }


    private fun invokeCancellable(snapshot: Array<LuaValue>, table: LuaValue): Boolean {
        var allow = true
        for (callback in snapshot) {
            try {
                val res = callback.call(table)
                if (res.cancelled()) {
                    allow = false
                }
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in server event callback in ${scriptName}", e)
            }
        }
        return allow
    }

    private fun invokeNotify(snapshot: Array<LuaValue>, table: LuaValue) {
        for (callback in snapshot) {
            try {
                callback.call(table)
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in server event callback in ${scriptName}", e)
            }
        }
    }

    // Fabric fires JOIN before PlayerList indexes the player by UUID.
    internal var joiningPlayer: ServerPlayer? = null
        private set

    internal fun playerConnection(player: ServerPlayer, joined: Boolean) {
        val callbacks = synchronized(callbacksLock) {
            (if (joined) playerJoinCallbacks else playerLeaveCallbacks).toTypedArray()
        }
        if (callbacks.isEmpty()) return
        val data = baseEventTable(player, player.level(), null)
        data.set("name", player.gameProfile.name)
        data.set("uuid", player.stringUUID)
        val previous = joiningPlayer
        if (joined) joiningPlayer = player
        try {
            invokeNotify(callbacks, data)
        } finally {
            joiningPlayer = previous
        }
    }

    internal fun clientScriptStatus(player: ServerPlayer, id: String, status: String) {
        val callbacks = synchronized(callbacksLock) { clientScriptCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return
        val data = baseEventTable(player, player.level(), null)
        data.set("id", id)
        data.set("status", status)
        invokeNotify(callbacks, data)
    }

    internal fun resourcePackStatus(player: ServerPlayer, id: String, status: String, terminal: Boolean) {
        val callbacks = synchronized(callbacksLock) { resourcePackCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return
        val data = baseEventTable(player, player.level(), null)
        data.set("id", id)
        data.set("status", status)
        data.set("terminal", LuaValue.valueOf(terminal))
        invokeNotify(callbacks, data)
    }

    internal fun signUpdate(player: ServerPlayer, id: Int, tag: LuaValue, lines: List<String>) {
        val callbacks = synchronized(callbacksLock) { signUpdates.toTypedArray() }
        val data = baseEventTable(player, player.level(), null)
        val text = LuaValue.tableOf()
        lines.forEachIndexed { index, line -> text.set(index + 1, LuaValue.valueOf(line)) }
        data.set("lines", text)
        data.set("id", LuaValue.valueOf(id))
        data.set("tag", tag)
        invokeNotify(callbacks, data)
        tools.fire("SignClose", data)
    }

    internal fun inventoryEvent(event: InventoryEvent, player: ServerPlayer, fill: (LuaValue) -> Unit): Boolean {
        val callbacks = synchronized(callbacksLock) {
            val list = inventoryCallbacks.getValue(event)
            if (list.isEmpty()) return true
            list.toTypedArray()
        }
        val data = baseEventTable(player, player.level(), null)
        data.set("containerId", LuaValue.valueOf(player.containerMenu.containerId))
        fill(data)
        return invokeCancellable(callbacks, data)
    }

    private fun baseEventTable(player: Player?, level: Level?, hand: InteractionHand?): LuaValue {
        val t = LuaValue.tableOf()
        if (player != null) t.set("player", LuaEntity(player))
        if (level != null) t.set("world", ServerWorldObject(level as? ServerLevel, this))
        if (hand != null) t.set("hand", LuaValue.valueOf(hand.name))
        return t
    }

    private fun luaValueToComponent(value: LuaValue): Component? {
        return when (value) {
            is LuaComponent -> value.component
            is LuaComponentBuilder -> value.buildComponent()
            is org.luaj.vm2.LuaString -> Component.literal(value.tojstring())
            else -> null
        }
    }


    fun onAttackBlock(player: Player, level: Level, hand: InteractionHand, pos: BlockPos, direction: Direction): Boolean {
        val callbacks = synchronized(callbacksLock) { attackBlockCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return true

        val t = baseEventTable(player, level, hand)
        t.set("blockpos", LuaBlockPos(pos))
        t.set("direction", LuaDirection(direction))
        return invokeCancellable(callbacks, t)
    }

    fun onUseBlock(player: Player, level: Level, hand: InteractionHand, hit: BlockHitResult): Boolean {
        val callbacks = synchronized(callbacksLock) { useBlockCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return true

        val t = baseEventTable(player, level, hand)
        t.set("blockpos", LuaBlockPos(hit.blockPos))
        t.set("blockstate", LuaBlockState(level.getBlockState(hit.blockPos)))
        t.set("direction", LuaDirection(hit.direction))
        return invokeCancellable(callbacks, t)
    }

    fun onUseItemOnBlock(
        stack: ItemStack,
        state: BlockState,
        level: Level,
        pos: BlockPos,
        player: Player,
        hand: InteractionHand
    ): Boolean {
        val callbacks = synchronized(callbacksLock) { useItemOnBlockCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return true

        val t = baseEventTable(player, level, hand)
        t.set("item", if (stack.isEmpty) LuaValue.NIL else LuaItemStack(stack))
        t.set("blockpos", LuaBlockPos(pos))
        t.set("blockstate", LuaBlockState(state))
        return invokeCancellable(callbacks, t)
    }

    fun onUseWithoutItem(state: BlockState, level: Level, pos: BlockPos, player: Player): Boolean {
        val callbacks = synchronized(callbacksLock) { useWithoutItemCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return true

        val t = baseEventTable(player, level, null)
        t.set("blockpos", LuaBlockPos(pos))
        t.set("blockstate", LuaBlockState(state))
        return invokeCancellable(callbacks, t)
    }

    fun onBreakBlockBefore(level: Level, player: Player, pos: BlockPos, state: BlockState, blockEntity: BlockEntity?): Boolean {
        val callbacks = synchronized(callbacksLock) { breakBlockBeforeCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return true

        val t = baseEventTable(player, level, null)
        t.set("blockpos", LuaBlockPos(pos))
        t.set("blockstate", LuaBlockState(state))
        t.set("blockentity", if (blockEntity != null) LuaBlockEntity(blockEntity) else LuaValue.NIL)
        return invokeCancellable(callbacks, t)
    }

    fun onBreakBlockAfter(level: Level, player: Player, pos: BlockPos, state: BlockState, blockEntity: BlockEntity?) {
        val callbacks = synchronized(callbacksLock) { breakBlockAfterCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return

        val t = baseEventTable(player, level, null)
        t.set("blockpos", LuaBlockPos(pos))
        t.set("blockstate", LuaBlockState(state))
        t.set("blockentity", if (blockEntity != null) LuaBlockEntity(blockEntity) else LuaValue.NIL)
        invokeNotify(callbacks, t)
    }

    fun onBreakBlockCancel(level: Level, player: Player, pos: BlockPos, state: BlockState, blockEntity: BlockEntity?) {
        val callbacks = synchronized(callbacksLock) { breakBlockCancelCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return

        val t = baseEventTable(player, level, null)
        t.set("blockpos", LuaBlockPos(pos))
        t.set("blockstate", LuaBlockState(state))
        t.set("blockentity", if (blockEntity != null) LuaBlockEntity(blockEntity) else LuaValue.NIL)
        invokeNotify(callbacks, t)
    }

    fun onAttackEntity(player: Player, level: Level, hand: InteractionHand, target: Entity, hit: EntityHitResult?): Boolean {
        val callbacks = synchronized(callbacksLock) { attackEntityCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return true

        val t = baseEventTable(player, level, hand)
        t.set("entity", LuaEntity(target))
        if (hit != null) t.set("hit_pos", LuaVector3d(hit.location))
        return invokeCancellable(callbacks, t)
    }

    fun onUseEntity(player: Player, level: Level, hand: InteractionHand, target: Entity, hit: EntityHitResult?): Boolean {
        val callbacks = synchronized(callbacksLock) { useEntityCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return true

        val t = baseEventTable(player, level, hand)
        t.set("entity", LuaEntity(target))
        if (hit != null) t.set("hit_pos", LuaVector3d(hit.location))
        return invokeCancellable(callbacks, t)
    }

    fun onUseItem(player: Player, level: Level, hand: InteractionHand): Boolean {
        val callbacks = synchronized(callbacksLock) { useItemCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return true

        val t = baseEventTable(player, level, hand)
        val stack = player.getItemInHand(hand)
        t.set("item", if (stack.isEmpty) LuaValue.NIL else LuaItemStack(stack))
        return invokeCancellable(callbacks, t)
    }

    fun onUseItemOn(context: UseOnContext): Boolean {
        val callbacks = synchronized(callbacksLock) { useItemOnCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return true

        val stack = context.itemInHand
        val t = baseEventTable(context.player, context.level, context.hand)
        t.set("item", if (stack.isEmpty) LuaValue.NIL else LuaItemStack(stack))
        t.set("blockpos", LuaBlockPos(context.clickedPos))
        t.set("direction", LuaDirection(context.clickedFace))
        return invokeCancellable(callbacks, t)
    }

    fun onPickItemFromBlock(player: ServerPlayer, pos: BlockPos, state: BlockState, includeData: Boolean): ItemStack? {
        val callbacks = synchronized(callbacksLock) { pickItemFromBlockCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return null

        val t = baseEventTable(player, null, null)
        t.set("blockpos", LuaBlockPos(pos))
        t.set("blockstate", LuaBlockState(state))
        t.set("include_data", LuaValue.valueOf(includeData))

        var override: ItemStack? = null
        for (callback in callbacks) {
            try {
                val res = callback.call(t)
                if (override == null && res.isItem()) override = res.toItem()
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in pick item callback in ${scriptName}", e)
            }
        }
        return override
    }

    fun onPickItemFromEntity(player: ServerPlayer, target: Entity, includeData: Boolean): ItemStack? {
        val callbacks = synchronized(callbacksLock) { pickItemFromEntityCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return null

        val t = baseEventTable(player, null, null)
        t.set("entity", LuaEntity(target))
        t.set("include_data", LuaValue.valueOf(includeData))

        var override: ItemStack? = null
        for (callback in callbacks) {
            try {
                val res = callback.call(t)
                if (override == null && res.isItem()) override = res.toItem()
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in pick item callback in ${scriptName}", e)
            }
        }
        return override
    }

    fun onMessageDecoratorContent(sender: com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity?, message: Component, messageComponent: com.nekiplay.neoscripts.common.features.lua.objects.datatypes.text.LuaComponent): Component? {
        val callbacks = synchronized(callbacksLock) { messageDecoratorContentCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return null

        val t = LuaValue.tableOf()
        t.set("sender", sender)
        t.set("message", messageComponent)

        var result: Component? = null
        for (callback in callbacks) {
            try {
                val res = callback.call(t)
                result = luaValueToComponent(res) ?: result
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in message decorator content callback in ${scriptName}", e)
            }
        }
        return result
    }

    fun onMessageDecoratorStyling(sender: com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity?, message: Component, messageComponent: com.nekiplay.neoscripts.common.features.lua.objects.datatypes.text.LuaComponent): Component? {
        val callbacks = synchronized(callbacksLock) { messageDecoratorStylingCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return null

        val t = LuaValue.tableOf()
        t.set("sender", sender)
        t.set("message", messageComponent)

        var result: Component? = null
        for (callback in callbacks) {
            try {
                val res = callback.call(t)
                result = luaValueToComponent(res) ?: result
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in message decorator styling callback in ${scriptName}", e)
            }
        }
        return result
    }

    fun onAllowChatMessage(message: PlayerChatMessage, sender: com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity, messageComponent: com.nekiplay.neoscripts.common.features.lua.objects.datatypes.text.LuaComponent, boundChatType: ChatType.Bound): Boolean {
        val callbacks = synchronized(callbacksLock) { allowChatMessageCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return true

        val t = LuaValue.tableOf()
        t.set("player", sender)
        t.set("message", messageComponent)
        t.set("chat_message", messageComponent)
        t.set("bound_chat_type", boundChatType.toString())

        var allow = true
        for (callback in callbacks) {
            try {
                val res = callback.call(t)
                if (res.cancelled()) {
                    allow = false
                }
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in allow chat message callback in ${scriptName}", e)
            }
        }
        return allow
    }

    fun onAllowGameMessage(server: MinecraftServer, messageComponent: com.nekiplay.neoscripts.common.features.lua.objects.datatypes.text.LuaComponent, overlay: Boolean): Boolean {
        val callbacks = synchronized(callbacksLock) { allowGameMessageCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return true

        val t = LuaValue.tableOf()
        t.set("server", LuaServer(server, this@LuaServerScript))
        t.set("message", messageComponent)
        t.set("overlay", LuaValue.valueOf(overlay))

        var allow = true
        for (callback in callbacks) {
            try {
                val res = callback.call(t)
                if (res.cancelled()) {
                    allow = false
                }
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in allow game message callback in ${scriptName}", e)
            }
        }
        return allow
    }

    fun onAllowCommandMessage(message: PlayerChatMessage, source: com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity?, messageComponent: com.nekiplay.neoscripts.common.features.lua.objects.datatypes.text.LuaComponent, boundChatType: ChatType.Bound): Boolean {
        val callbacks = synchronized(callbacksLock) { allowCommandMessageCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return true

        val t = LuaValue.tableOf()
        t.set("source", source)
        t.set("message", messageComponent)
        t.set("chat_message", messageComponent)
        t.set("bound_chat_type", boundChatType.toString())

        var allow = true
        for (callback in callbacks) {
            try {
                val res = callback.call(t)
                if (res.cancelled()) {
                    allow = false
                }
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in allow command message callback in ${scriptName}", e)
            }
        }
        return allow
    }

    fun onChatMessage(message: PlayerChatMessage, sender: com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity, messageComponent: com.nekiplay.neoscripts.common.features.lua.objects.datatypes.text.LuaComponent, boundChatType: ChatType.Bound) {
        val callbacks = synchronized(callbacksLock) { chatMessageCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return

        val t = LuaValue.tableOf()
        t.set("player", sender)
        t.set("message", messageComponent)
        t.set("chat_message", messageComponent)
        t.set("bound_chat_type", boundChatType.toString())

        for (callback in callbacks) {
            try {
                callback.call(t)
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in chat message callback in ${scriptName}", e)
            }
        }
    }

    fun onGameMessage(server: MinecraftServer, messageComponent: com.nekiplay.neoscripts.common.features.lua.objects.datatypes.text.LuaComponent, overlay: Boolean) {
        val callbacks = synchronized(callbacksLock) { gameMessageCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return

        val t = LuaValue.tableOf()
        t.set("server", LuaServer(server, this@LuaServerScript))
        t.set("message", messageComponent)
        t.set("overlay", LuaValue.valueOf(overlay))

        for (callback in callbacks) {
            try {
                callback.call(t)
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in game message callback in ${scriptName}", e)
            }
        }
    }

    fun onCommandMessage(message: PlayerChatMessage, source: com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity?, messageComponent: com.nekiplay.neoscripts.common.features.lua.objects.datatypes.text.LuaComponent, boundChatType: ChatType.Bound) {
        val callbacks = synchronized(callbacksLock) { commandMessageCallbacks.toTypedArray() }
        if (callbacks.isEmpty()) return

        val t = LuaValue.tableOf()
        t.set("source", source)
        t.set("message", messageComponent)
        t.set("chat_message", messageComponent)
        t.set("bound_chat_type", boundChatType.toString())

        for (callback in callbacks) {
            try {
                callback.call(t)
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in command message callback in ${scriptName}", e)
            }
        }
    }

    override fun cleanup() {
        scriptUnloadCallbacks.forEach { callback ->
            try {
                callback.call()
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in script unload callback in ${scriptName}", e)
            }
        }

        server?.let { srv ->
            srv.execute {
                ServerScriptCommands.clear(this@LuaServerScript)
                ScriptRequests.clear(this@LuaServerScript)
                ServerResourcePacks.clear(this@LuaServerScript)
                ServerSigns.clear(this@LuaServerScript)
                ServerBooks.clear(this@LuaServerScript)
                for (player in srv.playerList.players.toList()) {
                    if ((player.containerMenu as? ScriptWindow)?.owner === this@LuaServerScript) player.closeContainer()
                }
            }
        }

        synchronized(callbacksLock) {
            scriptUnloadCallbacks.clear()
            attackBlockCallbacks.clear()
            useBlockCallbacks.clear()
            useItemOnBlockCallbacks.clear()
            useWithoutItemCallbacks.clear()
            breakBlockBeforeCallbacks.clear()
            breakBlockAfterCallbacks.clear()
            breakBlockCancelCallbacks.clear()
            entityCallbacks.clear()
            playerJoinCallbacks.clear()
            playerLeaveCallbacks.clear()
            clientScriptCallbacks.clear()
            resourcePackCallbacks.clear()
            tools.clear()
            signUpdates.clear()
            inventoryCallbacks.values.forEach { it.clear() }
            attackEntityCallbacks.clear()
            useEntityCallbacks.clear()
            useItemCallbacks.clear()
            useItemOnCallbacks.clear()
            pickItemFromBlockCallbacks.clear()
            pickItemFromEntityCallbacks.clear()
            messageDecoratorContentCallbacks.clear()
            messageDecoratorStylingCallbacks.clear()
            allowChatMessageCallbacks.clear()
            allowGameMessageCallbacks.clear()
            allowCommandMessageCallbacks.clear()
            chatMessageCallbacks.clear()
            gameMessageCallbacks.clear()
            commandMessageCallbacks.clear()
            customPacketCallbacks.clear()
        }

        scriptGlobals = null
    }
}
