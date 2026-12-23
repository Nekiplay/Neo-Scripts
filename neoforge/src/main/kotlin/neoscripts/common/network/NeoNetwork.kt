package com.nekiplay.neoscripts.common.network

import net.minecraft.server.level.ServerPlayer
import net.neoforged.bus.api.IEventBus
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent

/**
 * Registers the Lua C2S/S2C payload types for NeoForge 26.2.
 *
 * Behavioural handlers are looked up through [LuaPacketRouter] so this common
 * class never has to reference client-only classes on a dedicated server.
 */
object NeoNetwork {
    private const val VERSION = "1"

    @JvmStatic
    fun register(modEventBus: IEventBus) {
        modEventBus.addListener { event: RegisterPayloadHandlersEvent ->
            val registrar = event.registrar(VERSION).optional()

            registrar.playToClient(
                NeoLuaS2CPayload.TYPE,
                NeoLuaS2CPayload.CODEC
            ) { payload, context ->
                context.enqueueWork {
                    LuaPacketRouter.clientHandler?.invoke(payload.channel, payload.json)
                }
            }

            registrar.playToServer(
                NeoLuaC2SPayload.TYPE,
                NeoLuaC2SPayload.CODEC
            ) { payload, context ->
                context.enqueueWork {
                    val player = context.player() as? ServerPlayer ?: return@enqueueWork
                    LuaPacketRouter.serverHandler?.invoke(player, payload.channel, payload.json)
                }
            }
        }
    }
}
