package com.nekiplay.neoscripts.server.features.lua

import com.nekiplay.neoscripts.ServerMain
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.damagesource.DamageSource
import org.luaj.vm2.*

object ServerHooks {
    val events = listOf("EntityDamage", "PlayerDamage", "PlayerDeath", "PlayerKill", "PlayerRespawn", "PlayerJump",
        "PlayerGameModeChange", "PlayerTeleport", "PlayerChangeWorld", "PlayerChat", "PlayerCommand",
        "PlayerPickupItem", "PlayerConsumeItem", "PlayerHungerChange", "PlayerSneak", "PlayerSprint",
        "EntityDeath", "EntitySpawn", "ProjectileHit", "BlockPlace", "Explosion")
    private fun scripts() = ServerMain.LUA_MANAGER?.scripts?.values?.filterIsInstance<LuaServerScript>().orEmpty()

    private val titles = java.util.WeakHashMap<AbstractContainerMenu, net.minecraft.network.chat.Component>()
    @JvmStatic fun opened(menu: AbstractContainerMenu, title: net.minecraft.network.chat.Component) {
        titles[menu] = title
    }

    @JvmStatic fun frozen(player: ServerPlayer) = frozenPlayers.containsKey(player)

    @JvmStatic fun beforeClose(player: ServerPlayer, id: Int): Boolean {
        val menu = player.containerMenu
        if (menu.containerId != id) return false
        if (menu === player.inventoryMenu) return true
        val allowed = scripts().all { it.tools.close(player, menu, true) }
        if (player.containerMenu !== menu) return false
        if (allowed || !menu.stillValid(player)) return true
        val type = runCatching { menu.type }.getOrNull() ?: return true
        player.connection.send(net.minecraft.network.protocol.game.ClientboundOpenScreenPacket(
            id, type, titles[menu] ?: net.minecraft.network.chat.Component.empty()))
        menu.sendAllDataToRemote()
        return false
    }

    @JvmStatic fun close(player: ServerPlayer, menu: AbstractContainerMenu) {
        scripts().forEach { it.tools.close(player, menu) }
    }

    @JvmStatic fun listens(name: String) = scripts().any { it.tools.listens(name) }

    @JvmStatic fun fire(name: String, data: LuaValue): Boolean {
        var allow = true
        for (script in scripts()) if (!script.tools.fire(name, data)) allow = false
        return allow
    }

    @JvmStatic fun event(player: ServerPlayer) = LuaTable().apply { set("player", LuaEntity(player)) }

    @JvmStatic fun damage(entity: net.minecraft.world.entity.LivingEntity, source: DamageSource, amount: Float): Float {
        if (!listens("EntityDamage") && (entity !is ServerPlayer || !listens("PlayerDamage"))) return amount
        val data = com.nekiplay.neoscripts.common.features.lua.damageData(entity, source)
        data.set("damage", LuaValue.valueOf(amount.toDouble()))
        if (!fire("EntityDamage", data)) return -1f
        if (entity is ServerPlayer && !fire("PlayerDamage", data)) return -1f
        val result = data.get("damage")
        if (!result.isnumber()) return amount
        return result.tofloat().takeIf { it.isFinite() && it >= 0 } ?: amount
    }

    private data class DeathOptions(val keepItems: Boolean, val keepXp: Boolean, val message: LuaValue)
    private val deaths = java.util.WeakHashMap<ServerPlayer, DeathOptions>()

    @JvmStatic fun keepItems(player: ServerPlayer) = deaths[player]?.keepItems == true
    @JvmStatic fun hideDeath(player: ServerPlayer) = deaths[player]?.message == LuaValue.FALSE
    @JvmStatic fun deathMessage(player: ServerPlayer, original: net.minecraft.network.chat.Component) =
        deaths[player]?.message?.let { if (it.isstring()) net.minecraft.network.chat.Component.literal(it.tojstring()) else null } ?: original

    @JvmStatic fun restoreDeath(previous: ServerPlayer, player: ServerPlayer) {
        val options = deaths.remove(previous) ?: return
        if (options.keepItems) player.inventory.replaceWith(previous.inventory)
        if (options.keepXp) {
            player.experienceLevel = previous.experienceLevel
            player.totalExperience = previous.totalExperience
            player.experienceProgress = previous.experienceProgress
        }
    }

    @JvmStatic fun death(player: ServerPlayer, source: DamageSource): Boolean {
        val data = event(player)
        data.set("source", source.msgId)
        val killer = source.entity as? ServerPlayer
        if (killer != null) data.set("killer", LuaEntity(killer))
        data.set("keepInventory", LuaValue.FALSE)
        data.set("keepExperience", LuaValue.FALSE)
        data.set("deathMessage", LuaValue.TRUE)
        if (!fire("PlayerDeath", data)) {
            player.health = 1f
            return false
        }
        val options = DeathOptions(data.get("keepInventory").toboolean(), data.get("keepExperience").toboolean(), data.get("deathMessage"))
        deaths[player] = options
        if (options.keepXp) player.skipDropExperience()
        if (killer != null && killer !== player) {
            val kill = event(killer)
            kill.set("victim", LuaEntity(player))
            fire("PlayerKill", kill)
        }
        return true
    }
}
