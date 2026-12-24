package com.nekiplay.neoscripts.server.features.lua

import com.nekiplay.neoscripts.common.network.NeoLuaS2CPayload
import net.minecraft.server.level.ServerPlayer
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaValue
import java.util.UUID

object ScriptRequests {
    const val CHANNEL = "neoscripts:script_request_v1"
    private data class Request(val owner: LuaServerScript, val player: ServerPlayer,
                               val started: Long, var payload: NeoLuaS2CPayload?, var result: String? = null)
    private val pending = mutableMapOf<String, Request>()

    fun send(owner: LuaServerScript, player: ServerPlayer, name: String, source: String): LuaValue {
        if (!Regex("[a-zA-Z0-9_.-]{1,48}").matches(name)) throw LuaError("Invalid script name")
        if (source.isBlank() || source.toByteArray().size > 30000 || '\u001b' in source)
            throw LuaError("Expected Lua text up to 30000 UTF-8 bytes")
        if (pending.values.any { it.player.connection === player.connection }) return LuaValue.NIL
        val id = UUID.randomUUID().toString()
        val payload = NeoLuaS2CPayload(CHANNEL, "$id\n$name\n$source")
        pending[id] = Request(owner, player, System.nanoTime(), payload)
        return LuaValue.valueOf(id)
    }

    private fun dispatch(request: Request, elapsed: Long): String? {
        val payload = request.payload ?: return null
        val player = request.player.connection.player
        if (request.owner.server?.playerList?.getPlayer(player.uuid) !== player)
            return if (elapsed < 5_000_000_000L) null else "disconnected"
        return try {
            // Channel negotiation may finish several ticks after JOIN.
            val available = net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player, NeoLuaS2CPayload.TYPE)
            if (!available) return if (elapsed < 5_000_000_000L) null else "unavailable"
            net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, payload)
            request.payload = null
            null
        } catch (e: Exception) {
            com.nekiplay.neoscripts.ServerMain.LOGGER?.error("Failed to send client script request", e)
            "error"
        }
    }

    fun receive(player: ServerPlayer, message: String) {
        val request = pending[message.substringBefore(':')] ?: return
        if (request.player.connection !== player.connection || request.payload != null || request.result != null) return
        val status = message.substringAfter(':')
        if (status in setOf("accepted", "declined", "error", "busy", "timeout")) request.result = status
    }

    fun tick() {
        for ((id, request) in pending.toMap()) {
            val connection = request.player.connection
            val elapsed = System.nanoTime() - request.started
            val result = request.result ?: when {
                !connection.isAcceptingMessages -> "disconnected"
                elapsed >= 70_000_000_000L -> "timeout"
                else -> dispatch(request, elapsed) ?: continue
            }
            if (pending.remove(id, request)) request.owner.clientScriptStatus(connection.player, id, result)
        }
    }

    fun clear(owner: LuaServerScript) {
        pending.values.removeIf { it.owner === owner }
    }
}
