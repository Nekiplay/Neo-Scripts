package com.nekiplay.neoscripts.common.network

import net.minecraft.server.level.ServerPlayer

/**
 * Platform-independent bridge between the NeoForge payload handlers and the
 * Lua script managers. Client/server code fills these in during init.
 */
object LuaPacketRouter {
    var clientHandler: ((channel: String, json: String) -> Unit)? = null
    var serverHandler: ((player: ServerPlayer, channel: String, json: String) -> Unit)? = null
}