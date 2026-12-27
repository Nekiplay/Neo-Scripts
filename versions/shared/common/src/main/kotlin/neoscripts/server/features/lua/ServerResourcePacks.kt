package com.nekiplay.neoscripts.server.features.lua

import com.nekiplay.neoscripts.client.sugar.toComponent
import net.minecraft.network.protocol.common.ClientboundResourcePackPopPacket
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaValue
import java.net.URI
import java.util.Optional
import java.util.UUID

/** Derive the recipient from the connection, which survives player respawns. */
object ServerResourcePacks {
    private class Request(val owner: LuaServerScript, val connection: ServerGamePacketListenerImpl) {
        var loaded = false
    }

    private val requests = mutableMapOf<UUID, Request>()
    private val sha1 = Regex("[0-9a-fA-F]{40}")

    internal fun send(owner: LuaServerScript, player: ServerPlayer, url: String, options: LuaValue): LuaValue {
        if (!player.connection.isAcceptingMessages) return LuaValue.NIL
        val uri = runCatching { URI(url) }.getOrNull()
        if (uri == null || uri.host.isNullOrEmpty() || uri.scheme?.lowercase() !in setOf("https", "http") ||
            uri.userInfo != null || uri.port !in -1..65535 || uri.port == 0 || url.length > 32767)
            throw LuaError("Expected a direct HTTP or HTTPS resource pack URL")

        val settings = if (options.istable()) options else LuaValue.NIL
        val hash = if (settings.isnil()) options.optjstring("") else settings.get("sha1").optjstring("")
        if (hash.isNotEmpty() && !sha1.matches(hash)) throw LuaError("Expected a 40-digit hexadecimal SHA-1")
        val required = !settings.isnil() && settings.get("required").optboolean(false)
        val prompt = if (settings.isnil() || settings.get("prompt").isnil()) null
            else settings.get("prompt").toComponent() ?: throw LuaError("Expected a text prompt")

        val id = UUID.randomUUID()
        val packet = ClientboundResourcePackPushPacket(id, url, hash.lowercase(), required, Optional.ofNullable(prompt))
        player.connection.send(packet)
        requests[id] = Request(owner, player.connection)
        return LuaValue.valueOf(id.toString())
    }

    internal fun remove(player: ServerPlayer, value: String): Boolean {
        val id = runCatching { UUID.fromString(value) }.getOrNull() ?: return false
        val request = requests[id] ?: return false
        if (request.connection !== player.connection) return false
        requests.remove(id)
        if (!request.connection.isAcceptingMessages) return false
        request.connection.send(ClientboundResourcePackPopPacket(Optional.of(id)))
        return true
    }

    @JvmStatic
    fun response(connection: ServerGamePacketListenerImpl, packet: ServerboundResourcePackPacket) {
        val request = requests[packet.id] ?: return
        if (request.connection !== connection || request.loaded) return
        val action = packet.action
        if (action == ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED) request.loaded = true
        else if (action.isTerminal) requests.remove(packet.id)
        request.owner.resourcePackStatus(connection.player, packet.id.toString(), action.name, action.isTerminal)
    }

    @JvmStatic
    fun disconnect(connection: ServerGamePacketListenerImpl) {
        requests.values.removeIf { it.connection === connection }
    }

    internal fun clear(owner: LuaServerScript) {
        requests.entries.removeIf { (id, request) ->
            if (request.owner !== owner) return@removeIf false
            if (request.connection.isAcceptingMessages) {
                request.connection.send(ClientboundResourcePackPopPacket(Optional.of(id)))
            }
            true
        }
    }
}
