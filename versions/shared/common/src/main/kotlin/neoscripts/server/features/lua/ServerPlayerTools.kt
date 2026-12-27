package com.nekiplay.neoscripts.server.features.lua

import com.nekiplay.neoscripts.common.features.lua.*
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity
import com.nekiplay.neoscripts.common.mixins.entity.ServerPlayerAccessor
import com.nekiplay.neoscripts.server.features.lua.objects.ServerWorldObject
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.protocol.game.*
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerPlayer
import net.minecraft.stats.Stats
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.storage.LevelData
import org.luaj.vm2.*
import java.util.WeakHashMap

internal val frozenPlayers = WeakHashMap<ServerPlayer, Boolean>()

private class SavedPlayer(p: ServerPlayer) {
    val uuid = p.uuid
    val world = p.level().dimension()
    val position = p.position()
    val yaw = p.yRot
    val pitch = p.xRot
    val mode = p.gameMode()
    val abilities = p.abilities.pack()
    val health = p.health
    val hunger = p.foodData.foodLevel
    val saturation = p.foodData.saturationLevel
    val effects = p.activeEffects.map { MobEffectInstance(it) }
    val inventory = List(p.inventory.containerSize) { p.inventory.getItem(it).copy() }
    val slot = p.inventory.selectedSlot
    val xp = p.totalExperience
    val xpLevel = p.experienceLevel
    val progress = p.experienceProgress
    val invulnerable = p.isInvulnerable
    var used = false

    fun restore(p: ServerPlayer): Boolean {
        if (used || uuid != p.uuid || !p.isAlive) return false
        val level = p.level().server.getLevel(world) ?: return false
        used = true
        p.closeContainer()
        if (!p.teleportTo(level, position.x, position.y, position.z, emptySet(), yaw, pitch, false)) {
            used = false
            return false
        }
        p.setGameMode(mode)
        p.abilities.apply(abilities)
        p.onUpdateAbilities()
        // #if MC_26_2
        p.isInvulnerable = invulnerable
        // #else
        //| p.isPermanentlyInvulnerable = invulnerable
        // #endif
        p.removeAllEffects()
        effects.forEach { p.addEffect(MobEffectInstance(it)) }
        inventory.forEachIndexed { index, item -> p.inventory.setItem(index, item.copy()) }
        p.inventory.selectedSlot = slot
        p.health = health
        p.foodData.foodLevel = hunger
        p.foodData.setSaturation(saturation)
        p.totalExperience = xp
        p.experienceLevel = xpLevel
        p.experienceProgress = progress
        p.resetSentInfo()
        p.inventoryMenu.sendAllDataToRemote()
        return true
    }
}

@Suppress("DEPRECATION")
internal fun serverPlayerTool(p: ServerPlayer, name: String): LuaValue? {
    fun action(body: (Varargs) -> Unit) = luaFn { body(it); LuaValue.TRUE }
    return when (name) {
        "getData" -> luaFn {
            ScriptStorage.open(p.level().server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .resolve("neoscripts/players").resolve(p.stringUUID), it.optjstring(1, "default"))
        }
        "getPing" -> luaFn { LuaValue.valueOf(p.connection.latency()) }
        "getLocale" -> luaFn { LuaValue.valueOf((p as ServerPlayerAccessor).languageField) }
        "getPlayTime" -> luaFn { LuaValue.valueOf(p.stats.getValue(Stats.CUSTOM.get(Stats.PLAY_TIME))) }
        "getStatistic" -> luaFn { LuaValue.valueOf(p.stats.getValue(Stats.CUSTOM.get(Identifier.parse(it.checkjstring(1))))) }
        "heal" -> action { p.heal(it.optdouble(1, p.maxHealth.toDouble()).toFloat().coerceAtLeast(0f)) }
        "kill" -> action { p.kill(p.level()) }
        "damage" -> luaFn {
            val attacker = (it.arg(2) as? LuaEntity)?.entity as? ServerPlayer
            val source = if (attacker == null) p.damageSources().generic() else p.damageSources().playerAttack(attacker)
            LuaValue.valueOf(p.hurtServer(p.level(), source, it.checkdouble(1).toFloat().coerceAtLeast(0f)))
        }
        "respawn" -> luaFn {
            if (p.isAlive || p.connection.player !== p) return@luaFn LuaValue.FALSE
            p.connection.handleClientCommand(ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN))
            LuaValue.TRUE
        }
        "setRespawnPoint" -> action {
            val data = LevelData.RespawnData.of(p.level().dimension(), BlockPos.containing(it.arg1().posArg()), p.yRot, p.xRot)
            p.setRespawnPosition(ServerPlayer.RespawnConfig(data, true), false)
        }
        "teleportTo" -> luaFn {
            val level = (it.arg1() as? ServerWorldObject)?.level ?: throw LuaError("Expected server world")
            val pos = it.arg(2).posArg()
            LuaValue.valueOf(p.teleportTo(level, pos.x, pos.y, pos.z, emptySet(),
                it.optdouble(3, p.yRot.toDouble()).toFloat(), it.optdouble(4, p.xRot.toDouble()).toFloat(), false))
        }
        // #if MC_26_2
        "setVelocity" -> action { p.deltaMovement = it.arg1().posArg(); p.hurtMarked = true }
        // #else
        //| "setVelocity" -> action { p.deltaMovement = it.arg1().posArg(); p.syncVelocity = true }
        // #endif
        "setAllowFlight" -> action {
            p.abilities.mayfly = it.checkboolean(1)
            if (!p.abilities.mayfly) p.abilities.flying = false
            p.onUpdateAbilities()
        }
        "setFlying" -> action {
            val flying = it.checkboolean(1)
            if (flying && !p.abilities.mayfly) throw LuaError("Enable flight first")
            p.abilities.flying = flying
            p.onUpdateAbilities()
        }
        // #if MC_26_2
        "setInvulnerable" -> action { p.isInvulnerable = it.checkboolean(1) }
        // #else
        //| "setInvulnerable" -> action { p.isPermanentlyInvulnerable = it.checkboolean(1) }
        // #endif
        "freeze" -> action { if (it.checkboolean(1)) frozenPlayers[p] = true else frozenPlayers.remove(p) }
        "clearEffects" -> action { p.removeAllEffects() }
        "resetFallDistance" -> action { p.resetFallDistance() }
        "setSpectatorTarget" -> action { p.setCamera((it.arg1() as? LuaEntity)?.entity ?: p) }
        "sendClickableMessage" -> action { p.sendSystemMessage(it.arg1().textArg()) }
        "sendBlockChange", "resetBlockChange" -> action {
            val pos = BlockPos.containing(it.arg1().posArg())
            val state = if (name == "resetBlockChange") p.level().getBlockState(pos)
                else BuiltInRegistries.BLOCK.getValue(Identifier.parse(it.checkjstring(2))).defaultBlockState()
            p.connection.send(ClientboundBlockUpdatePacket(pos, state))
        }
        "giveItem" -> luaFn {
            val stack = it.arg1().stackArg()
            if (it.narg() > 1) stack.count = it.checkint(2).coerceIn(1, stack.maxStackSize)
            p.inventory.add(stack)
            LuaValue.valueOf(stack.isEmpty)
        }
        "removeItem" -> luaFn {
            val target = it.arg1().stackArg()
            val amount = it.optint(2, 1).coerceAtLeast(0)
            var remaining = amount
            for (slot in 0 until p.inventory.containerSize) {
                if (remaining == 0) break
                val candidate = p.inventory.getItem(slot)
                if (ItemStack.isSameItem(candidate, target) && RuntimeItems.identifier(candidate) == RuntimeItems.identifier(target))
                    remaining -= p.inventory.removeItem(slot, remaining).count
            }
            LuaValue.valueOf(amount - remaining)
        }
        "clearInventory" -> action { p.inventory.clearContent(); p.inventoryMenu.sendAllDataToRemote() }
        "updateInventory" -> action { p.containerMenu.sendAllDataToRemote() }
        "setCooldown" -> action { p.cooldowns.addCooldown(it.arg1().stackArg(), it.checkint(2).coerceAtLeast(0)) }
        "saveState" -> luaFn { LuaValue.userdataOf(SavedPlayer(p)) }
        "restoreState" -> luaFn { LuaValue.valueOf((it.arg1().touserdata() as? SavedPlayer)?.restore(p) == true) }
        else -> PlayerViews.method(p, name)
    }
}
