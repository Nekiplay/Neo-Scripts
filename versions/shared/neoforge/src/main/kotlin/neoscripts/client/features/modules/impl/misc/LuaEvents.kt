package com.nekiplay.neoscripts.client.features.modules.impl.misc

import com.nekiplay.neoscripts.ClientMain.LUA_MANAGER
import com.nekiplay.neoscripts.ClientMain.mcSafe as mc
import com.nekiplay.neoscripts.client.events.KeyEvent
import com.nekiplay.neoscripts.client.events.MouseButtonEvent
import com.nekiplay.neoscripts.client.events.PacketEvent
import com.nekiplay.neoscripts.client.events.main.Callback
import com.nekiplay.neoscripts.client.events.player.AddItemInventoryEvent
import com.nekiplay.neoscripts.client.features.lua.ClientEntityEvents
import com.nekiplay.neoscripts.client.features.lua.LuaClientScript
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaBlockState
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaBlockPos
import com.nekiplay.neoscripts.client.features.lua.objects.render.WorldRendererObject
import com.nekiplay.neoscripts.client.features.modules.ClientModule
import com.nekiplay.neoscripts.client.sugar.getFormattedString
import com.nekiplay.neoscripts.client.sugar.getJsonString
import com.nekiplay.neoscripts.client.utils.aiming.SentRotation
import com.nekiplay.neoscripts.client.utils.render.LevelRenderExtractionCallback
import com.nekiplay.neoscripts.client.utils.render.primitive.PrimitiveCollector
import com.nekiplay.neoscripts.client.utils.scheduler.MessageScheduler
import com.nekiplay.neoscripts.client.utils.scheduler.Scheduler
import com.nekiplay.neoscripts.common.network.NeoLuaS2CPayload
import com.nekiplay.neoscripts.common.network.LuaPacketRouter
import net.neoforged.neoforge.client.event.ClientChatEvent
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent
import net.neoforged.neoforge.client.event.ClientTickEvent
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent
import net.neoforged.neoforge.event.level.ChunkEvent
import net.neoforged.neoforge.event.level.LevelEvent
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket
import net.minecraft.network.protocol.game.ClientboundSetTimePacket
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Relative
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.Level
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.HitResult
import org.luaj.vm2.LuaValue


object LuaEvents : ClientModule() {
    @JvmStatic
    fun onCharTyped(text: String): Boolean {
        var allow = true
        LUA_MANAGER?.scripts?.values?.toList()?.forEach { script ->
            if (script is LuaClientScript && !script.onCharTyped(text)) allow = false
        }
        return allow
    }


    @Callback
    fun onSendPacket(event : PacketEvent.Send) {
        val allow = when (event.packet) {
            is ServerboundMovePlayerPacket -> {
                val packet = event.packet as ServerboundMovePlayerPacket
                var allowed = true
                LUA_MANAGER?.scripts?.values?.forEach { script ->
                    if (script is LuaClientScript)
                    if (!script.onPlayerSendMovement(
                            packet.hasPosition(),
                            packet.getX(0.0),
                            packet.getY(0.0),
                            packet.getZ(0.0),
                            packet.hasPosition(),
                            packet.getYRot(0f),
                            packet.getXRot(0f),
                            packet.isOnGround
                        )) {
                        allowed = false
                    }
                }
                allowed
            }
            else -> true
        }
        if (!allow) event.cancelled = true
    }

    @Callback
    fun onRecivePacket(event : PacketEvent.Receive) {
        when (event.packet) {
            is ClientboundLevelParticlesPacket -> {
                val packet = event.packet as ClientboundLevelParticlesPacket

                LUA_MANAGER?.scripts?.values?.forEach { script ->
                    if (script is LuaClientScript)
                    script.onSpawnParticleEvent(
                        BuiltInRegistries.PARTICLE_TYPE.getId(packet.particle.type),
                        packet.x,
                        packet.y,
                        packet.z,
                        packet.xDist,
                        packet.yDist,
                        packet.zDist,
                        // #if MC_26_2
                        packet.maxSpeed,
                        // #else
                        //| packet.xMaxSpeed(),
                        // #endif
                        packet.count
                    )
                }
            }

            is ClientboundSetTimePacket -> {
                val packet = event.packet as ClientboundSetTimePacket

                LUA_MANAGER?.scripts?.values?.forEach { script ->
                    if (script is LuaClientScript)
                    script.onServerSideSetTimeEvent(packet.gameTime, packet.gameTime)
                }
            }

            is ClientboundSoundPacket -> {
                val packet = event.packet as ClientboundSoundPacket

                LUA_MANAGER?.scripts?.values?.forEach { script ->
                    if (script is LuaClientScript)
                    script.onSoundPlay(packet.sound, packet.x, packet.y, packet.z, packet.pitch.toDouble(), packet.volume.toDouble())
                }
            }
        }
        val allow = when (val packet = event.packet) {
            is ClientboundBlockUpdatePacket -> {
                var allowedBlockUpdate = true
                val packet = event.packet as ClientboundBlockUpdatePacket

                val table = LuaValue.tableOf()

                table.set("position", LuaBlockPos(packet.pos))
                val oldState = mc.level?.getBlockState(packet.pos)
                if (oldState != null) {
                    table.set("old", LuaBlockState(oldState))
                }
                if (packet.blockState != null) {
                    table.set("new", LuaBlockState(packet.blockState))
                }

                LUA_MANAGER?.scripts?.values?.forEach { script ->
                    if (script is LuaClientScript)
                    if (!script.onBlockUpdateEvent(table)) {
                        allowedBlockUpdate = false
                    }
                }

                allowedBlockUpdate
            }

            is ClientboundSetTitleTextPacket -> {
                var allowed = true
                val packet = event.packet as ClientboundSetTitleTextPacket

                LUA_MANAGER?.scripts?.values?.forEach { script ->
                    if (script is LuaClientScript)
                    if (!script.onTitle(packet.text.getFormattedString(), false)) {
                        allowed = false
                    }
                }

                allowed
            }

            is ClientboundSetActionBarTextPacket -> {
                var allowed = true
                val packet = event.packet as ClientboundSetActionBarTextPacket

                LUA_MANAGER?.scripts?.values?.forEach { script ->
                    if (script is LuaClientScript)
                    if (!script.onActionBar(packet.text.getFormattedString())) {
                        allowed = false
                    }
                }

                allowed
            }

            is ClientboundSetSubtitleTextPacket -> {
                var allowed = true
                val packet = event.packet as ClientboundSetSubtitleTextPacket

                LUA_MANAGER?.scripts?.values?.forEach { script ->
                    if (script is LuaClientScript)
                    if (!script.onTitle(packet.text.getFormattedString(), true)) {
                        allowed = false
                    }
                }

                allowed
            }

            is ClientboundPlayerPositionPacket -> {
                var rotationAllowed = true
                var teleportAllowed = true

                val player = mc.player

                val correction = player?.let {
                    SentRotation.current(it).correction(
                        packet.change.yRot(), packet.change.xRot(),
                        Relative.Y_ROT in packet.relatives(), Relative.X_ROT in packet.relatives()
                    )
                }

                val targetX = if (player != null && packet.relatives().contains(Relative.X)) {
                    player.x + packet.change.position.x
                } else {
                    packet.change.position.x
                }

                val targetY = if (player != null && packet.relatives().contains(Relative.Y)) {
                    player.y + packet.change.position.y
                } else {
                    packet.change.position.y
                }

                val targetZ = if (player != null && packet.relatives().contains(Relative.Z)) {
                    player.z + packet.change.position.z
                } else {
                    packet.change.position.z
                }

                val positionChanged = player == null || targetX != player.x || targetY != player.y || targetZ != player.z

                LUA_MANAGER?.scripts?.values?.forEach { script ->
                    if (correction != null) {
                        // Передаем целевой поворот, который пытается установить сервер
                        if (script is LuaClientScript)
                        if (!script.onServerSideRotationEvent(correction.yaw, correction.pitch)) {
                            rotationAllowed = false
                        }
                    }
                    if (positionChanged) {
                        if (script is LuaClientScript)
                        if (!script.onServerSideTeleportEvent(targetX, targetY, targetZ)) {
                            teleportAllowed = false
                        }
                    }
                }

                rotationAllowed && teleportAllowed
            }

            else -> true
        }

        if (!allow) event.cancelled = true
    }


    override fun init() {
        // PayloadTypeRegistry для S2C/C2S регистрируется только в server/.../LuaEvents.kt
        // (ServerMain как ModInitializer выполняется и на физическом клиенте, и на интегрированном сервере,
        // поэтому его регистрация покрывает обе стороны — дубль в Client не нужен и давал 4x вызовов в одиночке)
        registerPacketReceiver()
        NeoForge.EVENT_BUS.addListener { _: ClientTickEvent.Post ->
            com.nekiplay.neoscripts.client.features.lua.ClientScriptRequests.tick()
            ClientEntityEvents.tick()
                LUA_MANAGER?.scripts?.values?.forEach { script ->
                    try {
                        if (script is LuaClientScript)
                        script.onClientTick()
                    } catch (e: Exception) {
                        // Обработка ошибок
                    }
                }
        }

        NeoForge.EVENT_BUS.addListener { _: ClientTickEvent.Pre ->
            LUA_MANAGER?.scripts?.values?.forEach { script ->
                try {
                    if (script is LuaClientScript)
                    script.onClientTickPre()
                } catch (e: Exception) {
                    // Обработка ошибок
                }
            }
            try {
                Scheduler.INSTANCE.tick();
                MessageScheduler.INSTANCE.tick();
            }
            catch (e: Exception) {

            }
        }

        LevelRenderExtractionCallback.EVENT.register({ context: PrimitiveCollector? ->
            com.nekiplay.neoscripts.client.utils.render.WorldShaders.beginFrame()
            val scripts = LUA_MANAGER?.scripts?.values
            if (scripts == null || !scripts.any { it is LuaClientScript && it.hasWorldRenderCallbacks() }) return@register

            val renderContext = WorldRendererObject(context)
            scripts.forEach { script ->
                try {
                    if (script is LuaClientScript)
                    script.onRenderTick(renderContext)
                } catch (e: Exception) {
                    // Обработка ошибок
                }
            }
        })

        KeyEvent.EVENT.register(KeyEvent.KeyCallback { keyEvent ->
            var allow = true
            LUA_MANAGER?.scripts?.values?.forEach { script ->
                try {
                    if (script is LuaClientScript)
                    // #if MC_26_2
                    if (!script.onKeyEvent(keyEvent.key, keyEvent.action)) {
                    // #else
                    //| if (!script.onKeyEvent(com.nekiplay.neoscripts.client.utils.LuaInput.key(keyEvent.key), keyEvent.action)) {
                    // #endif
                        allow = false
                    }
                } catch (e: Exception) {
                    // Обработка ошибок
                }
            }
            if (allow) {
                InteractionResult.PASS
            } else {
                InteractionResult.FAIL
            }
        })

        MouseButtonEvent.EVENT.register(MouseButtonEvent.KeyCallback { mouseButtonEvent ->
            var allow = true
            LUA_MANAGER?.scripts?.values?.forEach { script ->
                try {
                    if (script is LuaClientScript)
                    if (!script.onKeyEvent(mouseButtonEvent.button, mouseButtonEvent.action)) {
                        allow = false
                    }
                } catch (e: Exception) {
                    // Обработка ошибок
                }
            }
            if (allow) {
                InteractionResult.PASS
            } else {
                InteractionResult.FAIL
            }
        })

        NeoForge.EVENT_BUS.addListener { event: PlayerInteractEvent.RightClickBlock ->
            var allow = true
            LUA_MANAGER?.scripts?.values?.forEach { script ->
                try {
                    if (script is LuaClientScript)
                    if (!script.onUseBlock(event.pos, event.hand)) {
                        allow = false
                    }
                } catch (e: Exception) {
                    // Обработка ошибок
                }
            }
            if (!allow) {
                event.isCanceled = true
                event.cancellationResult = InteractionResult.FAIL
            }
        }

        NeoForge.EVENT_BUS.addListener { event: PlayerInteractEvent.LeftClickBlock ->
            var allow = true

            LUA_MANAGER?.scripts?.values?.forEach { script ->
                try {
                    if (script is LuaClientScript)
                    if (!script.onAttackBlock(event.pos, event.face ?: Direction.UP, event.hand)) {
                        allow = false
                    }
                } catch (e: Exception) {
                    // Обработка ошибок
                }
            }

            if (!allow) {
                event.isCanceled = true
            }
        }

        NeoForge.EVENT_BUS.addListener { event: AttackEntityEvent ->
            var allow = true

            LUA_MANAGER?.scripts?.values?.forEach { script ->
                try {
                    if (script is LuaClientScript)
                    if (!script.onAttackEntity(InteractionHand.MAIN_HAND, event.target, null)) {
                        allow = false
                    }
                } catch (e: Exception) {
                    // Обработка ошибок
                }
            }

            if (!allow) {
                event.isCanceled = true
            }
        }

        NeoForge.EVENT_BUS.addListener { event: PlayerInteractEvent.EntityInteract ->
            var allow = true

            LUA_MANAGER?.scripts?.values?.forEach { script ->
                try {
                    if (script is LuaClientScript)
                    if (!script.onUseEntity(event.hand, event.target, null)) {
                        allow = false
                    }
                } catch (e: Exception) {
                    // Обработка ошибок
                }
            }

            if (!allow) {
                event.isCanceled = true
                event.cancellationResult = InteractionResult.FAIL
            }
        }

        NeoForge.EVENT_BUS.addListener { event: ClientChatReceivedEvent ->
            var allow = true
            val text = event.message
            val overlay = event.boundChatType?.chatType?.unwrapKey()
                ?.map { it.identifier().path == "game_info" }
                ?.orElse(false) ?: false
            LUA_MANAGER?.scripts?.values?.forEach { script ->
                try {
                    if (script is LuaClientScript)
                    if (!script.onChatMessageEvent(text.getFormattedString(), overlay, text.getJsonString())) {
                        allow = false
                    }
                } catch (e: Exception) {
                    // Обработка ошибок
                }
            }
            if (!allow) event.isCanceled = true
        }

        NeoForge.EVENT_BUS.addListener { event: ClientChatEvent ->
            var allow = true
            LUA_MANAGER?.scripts?.values?.forEach { script ->
                try {
                    if (script is LuaClientScript)
                    if (!script.onSendChatMessageEvent(event.message)) {
                        allow = false
                    }
                } catch (e: Exception) {
                    // Обработка ошибок
                }
            }
            if (!allow) event.isCanceled = true
        }

        AddItemInventoryEvent.EVENT.register { event ->
            var allow = true
            LUA_MANAGER?.scripts?.values?.forEach { script ->
                try {
                    if (script is LuaClientScript)
                    if (!script.onInventoryItemAChange(event.slot, event.item)) {
                        allow = false
                    }
                } catch (e: Exception) {
                    // Обработка ошибок
                }
            }

            if (allow) InteractionResult.PASS else InteractionResult.FAIL
        }

        NeoForge.EVENT_BUS.addListener { event: ChunkEvent.Load ->
            val level = event.level
            if (!level.isClientSide) return@addListener
            LUA_MANAGER?.scripts?.values?.forEach { script ->
                try {
                    if (script is LuaClientScript)
                    script.onChunkLoadEvent(event.chunk)
                } catch (e: Exception) {
                    // Обработка ошибок
                }
            }
        }

        NeoForge.EVENT_BUS.addListener { event: ChunkEvent.Unload ->
            val level = event.level
            if (!level.isClientSide) return@addListener
            LUA_MANAGER?.scripts?.values?.forEach { script ->
                try {
                    if (script is LuaClientScript)
                    script.onChunkUnLoadEvent(event.chunk)
                } catch (e: Exception) {
                    // Обработка ошибок
                }
            }
        }

        NeoForge.EVENT_BUS.addListener { event: LevelEvent.Load ->
            if (!event.level.isClientSide) return@addListener
            LUA_MANAGER?.scripts?.values?.forEach { script ->
                try {
                    if (script is LuaClientScript)
                    script.onLevelChangeEvent()
                } catch (e: Exception) {
                    // Обработка ошибок
                }
            }
        }
    }

    @Volatile private var packetReceiverRegistered = false
    private fun registerPacketReceiver() {
        if (packetReceiverRegistered) return
        packetReceiverRegistered = true
        // Payload-тип и транспорт регистрируются в NeoNetwork (общий mod-bus),
        // здесь только диспетчеризация полученных данных в Lua-скрипты.
        LuaPacketRouter.clientHandler = handler@{ channel, json ->
            if (channel == com.nekiplay.neoscripts.server.features.lua.ScriptRequests.CHANNEL) {
                com.nekiplay.neoscripts.client.features.lua.ClientScriptRequests.receive(json)
                return@handler
            }
            if (channel == com.nekiplay.neoscripts.common.features.lua.Books.CHANNEL) {
                com.nekiplay.neoscripts.client.features.lua.ClientBooks.receive(json)
                return@handler
            }
            LUA_MANAGER?.scripts?.values?.forEach { script ->
                if (script is LuaClientScript && script.hasCustomPacketCallbacks) {
                    try { script.onCustomPacket(channel, json) } catch (_: Exception) {}
                }
            }
        }
    }

    override fun get_name(): String {
        return "Lua_Events";
    }
}
