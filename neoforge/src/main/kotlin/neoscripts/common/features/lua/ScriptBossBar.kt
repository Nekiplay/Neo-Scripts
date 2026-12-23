package com.nekiplay.neoscripts.common.features.lua

import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundBossEventPacket
import net.minecraft.server.level.ServerBossEvent
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.BossEvent.*
import org.luaj.vm2.*
import java.util.UUID

internal fun ScriptTools.bossBar(local: ((ClientboundBossEventPacket) -> Unit)? = null) = luaFn { args ->
    val options = args.checktable(1)
    val color = BossBarColor.valueOf(options.get("color").optjstring("WHITE").uppercase())
    val style = BossBarOverlay.valueOf(options.get("style").optjstring("PROGRESS").uppercase())
    val bar = ServerBossEvent(UUID.randomUUID(), options.get("title").let {
        if (it.isnil()) Component.empty() else it.textArg()
    }, color, style)
    bar.progress = options.get("progress").optdouble(1.0).toFloat().coerceIn(0f, 1f)
    bar.setDarkenScreen(options.get("darkenSky").optboolean(false))
    bar.setPlayBossMusic(options.get("playMusic").optboolean(false))
    bar.setCreateWorldFog(options.get("createFog").optboolean(false))
    bar.isVisible = options.get("visible").optboolean(true)
    if (bar.isVisible) local?.invoke(ClientboundBossEventPacket.createAddPacket(bar))
    var removed = false
    val cleanup: () -> Unit = {
        removed = true
        bar.removeAllPlayers()
        local?.invoke(ClientboundBossEventPacket.createRemovePacket(bar.id))
        Unit
    }
    cleanups.add(cleanup)
    val api = LuaTable()
    fun method(name: String, body: (LuaValue) -> Unit) {
        api.set(name, luaFn {
            if (removed) return@luaFn LuaValue.FALSE
            body(it.arg1())
            LuaValue.TRUE
        })
    }
    fun viewer(v: LuaValue) = (v as? LuaEntity)?.entity as? ServerPlayer ?: throw LuaError("Expected server player")
    if (local == null) {
        method("addPlayer") { bar.addPlayer(viewer(it)) }
        method("removePlayer") { bar.removePlayer(viewer(it)) }
        method("removeAllPlayers") { bar.removeAllPlayers() }
    }
    method("setTitle") {
        bar.name = it.textArg()
        if (bar.isVisible) local?.invoke(ClientboundBossEventPacket.createUpdateNamePacket(bar))
    }
    method("setProgress") {
        bar.progress = it.checkdouble().coerceIn(0.0, 1.0).toFloat()
        if (bar.isVisible) local?.invoke(ClientboundBossEventPacket.createUpdateProgressPacket(bar))
    }
    method("setColor") {
        bar.color = BossBarColor.valueOf(it.checkjstring().uppercase())
        if (bar.isVisible) local?.invoke(ClientboundBossEventPacket.createUpdateStylePacket(bar))
    }
    method("setVisible") {
        val visible = it.checkboolean()
        if (visible != bar.isVisible) {
            bar.isVisible = visible
            local?.invoke(if (visible) ClientboundBossEventPacket.createAddPacket(bar) else ClientboundBossEventPacket.createRemovePacket(bar.id))
        }
    }
    method("remove") { cleanups.remove(cleanup); cleanup() }
    api
}
