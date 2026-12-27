package com.nekiplay.neoscripts.server.features.lua

import com.nekiplay.neoscripts.common.features.lua.*
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity
import com.nekiplay.neoscripts.common.mixins.entity.EntityAccessor
import com.nekiplay.neoscripts.common.mixins.entity.TrackingAccessor
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.*
import net.minecraft.network.syncher.SynchedEntityData.DataValue
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.Entity
import org.luaj.vm2.*
import java.util.*

interface ViewTracker {
    fun refreshViewer(viewer: ServerPlayer)
}

object PlayerViews {
    private val hidden = WeakHashMap<ServerPlayer, MutableSet<UUID>>()
    private val names = WeakHashMap<ServerPlayer, Component>()
    @JvmStatic fun hidden(viewer: ServerPlayer, target: Entity) = hidden[viewer]?.contains(target.uuid) == true
    @JvmStatic fun tabName(player: ServerPlayer) = names[player]

    internal fun method(viewer: ServerPlayer, name: String): LuaValue? {
        if (name == "setTabName") return luaFn {
            if (it.arg1().isnil()) names.remove(viewer) else names[viewer] = it.arg1().textArg()
            viewer.level().server.playerList.broadcastAll(ClientboundPlayerInfoUpdatePacket(
                ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME, viewer))
            LuaValue.TRUE
        }
        if (name !in listOf("hideEntity", "hidePlayer", "showEntity", "showPlayer", "canSee", "setGlowingFor", "setEntityNameFor")) return null
        return luaFn { args ->
            val target = (args.arg1() as? LuaEntity)?.entity ?: throw LuaError("Expected target entity")
            if (target.level() !== viewer.level()) return@luaFn LuaValue.FALSE
            when (name) {
                "canSee" -> return@luaFn LuaValue.valueOf(!hidden(viewer, target))
                "setGlowingFor" -> {
                    val key = EntityAccessor.neoScriptsFlags()
                    val flags = target.entityData.get(key).toInt()
                    val result = if (args.checkboolean(2)) flags or 64 else flags and 64.inv()
                    viewer.connection.send(ClientboundSetEntityDataPacket(target.id, listOf(DataValue.create(key, result.toByte()))))
                }
                "setEntityNameFor" -> {
                    val text = args.arg(2)
                    val value = if (text.isnil()) target.customName else text.textArg()
                    viewer.connection.send(ClientboundSetEntityDataPacket(target.id, listOf(
                        DataValue.create(EntityAccessor.neoScriptsName(), Optional.ofNullable(value)),
                        DataValue.create(EntityAccessor.neoScriptsNameVisible(), if (text.isnil()) target.isCustomNameVisible else true))))
                }
                else -> {
                    if (target === viewer) return@luaFn LuaValue.FALSE
                    if (name.startsWith("hide")) hidden.getOrPut(viewer) { mutableSetOf() }.add(target.uuid)
                    else hidden[viewer]?.remove(target.uuid)
                    val map = viewer.level().chunkSource.chunkMap as TrackingAccessor
                    (map.`neoScripts$trackers`().get(target.id) as? ViewTracker)?.refreshViewer(viewer)
                }
            }
            LuaValue.TRUE
        }
    }
}
