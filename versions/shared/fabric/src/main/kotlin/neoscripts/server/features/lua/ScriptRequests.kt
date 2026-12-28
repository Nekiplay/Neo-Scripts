package com.nekiplay.neoscripts.server.features.lua

import com.nekiplay.neoscripts.common.network.NeoLuaS2CPayload
import com.nekiplay.neoscripts.common.network.hasNeoScripts
import net.minecraft.server.level.ServerPlayer
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaValue
import java.util.UUID

object ScriptRequests {
    const val CHANNEL = "neoscripts:script_request_v1"
    private data class Request(val owner: LuaServerScript, val player: ServerPlayer,
                               val started: Long, var payload: NeoLuaS2CPayload?, val upload: ScriptAssetUpload,
                               var result: String? = null, var ready: Boolean = false)
    private val pending = mutableMapOf<String, Request>()

    fun send(owner: LuaServerScript, player: ServerPlayer, name: String, scripts: LuaValue, assets: LuaValue = LuaValue.NIL): LuaValue {
        if (!Regex("[a-zA-Z0-9_.-]{1,48}").matches(name)) throw LuaError("Invalid script name")
        if (pending.values.any { it.player.connection === player.connection }) return LuaValue.NIL
        val id = UUID.randomUUID().toString()
        val upload = ScriptAssetUpload(assets, scripts = if (scripts.istable()) scripts else LuaValue.NIL)
        val source = upload.manifest ?: scripts.checkjstring().also {
            if (it.isBlank() || it.toByteArray().size > 30000 || '\u001b' in it ||
                it.startsWith(com.nekiplay.neoscripts.common.features.lua.ScriptAssetFiles.BATCH))
                throw LuaError("Expected Lua text up to 30000 UTF-8 bytes")
        }
        upload.prepareCommon(owner)
        val header = if (upload.count == 0) name else "$name|${upload.count}"
        val payload = NeoLuaS2CPayload(CHANNEL, "$id\n$header\n$source")
        pending[id] = Request(owner, player, System.nanoTime(), payload, upload)
        return LuaValue.valueOf(id)
    }

    private fun dispatch(id: String, request: Request, elapsed: Long): String? {
        val payload = request.payload
        if (payload == null && (!request.ready || request.upload.complete)) return null
        val player = request.player.connection.player
        if (request.owner.server?.playerList?.getPlayer(player.uuid) !== player)
            return if (elapsed < 5_000_000_000L) null else "disconnected"
        return try {
            // Channel negotiation may finish several ticks after JOIN.
            val available = hasNeoScripts(player)
            if (!available) return if (elapsed < 5_000_000_000L) null else "unavailable"
            if (payload != null) {
                net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, payload)
            } else {
                // Bound bandwidth per player and tick, even for large fonts.
                for (i in 0 until 8) {
                    if (request.upload.complete) break
                    net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, NeoLuaS2CPayload(CHANNEL, request.upload.next(id)))
                }
            }
            request.payload = null
            null
        } catch (e: Exception) {
            if (request.ready && hasNeoScripts(player)) runCatching {
                net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, NeoLuaS2CPayload(CHANNEL, "$id\n@error\n-"))
            }
            com.nekiplay.neoscripts.ServerMain.LOGGER?.error("Failed to send client script request", e)
            "error"
        }
    }

    fun receive(player: ServerPlayer, message: String) {
        val request = pending[message.substringBefore(':')] ?: return
        if (request.player.connection !== player.connection || request.payload != null || request.result != null) return
        val status = message.substringAfter(':')
        if (status == "ready" && !request.upload.complete) request.ready = true
        if (status == "accepted" && !request.upload.complete) return
        if (status in setOf("accepted", "declined", "error", "busy", "timeout")) request.result = status
    }

    fun tick() {
        for ((id, request) in pending.toMap()) {
            val connection = request.player.connection
            val elapsed = System.nanoTime() - request.started
            val result = request.result ?: when {
                !connection.isAcceptingMessages -> "disconnected"
                elapsed >= 70_000_000_000L -> "timeout"
                else -> dispatch(id, request, elapsed) ?: continue
            }
            if (pending.remove(id, request)) request.owner.clientScriptStatus(connection.player, id, result)
        }
    }

    fun clear(owner: LuaServerScript) {
        pending.values.removeIf { it.owner === owner }
        com.nekiplay.neoscripts.common.features.lua.RuntimeItems.clear(owner)
    }
}
