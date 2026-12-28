package com.nekiplay.neoscripts.common.network

import net.minecraft.server.level.ServerPlayer

// Query the live connection: negotiation can finish after the join event.
fun hasNeoScripts(player: ServerPlayer): Boolean =
    player.connection.isAcceptingMessages && player.connection.hasChannel(NeoLuaS2CPayload.TYPE)
