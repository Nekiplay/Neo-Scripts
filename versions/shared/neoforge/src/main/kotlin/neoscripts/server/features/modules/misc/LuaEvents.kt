package com.nekiplay.neoscripts.server.features.modules.misc

import com.nekiplay.neoscripts.server.features.lua.ServerSigns
import net.minecraft.world.phys.Vec3
import com.nekiplay.neoscripts.common.features.lua.EntityStateTracker
import com.nekiplay.neoscripts.ServerMain
import com.nekiplay.neoscripts.server.features.lua.LuaServerScript
import com.nekiplay.neoscripts.server.features.lua.objects.ServerWorldObject
import com.nekiplay.neoscripts.server.features.modules.ServerModule
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.text.LuaComponent
import com.nekiplay.neoscripts.common.mixins.entity.EntityAccessor
import com.nekiplay.neoscripts.common.mixins.entity.ServerPlayerAccessor
import com.nekiplay.neoscripts.common.network.NeoLuaC2SPayload
import com.nekiplay.neoscripts.common.network.NeoLuaS2CPayload
import com.nekiplay.neoscripts.common.network.LuaPacketRouter
import net.minecraft.network.chat.Component
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.event.ServerChatEvent
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent
import net.neoforged.neoforge.event.entity.player.PlayerEvent
import net.neoforged.neoforge.event.entity.player.UseItemOnBlockEvent
import net.neoforged.neoforge.event.level.BlockDropsEvent
import net.neoforged.neoforge.event.level.block.BreakBlockEvent
import net.neoforged.neoforge.event.server.ServerStoppingEvent
import net.neoforged.neoforge.event.tick.LevelTickEvent
import net.neoforged.neoforge.event.tick.ServerTickEvent
import net.minecraft.server.MinecraftServer as McServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.core.Direction
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack

object LuaEvents : ServerModule() {
    private val entityTracker = EntityStateTracker()

    private fun playerConnection(player: ServerPlayer, joined: Boolean) {
        for (script in ServerMain.LUA_MANAGER?.scripts?.values?.toList().orEmpty()) {
            if (script is LuaServerScript) script.playerConnection(player, joined)
        }
    }

    @JvmStatic
    fun allowPlayerMove(player: ServerPlayer, from: Vec3, to: Vec3): Boolean {
        val scripts = ServerMain.LUA_MANAGER?.scripts?.values ?: return true
        var allow = true
        for (script in scripts) {
            if (script is LuaServerScript && !script.entityCallbacks.allowMove(player, from, to)) allow = false
        }
        if (allow) entityTracker.notePlayerTarget(player, to)
        return allow
    }



    override fun init() {
        registerTickEvents()
        registerLifecycleEvents()
        registerInteractionEvents()
        registerMessageEvents()
        registerPacketEvents()
    }

    private fun registerTickEvents() {
        NeoForge.EVENT_BUS.addListener { _: ServerTickEvent.Pre ->
            ServerMain.LUA_MANAGER?.scripts?.values?.forEach { script ->
                if (script is LuaServerScript) {
                    script.onServerTickPre()
                }
            }
        }
        NeoForge.EVENT_BUS.addListener { event: ServerTickEvent.Post ->
            val server = event.server
            ServerSigns.tick()
            com.nekiplay.neoscripts.server.features.lua.ServerBooks.tick()
            val subscribers = ServerMain.LUA_MANAGER?.scripts?.values?.mapNotNull {
                (it as? LuaServerScript)?.entityCallbacks
            }.orEmpty()
            com.nekiplay.neoscripts.server.features.lua.ScriptRequests.tick()
            entityTracker.tick(subscribers) { server.allLevels.flatMap { it.allEntities } }
            ServerMain.LUA_MANAGER?.scripts?.values?.forEach { script ->
                if (script is LuaServerScript) {
                    script.onServerTick()
                }
            }
        }

        NeoForge.EVENT_BUS.addListener { event: LevelTickEvent.Pre ->
            val level = event.level as? ServerLevel ?: return@addListener
            val obj = ServerWorldObject(level)
            ServerMain.LUA_MANAGER?.scripts?.values?.forEach { script ->
                if (script is LuaServerScript) {
                    script.onServerWorldTickPre(obj)
                }
            }
        }
        NeoForge.EVENT_BUS.addListener { event: LevelTickEvent.Post ->
            val level = event.level as? ServerLevel ?: return@addListener
            val obj = ServerWorldObject(level)
            ServerMain.LUA_MANAGER?.scripts?.values?.forEach { script ->
                if (script is LuaServerScript) {
                    script.onServerWorldTick(obj)
                }
            }
        }
    }

    /**
     * SERVER_STOPPING срабатывает при выключении сервера до выгрузки миров:
     * все уровни ещё загружены и доступны скриптам.
     */
    private fun registerLifecycleEvents() {
        NeoForge.EVENT_BUS.addListener { event: PlayerEvent.PlayerLoggedInEvent ->
            (event.entity as? ServerPlayer)?.let { playerConnection(it, true) }
        }
        NeoForge.EVENT_BUS.addListener { event: PlayerEvent.PlayerLoggedOutEvent ->
            (event.entity as? ServerPlayer)?.let { playerConnection(it, false) }
        }
        NeoForge.EVENT_BUS.addListener { event: ServerStoppingEvent ->
            ServerSigns.clear()
            entityTracker.clear()
            for (level in event.server.allLevels) {
                val obj = ServerWorldObject(level)
                ServerMain.LUA_MANAGER?.scripts?.values?.forEach { script ->
                    if (script is LuaServerScript) {
                        script.onServerStopping(obj)
                    }
                }
            }
        }
    }

    /**
     * Вызывается из ServerMain на первом тике после старта: сервер полностью
     * запущен, все измерения загружены, автозагрузка выполнена.
     * worldLoaded диспатчится здесь для каждого измерения — события загрузки
     * миров до этого момента недоступны (скрипты ещё не загружены).
     */
    fun dispatchServerStarted(server: McServer) {
        dispatchNotify({ it.hasServerStartedCallbacks }, { it.onServerStarted() })
        for (level in server.allLevels) {
            dispatchWorldLoaded(level)
        }
    }

    private fun dispatchWorldLoaded(level: ServerLevel) {
        val obj = ServerWorldObject(level)
        dispatchNotify({ it.hasWorldLoadedCallbacks }, { it.onWorldLoaded(obj) })
    }

    // ═══ Хелперы диспетчеризации ═══

    /**
     * Возвращает false только если событие используется скриптом
     * и хотя бы один колбэк вернул false. Иначе - true (пропуск по умолчанию).
     */
    private inline fun dispatchCancellable(
        has: (LuaServerScript) -> Boolean,
        fire: (LuaServerScript) -> Boolean
    ): Boolean {
        val scripts = ServerMain.LUA_MANAGER?.getLoadedScripts() ?: return true

        var allow = true
        for (script in scripts) {
            if (script !is LuaServerScript || !has(script)) continue
            try {
                if (!fire(script)) allow = false
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in server event callback in ${script.scriptName}", e)
            }
        }
        return allow
    }

    private fun dispatchResult(allow: Boolean): InteractionResult =
        if (allow) InteractionResult.PASS else InteractionResult.FAIL

    /**
     * Для новых BlockEvents/ItemEvents событий: @Nullable контракт.
     * null = проброс дальше к vanilla, не-PASS результат = "обработано".
     * Поэтому отмена - FAIL, а пропуск - именно null.
     */
    private fun dispatchNullable(allow: Boolean): InteractionResult? =
        if (allow) null else InteractionResult.FAIL

    private inline fun dispatchNotify(
        has: (LuaServerScript) -> Boolean,
        fire: (LuaServerScript) -> Unit
    ) {
        val scripts = ServerMain.LUA_MANAGER?.getLoadedScripts() ?: return

        for (script in scripts) {
            if (script !is LuaServerScript || !has(script)) continue
            try {
                fire(script)
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in server event callback in ${script.scriptName}", e)
            }
        }
    }

    private inline fun dispatchPick(
        has: (LuaServerScript) -> Boolean,
        fire: (LuaServerScript) -> ItemStack?
    ): ItemStack? {
        val scripts = ServerMain.LUA_MANAGER?.getLoadedScripts() ?: return null

        var override: ItemStack? = null
        for (script in scripts) {
            if (script !is LuaServerScript || !has(script)) continue
            try {
                val res = fire(script)
                if (override == null) override = res
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in server event callback in ${script.scriptName}", e)
            }
        }
        return override
    }

    // ═══ Interaction events ═══

    private fun registerInteractionEvents() {
        // Общие fabric-ивенты стреляют и на клиенте, и на сервере.
        // Клиентские вызовы (ClientLevel) фильтруются проверкой level is ServerLevel:
        // в одиночке интегрированный сервер передаст ServerLevel и событие сработает,
        // а на клиентской стороне вернется PASS без диспетчеризации.

        NeoForge.EVENT_BUS.addListener { event: PlayerInteractEvent.LeftClickBlock ->
            val level = event.level
            if (level !is ServerLevel) return@addListener
            if (!dispatchCancellable({ it.hasAttackBlockCallbacks }, { it.onAttackBlock(event.entity, level, event.hand, event.pos, event.face ?: Direction.UP) })) {
                event.isCanceled = true
            }
        }

        NeoForge.EVENT_BUS.addListener { event: PlayerInteractEvent.RightClickBlock ->
            val level = event.level
            if (level !is ServerLevel) return@addListener
            if (!dispatchCancellable({ it.hasUseBlockCallbacks }, { it.onUseBlock(event.entity, level, event.hand, event.hitVec) })) {
                event.isCanceled = true
                event.cancellationResult = InteractionResult.FAIL
            }
        }

        NeoForge.EVENT_BUS.addListener { event: UseItemOnBlockEvent ->
            val level = event.level
            if (level !is ServerLevel) return@addListener
            val stack = event.itemStack
            val player = event.player ?: return@addListener
            val state = level.getBlockState(event.pos)
            if (!dispatchCancellable({ it.hasUseItemOnBlockCallbacks }, { it.onUseItemOnBlock(stack, state, level, event.pos, player, event.hand) })) {
                event.cancelWithResult(InteractionResult.FAIL)
            }
            if (!dispatchCancellable({ it.hasUseItemOnCallbacks }, { it.onUseItemOn(event.useOnContext) })) {
                event.cancelWithResult(InteractionResult.FAIL)
            }
        }

        NeoForge.EVENT_BUS.addListener { event: PlayerInteractEvent.RightClickBlock ->
            val level = event.level
            if (level !is ServerLevel) return@addListener
            if (!event.itemStack.isEmpty) return@addListener
            val state = level.getBlockState(event.pos)
            if (!dispatchCancellable({ it.hasUseWithoutItemCallbacks }, { it.onUseWithoutItem(state, level, event.pos, event.entity) })) {
                event.isCanceled = true
                event.cancellationResult = InteractionResult.FAIL
            }
        }

        NeoForge.EVENT_BUS.addListener { event: BreakBlockEvent ->
            val level = event.level
            if (level !is ServerLevel) return@addListener
            val blockEntity = level.getBlockEntity(event.pos)
            if (!dispatchCancellable({ it.hasBreakBlockBeforeCallbacks }, { it.onBreakBlockBefore(level, event.player, event.pos, event.state, blockEntity) })) {
                event.isCanceled = true
            }
        }

        NeoForge.EVENT_BUS.addListener { event: BlockDropsEvent ->
            val level = event.level
            val player = event.breaker as? Player ?: return@addListener
            val state = level.getBlockState(event.pos)
            dispatchNotify({ it.hasBreakBlockAfterCallbacks }, { it.onBreakBlockAfter(level, player, event.pos, state, event.blockEntity) })
        }

        NeoForge.EVENT_BUS.addListener { event: AttackEntityEvent ->
            val level = event.entity.level()
            if (level !is ServerLevel) return@addListener
            if (!dispatchCancellable({ it.hasAttackEntityCallbacks }, { it.onAttackEntity(event.entity, level, InteractionHand.MAIN_HAND, event.target, null) })) {
                event.isCanceled = true
            }
        }

        NeoForge.EVENT_BUS.addListener { event: PlayerInteractEvent.EntityInteract ->
            val level = event.level
            if (level !is ServerLevel) return@addListener
            if (!dispatchCancellable({ it.hasUseEntityCallbacks }, { it.onUseEntity(event.entity, level, event.hand, event.target, null) })) {
                event.isCanceled = true
                event.cancellationResult = InteractionResult.FAIL
            }
        }

        NeoForge.EVENT_BUS.addListener { event: PlayerInteractEvent.RightClickItem ->
            val level = event.level
            if (level !is ServerLevel) return@addListener
            if (!dispatchCancellable({ it.hasUseItemCallbacks }, { it.onUseItem(event.entity, level, event.hand) })) {
                event.isCanceled = true
                event.cancellationResult = InteractionResult.FAIL
            }
        }
    }

    private fun registerMessageEvents() {
        // NeoForge не даёт тех же фаз декорации, что Fabric, поэтому используем
    // ServerChatEvent: он позволяет изменить Component и отменить отправку.
        NeoForge.EVENT_BUS.addListener { event: ServerChatEvent ->
            val scripts = ServerMain.LUA_MANAGER?.getLoadedScripts() ?: return@addListener

            val senderEntity = LuaEntity(event.player)
            var result: Component = event.message

            for (script in scripts) {
                if (script !is LuaServerScript) continue
                if (!script.hasMessageDecoratorContentCallbacks) continue
                try {
                    val res = script.onMessageDecoratorContent(senderEntity, result, LuaComponent(result))
                    if (res != null) result = res
                } catch (e: Exception) {
                    ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in message decorator content callback in ${script.scriptName}", e)
                }
            }

            for (script in scripts) {
                if (script !is LuaServerScript) continue
                if (!script.hasMessageDecoratorStylingCallbacks) continue
                try {
                    val res = script.onMessageDecoratorStyling(senderEntity, result, LuaComponent(result))
                    if (res != null) result = res
                } catch (e: Exception) {
                    ServerMain.LOGGER?.error("${ServerMain.LOG_PREFIX}Error in message decorator styling callback in ${script.scriptName}", e)
                }
            }

            event.message = result
        }
    }

    @Volatile private var packetEventsRegistered = false
    private fun registerPacketEvents() {
        if (packetEventsRegistered) return
        packetEventsRegistered = true
        // Payload-типы и транспорт регистрируются в NeoNetwork (общий mod-bus),
        // здесь только диспетчеризация входящих C2S-сообщений в Lua-скрипты.
        LuaPacketRouter.serverHandler = handler@{ player, channel, json ->
            if (channel == com.nekiplay.neoscripts.server.features.lua.ScriptRequests.CHANNEL) {
                com.nekiplay.neoscripts.server.features.lua.ScriptRequests.receive(player, json)
                return@handler
            }
            if (channel == com.nekiplay.neoscripts.common.features.lua.Books.CHANNEL) {
                com.nekiplay.neoscripts.server.features.lua.ServerBooks.receive(player, json)
                return@handler
            }
            ServerMain.LUA_MANAGER?.scripts?.values?.forEach { script ->
                if (script is LuaServerScript && script.hasCustomPacketCallbacks) {
                    try {
                        script.onCustomPacket(channel, json, player)
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }


    override fun get_name(): String {
        return "Lua_Events";
    }
}
